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

import jakarta.transaction.Transactional;
import org.apache.servicecomb.pack.alpha.core.TxEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Optional;

public interface TxEventEnvelopeRepository extends JpaRepository<TxEvent, Long> {
  // deterministic order: the details view picks the first SagaStarted and the last
  // abort/ended event, which must agree with the MIN(surrogateId) paging queries
  @Query("SELECT t FROM TxEvent t WHERE t.globalTxId = ?1 ORDER BY t.surrogateId ASC")
  List<TxEvent> findByGlobalTxId(String globalTxId);

  // batch load the events of a whole page of transactions, same order as findByGlobalTxId
  @Query("SELECT t FROM TxEvent t WHERE t.globalTxId IN ?1 ORDER BY t.surrogateId ASC")
  List<TxEvent> findByGlobalTxIdIn(Collection<String> globalTxIds);

  @Query("SELECT DISTINCT t.globalTxId FROM TxEvent t "
      + "WHERE t.type = 'SagaEndedEvent' AND t.creationTime < ?1")
  List<String> findEndedGlobalTxIdsBefore(Date cutoff, Pageable pageable);

  @Query("SELECT t FROM TxEvent t "
      + "WHERE t.type = 'TxAbortedEvent' AND NOT EXISTS( "
      + "  SELECT t1.globalTxId FROM TxEvent t1"
      + "  WHERE t1.globalTxId = t.globalTxId "
      + "    AND t1.type IN ('TxEndedEvent', 'SagaEndedEvent')) AND NOT EXISTS ( "
      + "  SELECT t3.globalTxId FROM TxEvent t3 "
      + "  WHERE t3.globalTxId = t.globalTxId "
      + "    AND t3.localTxId = t.localTxId "
      + "    AND t3.surrogateId != t.surrogateId "
      + "    AND t3.creationTime > t.creationTime) AND (("
      + "SELECT MIN(t2.retries) FROM TxEvent t2 "
      + "WHERE t2.globalTxId = t.globalTxId "
      + "  AND t2.localTxId = t.localTxId "
      + "  AND t2.type = 'TxStartedEvent') = 0 "
      + "OR t.globalTxId = t.localTxId)")
  Optional<List<TxEvent>> findFirstAbortedGlobalTxByType();

  @Query("SELECT t FROM TxEvent t "
      + "WHERE t.type IN ('TxStartedEvent', 'SagaStartedEvent') "
      + "  AND t.expiryTime < CURRENT_TIMESTAMP AND NOT EXISTS( "
      + "  SELECT t1.globalTxId FROM TxEvent t1 "
      + "  WHERE t1.globalTxId = t.globalTxId "
      + "    AND t1.localTxId = t.localTxId "
      + "    AND t1.type != t.type"
      + ")")
  List<TxEvent> findTimeoutEvents(Pageable pageable);

  @Query("SELECT t FROM TxEvent t "
      + "WHERE t.globalTxId = ?1 "
      + "  AND t.localTxId = ?2 "
      + "  AND t.type = 'TxStartedEvent'")
  Optional<TxEvent> findFirstStartedEventByGlobalTxIdAndLocalTxId(String globalTxId, String localTxId);

  @Query("SELECT DISTINCT new org.apache.servicecomb.pack.alpha.core.TxEvent("
      + "t.serviceName, t.instanceId, t.globalTxId, t.localTxId, t.parentTxId, "
      + "t.type, t.compensationMethod, t.payloads "
      + ") FROM TxEvent t "
      + "WHERE t.globalTxId = ?1 AND t.type = ?2 "
      + "  AND ( SELECT MIN(t1.retries) FROM TxEvent t1 "
      + "  WHERE t1.globalTxId = t.globalTxId "
      + "    AND t1.localTxId = t.localTxId "
      + "    AND t1.type IN ('TxStartedEvent', 'SagaStartedEvent') ) = 0 ")
  List<TxEvent> findByEventGlobalTxIdAndEventType(String globalTxId, String type);

  @Query("SELECT t FROM TxEvent t "
      + "WHERE t.globalTxId = ?1 AND t.type = 'TxStartedEvent' AND EXISTS ( "
      + "  SELECT t1.globalTxId"
      + "  FROM TxEvent t1 "
      + "  WHERE t1.globalTxId = ?1 "
      + "  AND t1.localTxId = t.localTxId "
      + "  AND t1.type = 'TxEndedEvent'"
      + ") AND NOT EXISTS ( "
      + "  SELECT t2.globalTxId"
      + "  FROM TxEvent t2 "
      + "  WHERE t2.globalTxId = ?1 "
      + "  AND t2.localTxId = t.localTxId "
      + "  AND t2.type = 'TxCompensatedEvent') "
      + "ORDER BY t.surrogateId ASC")
  List<TxEvent> findStartedEventsWithMatchingEndedButNotCompensatedEvents(String globalTxId);

