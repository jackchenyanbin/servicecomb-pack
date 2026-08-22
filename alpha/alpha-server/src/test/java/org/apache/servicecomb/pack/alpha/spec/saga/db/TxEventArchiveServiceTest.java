/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.servicecomb.pack.alpha.spec.saga.db;

import static java.util.concurrent.TimeUnit.DAYS;

import java.util.Date;
import org.apache.servicecomb.pack.alpha.core.Command;
import org.apache.servicecomb.pack.alpha.core.TxEvent;
import org.apache.servicecomb.pack.alpha.server.AlphaApplication;
import org.apache.servicecomb.pack.alpha.server.AlphaConfig;
import org.apache.servicecomb.pack.alpha.spec.saga.db.archive.TxEventArchiveService;
import org.apache.servicecomb.pack.alpha.spec.saga.db.properties.SpecSagaDbProperties;
import org.apache.servicecomb.pack.alpha.spec.saga.db.properties.SpecSagaDbProperties.ArchiveMode;
import org.apache.servicecomb.pack.common.EventType;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit4.SpringRunner;

@RunWith(SpringRunner.class)
@SpringBootTest(classes = {AlphaApplication.class, AlphaConfig.class},
    properties = {
        "alpha.spec.saga.db.cluster.enabled=false",
        "alpha.spec.saga.db.archive.enabled=false",
        "alpha.server.host=127.0.0.1",
        "alpha.server.port=8090",
        "alpha.event.pollingInterval=1",
        "spring.main.allow-bean-definition-overriding=true",
        "spring.profiles.active=test"
    })
public class TxEventArchiveServiceTest {

  private static final String SERVICE_NAME = "test-service";
  private static final String INSTANCE_ID = "test-instance";
  private static final String OLD_ENDED_GLOBAL_TX = "global-tx-old-ended";
  private static final String NEW_ENDED_GLOBAL_TX = "global-tx-new-ended";
  private static final String OLD_RUNNING_GLOBAL_TX = "global-tx-old-running";

  @Autowired
  TxEventArchiveService txEventArchiveService;

  @Autowired
  SpecSagaDbProperties specSagaDbProperties;

  @Autowired
  TxEventEnvelopeRepository eventRepository;

  @Autowired
  CommandEntityRepository commandRepository;

  @Autowired
  JdbcTemplate jdbcTemplate;

  @Before
  public void before() {
    // disable the scheduled task, the tests invoke archive() directly
    specSagaDbProperties.getArchive().setEnabled(false);
    specSagaDbProperties.getArchive().setRetentionDays(1);
    jdbcTemplate.update("DELETE FROM TxEvent");
    jdbcTemplate.update("DELETE FROM Command");
    jdbcTemplate.update("DELETE FROM TxTimeout");
    jdbcTemplate.update("DELETE FROM TxEvent_backup");
    jdbcTemplate.update("DELETE FROM Command_backup");
    jdbcTemplate.update("DELETE FROM TxTimeout_backup");
  }

  @Test
  public void testDeleteModeOnlyRemovesEndedAndExpiredTransactions() {
    insertFinishedSaga(OLD_ENDED_GLOBAL_TX, daysAgo(2));
    commandRepository.save(new Command(
        eventRepository.findByGlobalTxId(OLD_ENDED_GLOBAL_TX).get(1).id(),
        SERVICE_NAME, INSTANCE_ID, OLD_ENDED_GLOBAL_TX, OLD_ENDED_GLOBAL_TX + "-local",
        OLD_ENDED_GLOBAL_TX, "compensateMethod", new byte[0]));
    insertFinishedSaga(NEW_ENDED_GLOBAL_TX, new Date());
    insertRunningSaga(OLD_RUNNING_GLOBAL_TX, daysAgo(2));

    specSagaDbProperties.getArchive().setMode(ArchiveMode.DELETE);
    txEventArchiveService.archive();

    // the finished saga ended before the retention period is deleted
    Assert.assertEquals(0, countTable("TxEvent", OLD_ENDED_GLOBAL_TX));
    Assert.assertEquals(0, countTable("Command", OLD_ENDED_GLOBAL_TX));
    // the delete mode does not write the backup tables
    Assert.assertEquals(0, countTable("TxEvent_backup", OLD_ENDED_GLOBAL_TX));
    Assert.assertEquals(0, countTable("Command_backup", OLD_ENDED_GLOBAL_TX));
    // the recent finished saga and the running saga are untouched
    Assert.assertEquals(4, countTable("TxEvent", NEW_ENDED_GLOBAL_TX));
    Assert.assertEquals(2, countTable("TxEvent", OLD_RUNNING_GLOBAL_TX));
  }

