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

package org.apache.servicecomb.pack.alpha.spec.saga.db.archive;

import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.servicecomb.pack.alpha.core.NodeStatus;
import org.apache.servicecomb.pack.alpha.spec.saga.db.TxEventEnvelopeRepository;
import org.apache.servicecomb.pack.alpha.spec.saga.db.properties.SpecSagaDbProperties.ArchiveMode;
import org.apache.servicecomb.pack.alpha.spec.saga.db.properties.SpecSagaDbProperties.ArchiveProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Periodically archive or clean up the historical data of the finished saga transactions,
 * so that the TxEvent table does not grow without bound.
 *
 * A global transaction is considered finished when it has a SagaEndedEvent, only finished
 * global transactions ended before the retention period are handled, so the running sagas
 * are never touched. The related Command and TxTimeout rows of the same global transactions
 * are handled together to avoid orphan data.
 *
 * The task only runs on the master node to avoid duplicated handling in cluster mode, and
 * each batch of global transactions is handled in a single transaction. The migrate mode is
 * idempotent, an interrupted run can be safely retried.
 */
public class TxEventArchiveService implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final String TX_EVENT_COLUMNS = "surrogateId, serviceName, instanceId, creationTime, "
      + "globalTxId, localTxId, parentTxId, type, compensationMethod, expiryTime, retryMethod, retries, payloads";

  private static final String COMMAND_COLUMNS = "surrogateId, eventId, serviceName, instanceId, "
      + "globalTxId, localTxId, parentTxId, compensationMethod, payloads, status, lastModified, version";

  private static final String TIMEOUT_COLUMNS = "surrogateId, eventId, serviceName, instanceId, "
      + "globalTxId, localTxId, parentTxId, type, expiryTime, status, version";

  private final ArchiveProperties properties;

  private final TxEventEnvelopeRepository eventRepository;

  private final NamedParameterJdbcTemplate jdbcTemplate;

  private final TransactionTemplate transactionTemplate;

  private final NodeStatus nodeStatus;

  private ScheduledExecutorService scheduler;

  public TxEventArchiveService(ArchiveProperties properties,
      TxEventEnvelopeRepository eventRepository,
      JdbcTemplate jdbcTemplate,
      PlatformTransactionManager transactionManager,
      NodeStatus nodeStatus) {
    this.properties = properties;
    this.eventRepository = eventRepository;
    this.jdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate.getDataSource());
    this.transactionTemplate = new TransactionTemplate(transactionManager);
    this.nodeStatus = nodeStatus;
  }

  public void start() {
    scheduler = Executors.newSingleThreadScheduledExecutor(
        runnable -> new Thread(runnable, "saga-event-archive"));
    long intervalSeconds = properties.getIntervalSeconds();
    scheduler.scheduleWithFixedDelay(this::runOnce, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
    LOG.info("Started the saga event archive task, mode [{}], retention [{}] days, batch size [{}], interval [{}] seconds",
        properties.getMode(), properties.getRetentionDays(), properties.getBatchSize(), intervalSeconds);
  }

  @Override
  public void destroy() {
    if (scheduler != null) {
      scheduler.shutdownNow();
    }
  }

  public void runOnce() {
    try {
      // only archive the data when working in the master mode
      if (nodeStatus.isMaster()) {
        archive();
      }
    } catch (Exception e) {
      LOG.warn("Failed to archive the saga events", e);
    }
  }

  public void archive() {
    Date cutoff = Date.from(Instant.now().minus(properties.getRetentionDays(), ChronoUnit.DAYS));
    List<String> globalTxIds = eventRepository.findEndedGlobalTxIdsBefore(cutoff,
        PageRequest.of(0, properties.getBatchSize()));
    if (globalTxIds.isEmpty()) {
      return;
    }
    if (properties.getMode() == ArchiveMode.MIGRATE) {
      migrate(globalTxIds);
    } else {
      delete(globalTxIds);
    }
    LOG.info("Archived [{}] finished global transactions in [{}] mode", globalTxIds.size(), properties.getMode());
  }

  private void migrate(List<String> globalTxIds) {
    MapSqlParameterSource params = new MapSqlParameterSource("globalTxIds", globalTxIds);
    transactionTemplate.executeWithoutResult(status -> {
      // remove the rows left by a previous interrupted run to keep the migrate idempotent
      jdbcTemplate.update("DELETE FROM TxEvent_backup WHERE surrogateId IN ("
          + "SELECT surrogateId FROM TxEvent WHERE globalTxId IN (:globalTxIds))", params);
      jdbcTemplate.update("INSERT INTO TxEvent_backup (" + TX_EVENT_COLUMNS + ") "
          + "SELECT " + TX_EVENT_COLUMNS + " FROM TxEvent WHERE globalTxId IN (:globalTxIds)", params);
      jdbcTemplate.update("DELETE FROM Command_backup WHERE surrogateId IN ("
          + "SELECT surrogateId FROM Command WHERE globalTxId IN (:globalTxIds))", params);
      jdbcTemplate.update("INSERT INTO Command_backup (" + COMMAND_COLUMNS + ") "
          + "SELECT " + COMMAND_COLUMNS + " FROM Command WHERE globalTxId IN (:globalTxIds)", params);
      jdbcTemplate.update("DELETE FROM TxTimeout_backup WHERE surrogateId IN ("
          + "SELECT surrogateId FROM TxTimeout WHERE globalTxId IN (:globalTxIds))", params);
      jdbcTemplate.update("INSERT INTO TxTimeout_backup (" + TIMEOUT_COLUMNS + ") "
          + "SELECT " + TIMEOUT_COLUMNS + " FROM TxTimeout WHERE globalTxId IN (:globalTxIds)", params);
      deleteFromMainTables(params);
    });
  }

  private void delete(List<String> globalTxIds) {
    MapSqlParameterSource params = new MapSqlParameterSource("globalTxIds", globalTxIds);
    transactionTemplate.executeWithoutResult(status -> deleteFromMainTables(params));
  }

  private void deleteFromMainTables(MapSqlParameterSource params) {
    jdbcTemplate.update("DELETE FROM TxEvent WHERE globalTxId IN (:globalTxIds)", params);
    jdbcTemplate.update("DELETE FROM Command WHERE globalTxId IN (:globalTxIds)", params);
    jdbcTemplate.update("DELETE FROM TxTimeout WHERE globalTxId IN (:globalTxIds)", params);
  }
}