  @Query("SELECT t FROM TxEvent t "
      + "WHERE t.type = ?1 AND t.surrogateId > ?2 AND EXISTS ( "
      + "  SELECT t1.globalTxId FROM TxEvent t1 "
      + "  WHERE t1.globalTxId = t.globalTxId "
      + "    AND t1.type = 'TxAbortedEvent' AND NOT EXISTS ( "
      + "    SELECT t2.globalTxId FROM TxEvent t2 "
      + "    WHERE t2.globalTxId = t1.globalTxId "
      + "      AND t2.localTxId = t1.localTxId "
      + "      AND t2.type = 'TxStartedEvent' "
      + "      AND t2.creationTime > t1.creationTime)) AND NOT EXISTS ( "
      + "  SELECT t3.globalTxId FROM TxEvent t3 "
      + "  WHERE t3.globalTxId = t.globalTxId "
      + "    AND t3.localTxId = t.localTxId "
      + "    AND t3.type = 'TxCompensatedEvent') AND ( "
      + "  SELECT MIN(t4.retries) FROM TxEvent t4 "
      + "  WHERE t4.globalTxId = t.globalTxId "
      + "    AND t4.localTxId = t.localTxId "
      + "    AND t4.type = 'TxStartedEvent' ) = 0 "
      + "ORDER BY t.surrogateId ASC")
  List<TxEvent> findFirstByTypeAndSurrogateIdGreaterThan(String type, long surrogateId, Pageable pageable);

  Optional<TxEvent> findFirstByTypeAndSurrogateIdGreaterThan(String type, long surrogateId);

  @Query("SELECT t FROM TxEvent t "
      + "WHERE t.type = ?1 AND EXISTS ( "
      + "  SELECT t1.surrogateId"
      + "  FROM TxEvent t1 "
      + "  WHERE t1.globalTxId = t.globalTxId "
      + "  AND t1.localTxId = t.localTxId "
      + "  AND t1.type = t.type "
      + "  AND t1.surrogateId > t.surrogateId )")
  List<TxEvent> findDuplicateEventsByType(String type);

  List<TxEvent> findByServiceName(String serviceName);

  @Query("SELECT count(t) FROM TxEvent t" +
      " WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent'))")
  int findCountOfCompensatingEvents();