  @Test
  public void testMigrateModeMovesExpiredTransactionsIntoBackupTables() {
    insertFinishedSaga(OLD_ENDED_GLOBAL_TX, daysAgo(2));
    commandRepository.save(new Command(
        eventRepository.findByGlobalTxId(OLD_ENDED_GLOBAL_TX).get(1).id(),
        SERVICE_NAME, INSTANCE_ID, OLD_ENDED_GLOBAL_TX, OLD_ENDED_GLOBAL_TX + "-local",
        OLD_ENDED_GLOBAL_TX, "compensateMethod", new byte[0]));
    insertFinishedSaga(NEW_ENDED_GLOBAL_TX, new Date());
    insertRunningSaga(OLD_RUNNING_GLOBAL_TX, daysAgo(2));

    specSagaDbProperties.getArchive().setMode(ArchiveMode.MIGRATE);
    txEventArchiveService.archive();

    // the expired finished saga is moved from the main tables to the backup tables
    Assert.assertEquals(0, countTable("TxEvent", OLD_ENDED_GLOBAL_TX));
    Assert.assertEquals(0, countTable("Command", OLD_ENDED_GLOBAL_TX));
    Assert.assertEquals(4, countTable("TxEvent_backup", OLD_ENDED_GLOBAL_TX));
    Assert.assertEquals(1, countTable("Command_backup", OLD_ENDED_GLOBAL_TX));
    // the recent finished saga and the running saga are untouched and not backed up
    Assert.assertEquals(4, countTable("TxEvent", NEW_ENDED_GLOBAL_TX));
    Assert.assertEquals(2, countTable("TxEvent", OLD_RUNNING_GLOBAL_TX));
    Assert.assertEquals(0, countTable("TxEvent_backup", NEW_ENDED_GLOBAL_TX));
    Assert.assertEquals(0, countTable("TxEvent_backup", OLD_RUNNING_GLOBAL_TX));
  }

  @Test
  public void testMigrateModeIsIdempotent() {
    insertFinishedSaga(OLD_ENDED_GLOBAL_TX, daysAgo(2));
    // simulate an interrupted run: the backup tables already contain the rows
    // but the main tables were not cleaned up yet
    jdbcTemplate.update("INSERT INTO TxEvent_backup SELECT * FROM TxEvent WHERE globalTxId = ?",
        OLD_ENDED_GLOBAL_TX);

    specSagaDbProperties.getArchive().setMode(ArchiveMode.MIGRATE);
    txEventArchiveService.archive();

    // the left over backup rows are replaced instead of duplicated
    Assert.assertEquals(0, countTable("TxEvent", OLD_ENDED_GLOBAL_TX));
    Assert.assertEquals(4, countTable("TxEvent_backup", OLD_ENDED_GLOBAL_TX));
  }

  private void insertFinishedSaga(String globalTxId, Date creationTime) {
    eventRepository.save(event(globalTxId, globalTxId, EventType.SagaStartedEvent, creationTime));
    eventRepository.save(event(globalTxId, globalTxId + "-local", EventType.TxStartedEvent, creationTime));
    eventRepository.save(event(globalTxId, globalTxId + "-local", EventType.TxEndedEvent, creationTime));
    eventRepository.save(event(globalTxId, globalTxId, EventType.SagaEndedEvent, creationTime));
  }

  private void insertRunningSaga(String globalTxId, Date creationTime) {
    eventRepository.save(event(globalTxId, globalTxId, EventType.SagaStartedEvent, creationTime));
    eventRepository.save(event(globalTxId, globalTxId + "-local", EventType.TxStartedEvent, creationTime));
  }

  private TxEvent event(String globalTxId, String localTxId, EventType type, Date creationTime) {
    return new TxEvent(SERVICE_NAME, INSTANCE_ID, creationTime, globalTxId, localTxId, globalTxId,
        type.name(), "", 0, "", 0, new byte[0]);
  }

  private Date daysAgo(int days) {
    return new Date(System.currentTimeMillis() - DAYS.toMillis(days));
  }

  private int countTable(String table, String globalTxId) {
    Integer count = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM " + table + " WHERE globalTxId = ?", Integer.class, globalTxId);
    return count == null ? 0 : count;
  }
}