  @Query("SELECT t FROM TxEvent t" +
      " WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findCompensatingEvents();

  @Query("SELECT t FROM TxEvent t" +
      " WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findCompensatingEvents(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent', 'TxCompensatedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent'))\n")
  int findCountOfCommittedEvents();


  @Query("SELECT t FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent', 'TxCompensatedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findCommittedEvents();

  @Query("SELECT t FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent', 'TxCompensatedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findCommittedEvents(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId " +
      "FROM TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent'))\n")
  int findCountOfPendingEvents();


  @Query("SELECT t FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId " +
      "FROM TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findPendingEvents();

  @Query("SELECT t FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND NOT EXISTS(  SELECT t1.globalTxId " +
      "FROM TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findPendingEvents(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND EXISTS(  SELECT t1.globalTxId " +
      "FROM TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM " +
      "TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxCompensatedEvent'))\n")
  int findCountOfRollBackedEvents();

  @Query("SELECT t FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND EXISTS(  SELECT t1.globalTxId " +
      "FROM TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM " +
      "TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxCompensatedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findRollBackedEvents();

  @Query("SELECT t FROM TxEvent t " +
      "WHERE t.type = 'SagaStartedEvent' " +
      "AND EXISTS(  SELECT t1.globalTxId " +
      "FROM TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxAbortedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM " +
      "TxEvent t1 WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('SagaEndedEvent')) " +
      "AND EXISTS(  SELECT t1.globalTxId FROM TxEvent t1 " +
      "WHERE t1.globalTxId = t.globalTxId  " +
      "AND t1.type IN ('TxCompensatedEvent')) " +
      "ORDER BY t.surrogateId DESC")
  List<TxEvent> findRollBackedEvents(Pageable pageable);

  @Query("SELECT count(DISTINCT t.globalTxId) FROM TxEvent t")
  int findTotalCountOfTransactions();

  // ---------------------------------------------------------------------------
  // APIv1 transaction queries. The four states below form a partition of all
  // sagas (abort = TxAbortedEvent or SagaAbortedEvent):
  //   COMMITTED   = ended and neither aborted nor compensated
  //   COMPENSATED = ended and aborted or compensated
  //   SUSPENDED   = not ended and aborted
  //   PENDING     = not ended and not aborted
  // Duplicate SagaStartedEvent rows are collapsed to the first one per globalTxId
  // so that paging rows and counts stay consistent.
  // ---------------------------------------------------------------------------

  @Query("SELECT t FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "ORDER BY t.surrogateId DESC")
  List<TxEvent> findAllTransactions(Pageable pageable);

  @Query("SELECT count(DISTINCT t.globalTxId) FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent'")
  long findCountOfAllTransactions();

  @Query("SELECT t FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND NOT EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent', 'TxCompensatedEvent')) "
          + "ORDER BY t.surrogateId DESC")
  List<TxEvent> findCommittedTransactions(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND NOT EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent', 'TxCompensatedEvent'))")
  long findCountOfCommittedTransactions();

  @Query("SELECT t FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent', 'TxCompensatedEvent')) "
          + "ORDER BY t.surrogateId DESC")
  List<TxEvent> findCompensatedTransactions(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent', 'TxCompensatedEvent'))")
  long findCountOfCompensatedTransactions();

  @Query("SELECT t FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND NOT EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent')) "
          + "ORDER BY t.surrogateId DESC")
  List<TxEvent> findSuspendedTransactions(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND NOT EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent'))")
  long findCountOfSuspendedTransactions();

  @Query("SELECT t FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND NOT EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND NOT EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent')) "
          + "ORDER BY t.surrogateId DESC")
  List<TxEvent> findPendingTransactions(Pageable pageable);

  @Query("SELECT count(t) FROM TxEvent t "
          + "WHERE t.type = 'SagaStartedEvent' "
          + "AND t.surrogateId = (SELECT MIN(t0.surrogateId) FROM TxEvent t0 "
          + "  WHERE t0.globalTxId = t.globalTxId AND t0.type = 'SagaStartedEvent') "
          + "AND NOT EXISTS (SELECT t1.globalTxId FROM TxEvent t1 "
          + "  WHERE t1.globalTxId = t.globalTxId AND t1.type = 'SagaEndedEvent') "
          + "AND NOT EXISTS (SELECT t2.globalTxId FROM TxEvent t2 "
          + "  WHERE t2.globalTxId = t.globalTxId "
          + "  AND t2.type IN ('TxAbortedEvent', 'SagaAbortedEvent'))")
  long findCountOfPendingTransactions();

  // Single-pass statistics: one grouped scan instead of four correlated-subquery
  // counts (which are O(sagas x subquery probes) each). Per-saga flags mirror the
  // four-state partition above; only sagas with a SagaStartedEvent are counted.
  // SUM(CASE ...) is portable across PostgreSQL and MySQL; an empty table yields
  // NULL sums, normalized by the caller.
  @Query(value = "SELECT "
          + "SUM(CASE WHEN s.ended = 1 AND s.aborted = 0 AND s.compensated = 0 THEN 1 ELSE 0 END), "
          + "SUM(CASE WHEN s.ended = 1 AND (s.aborted = 1 OR s.compensated = 1) THEN 1 ELSE 0 END), "
          + "SUM(CASE WHEN s.ended = 0 AND s.aborted = 1 THEN 1 ELSE 0 END), "
          + "SUM(CASE WHEN s.ended = 0 AND s.aborted = 0 THEN 1 ELSE 0 END) "
          + "FROM (SELECT globalTxId, "
          + "  MAX(CASE WHEN type = 'SagaStartedEvent' THEN 1 ELSE 0 END) AS started, "
          + "  MAX(CASE WHEN type = 'SagaEndedEvent' THEN 1 ELSE 0 END) AS ended, "
          + "  MAX(CASE WHEN type IN ('TxAbortedEvent', 'SagaAbortedEvent') THEN 1 ELSE 0 END) AS aborted, "
          + "  MAX(CASE WHEN type = 'TxCompensatedEvent' THEN 1 ELSE 0 END) AS compensated "
          + "  FROM TxEvent "
          + "  WHERE type IN ('SagaStartedEvent', 'SagaEndedEvent', 'TxAbortedEvent', "
          + "    'SagaAbortedEvent', 'TxCompensatedEvent') "
          + "  GROUP BY globalTxId) s WHERE s.started = 1", nativeQuery = true)
  List<Object[]> countTransactionStates();

  // TopN slowest sagas whose SagaEndedEvent falls after the given cutoff, so the
  // aggregation scan stays bounded when the event table grows while long-running
  // sagas that finished recently are still ranked. The start/end times are
  // aggregated in the database (one row per saga); the duration ranking is done on
  // this small result set because EclipseLink's JPQL has no portable timestampdiff.
  @Query("SELECT s.globalTxId, MIN(s.creationTime), MAX(e.creationTime) FROM TxEvent s, TxEvent e "
          + "WHERE s.type = 'SagaStartedEvent' AND e.type = 'SagaEndedEvent' "
          + "AND e.globalTxId = s.globalTxId AND e.creationTime >= ?1 "
          + "GROUP BY s.globalTxId")
  List<Object[]> findFinishedTransactionTimes(Date since);

  @Transactional
  @Modifying(clearAutomatically = true)
  @Query("DELETE FROM TxEvent WHERE surrogateId = ?1 ")
  void deleteBySurrogateId(Long surrogateId);
}
