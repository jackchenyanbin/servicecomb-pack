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

package org.apache.servicecomb.pack.alpha.spec.saga.db.api;

import org.apache.servicecomb.pack.alpha.core.TxEvent;
import org.apache.servicecomb.pack.alpha.core.api.APIv1;
import org.apache.servicecomb.pack.alpha.core.fsm.SuspendedType;
import org.apache.servicecomb.pack.alpha.core.fsm.TransactionType;
import org.apache.servicecomb.pack.alpha.core.fsm.TxState;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.GlobalTransaction;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.PagingGlobalTransactions;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.SagaSubTransaction;
import org.apache.servicecomb.pack.alpha.core.metrics.AlphaMetrics;
import org.apache.servicecomb.pack.alpha.core.metrics.AlphaMetricsEndpoint;
import org.apache.servicecomb.pack.alpha.spec.saga.db.TxEventEnvelopeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Reads the global transactions back from the saga event table, so the admin UI
 * and the REST API work in saga-db mode without the akka/elasticsearch stack.
 * The state of a global transaction is derived from its events with the same
 * partition semantics as the find*Transactions queries in
 * {@link TxEventEnvelopeRepository}: ended sagas are COMMITTED or COMPENSATED,
 * unfinished ones are SUSPENDED (aborted) or PENDING.
 */
public class SagaDbAPIv1Impl implements APIv1 {

  private static final String SAGA_STARTED = "SagaStartedEvent";
  private static final String SAGA_ENDED = "SagaEndedEvent";
  private static final String TX_STARTED = "TxStartedEvent";
  private static final String TX_ENDED = "TxEndedEvent";
  private static final String TX_ABORTED = "TxAbortedEvent";
  private static final String SAGA_ABORTED = "SagaAbortedEvent";
  private static final String TX_COMPENSATED = "TxCompensatedEvent";

  // bound the slow-transaction aggregation: only sagas ended within this window are ranked,
  // so long-running sagas that finished recently are still covered
  private static final long SLOW_WINDOW_MILLIS = TimeUnit.DAYS.toMillis(7);

  @Autowired
  AlphaMetricsEndpoint alphaMetricsEndpoint;

  @Autowired
  TxEventEnvelopeRepository eventRepository;

  public AlphaMetrics getMetrics() {
    AlphaMetrics alphaMetrics = new AlphaMetrics();
    alphaMetrics.setMetrics(alphaMetricsEndpoint.getMetrics());
    alphaMetrics.setNodeType(alphaMetricsEndpoint.getNodeType());
    return alphaMetrics;
  }

  @Override
  public GlobalTransaction getTransactionByGlobalTxId(String globalTxId) throws Exception {
    List<TxEvent> events = eventRepository.findByGlobalTxId(globalTxId);
    return events.stream()
            .filter(event -> SAGA_STARTED.equals(event.type()))
            .findFirst()
            .map(started -> toGlobalTransaction(started, events, true))
            .orElse(null);
  }

  @Override
  public PagingGlobalTransactions getTransactions(String state, int page, int size)
      throws Exception {
    // in-process callers (the UI DataTables "All" page size sends -1) bypass the
    // REST layer validation, normalize here so PageRequest.of never fails
    page = Math.max(page, 0);
    size = size < 1 ? 50 : Math.min(size, 500);
    long begin = System.currentTimeMillis();
    Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "surrogateId"));
    List<TxEvent> startedEvents;
    long total;
    if (state == null || state.isEmpty() || "ALL".equals(state)) {
      startedEvents = eventRepository.findAllTransactions(pageable);
      total = eventRepository.findCountOfAllTransactions();
    } else {
      switch (state) {
        case "COMMITTED":
          startedEvents = eventRepository.findCommittedTransactions(pageable);
          total = eventRepository.findCountOfCommittedTransactions();
          break;
        case "COMPENSATED":
          startedEvents = eventRepository.findCompensatedTransactions(pageable);
          total = eventRepository.findCountOfCompensatedTransactions();
          break;
        case "SUSPENDED":
          startedEvents = eventRepository.findSuspendedTransactions(pageable);
          total = eventRepository.findCountOfSuspendedTransactions();
          break;
        case "PENDING":
          startedEvents = eventRepository.findPendingTransactions(pageable);
          total = eventRepository.findCountOfPendingTransactions();
          break;
        default:
          startedEvents = Collections.emptyList();
          total = 0;
      }
    }
    List<GlobalTransaction> globalTransactions;
    if (startedEvents.isEmpty()) {
      globalTransactions = Collections.emptyList();
    } else {
      // one batch query for the whole page instead of one query per transaction
      Map<String, List<TxEvent>> eventsByGlobalTxId = eventRepository.findByGlobalTxIdIn(
                      startedEvents.stream().map(TxEvent::globalTxId).collect(Collectors.toList()))
              .stream()
              .collect(Collectors.groupingBy(TxEvent::globalTxId));
      globalTransactions = startedEvents.stream()
              .map(started -> toGlobalTransaction(started,
                      eventsByGlobalTxId.getOrDefault(started.globalTxId(), Collections.emptyList()), false))
              .collect(Collectors.toList());
    }
    return PagingGlobalTransactions.builder()
            .total(total)
            .page(page)
            .size(size)
            .elapsed(System.currentTimeMillis() - begin)
            .globalTransactions(globalTransactions)
            .build();
  }

  @Override
  public Map<String, Long> getTransactionStatistics() throws Exception {
    // one grouped scan for all four states instead of four correlated-subquery counts
    List<Object[]> rows = eventRepository.countTransactionStates();
    Object[] counts = rows.isEmpty() ? new Object[4] : rows.get(0);
    Map<String, Long> statistics = new HashMap<>();
    statistics.put("COMMITTED", toCount(counts[0]));
    statistics.put("COMPENSATED", toCount(counts[1]));
    statistics.put("SUSPENDED", toCount(counts[2]));
    statistics.put("PENDING", toCount(counts[3]));
    return statistics;
  }

  private static long toCount(Object sum) {
    // SUM over an empty table is NULL
    return sum == null ? 0L : ((Number) sum).longValue();
  }

  @Override
  public List<GlobalTransaction> getSlowTransactions(int size) throws Exception {
    // one aggregated row per saga ended within the window, rank by duration and load only the TopN
    return eventRepository.findFinishedTransactionTimes(
                    new Date(System.currentTimeMillis() - SLOW_WINDOW_MILLIS)).stream()
            .sorted(Comparator.comparingLong((Object[] row) ->
                    ((Date) row[2]).getTime() - ((Date) row[1]).getTime()).reversed())
            .limit(size)
            .map(row -> {
              try {
                return getTransactionByGlobalTxId((String) row[0]);
              } catch (Exception e) {
                throw new IllegalStateException(e);
              }
            })
            .filter(globalTransaction -> globalTransaction != null)
            .collect(Collectors.toList());
  }

  private GlobalTransaction toGlobalTransaction(TxEvent started, List<TxEvent> events,
                                                boolean withDetails) {
    boolean sagaEnded = false;
    boolean aborted = false;
    boolean compensated = false;
    // forward retries write one TxStartedEvent per attempt, count distinct sub transactions
    Set<String> subTxIds = new HashSet<>();
    Date endTime = null;
    Date lastAbortTime = null;
    for (TxEvent event : events) {
      switch (event.type()) {
        case SAGA_ENDED:
          sagaEnded = true;
          endTime = event.creationTime();
          break;
        case TX_ABORTED:
        case SAGA_ABORTED:
          aborted = true;
          // events are ordered by surrogateId, the last assignment is the latest abort
          lastAbortTime = event.creationTime();
          break;
        case TX_COMPENSATED:
          compensated = true;
          break;
        case TX_STARTED:
          if (!event.localTxId().equals(event.globalTxId())) {
            subTxIds.add(event.localTxId());
          }
          break;
        default:
          break;
      }
    }
    String state;
    if (sagaEnded) {
      state = aborted || compensated ? "COMPENSATED" : "COMMITTED";
    } else {
      state = aborted ? "SUSPENDED" : "PENDING";
    }
    // align with akka semantics: a suspended saga ends at its last abort event;
    // a pending saga has no end time yet, fall back to beginTime for the builder
    Date effectiveEndTime = endTime != null ? endTime
            : "SUSPENDED".equals(state) ? lastAbortTime : started.creationTime();
    GlobalTransaction globalTransaction = GlobalTransaction.builder()
            .globalTxId(started.globalTxId())
            .type(TransactionType.SAGA)
            .serviceName(started.serviceName())
            .instanceId(started.instanceId())
            .beginTime(started.creationTime())
            .endTime(effectiveEndTime != null ? effectiveEndTime : started.creationTime())
            .state(state)
            // the event table does not record why the saga is suspended, avoid a null on the details page
            .suspendedType("SUSPENDED".equals(state) ? SuspendedType.UNPREDICTABLE : SuspendedType.NONE)
            .subTxSize(subTxIds.size())
            .subTransactions(withDetails ? toSubTransactions(events) : Collections.emptyList())
            .events(Collections.emptyList())
            .build();
    if (withDetails) {
      for (TxEvent event : events) {
        globalTransaction.getEvents().add(toEventMap(event));
      }
    }
    return globalTransaction;
  }

  private List<SagaSubTransaction> toSubTransactions(List<TxEvent> events) {
    Map<String, List<TxEvent>> byLocalTxId = events.stream()
            .filter(event -> !event.globalTxId().equals(event.localTxId()))
            .collect(Collectors.groupingBy(TxEvent::localTxId, LinkedHashMap::new, Collectors.toList()));
    List<SagaSubTransaction> subTransactions = new ArrayList<>();
    byLocalTxId.forEach((localTxId, subEvents) -> {
      TxEvent started = subEvents.stream()
              .filter(event -> TX_STARTED.equals(event.type()))
              .findFirst()
              .orElse(subEvents.get(0));
      Date beginTime = started.creationTime();
      Date endTime = beginTime;
      TxState state = TxState.ACTIVE;
      for (TxEvent event : subEvents) {
        if (TX_ENDED.equals(event.type())) {
          endTime = event.creationTime();
          state = TxState.COMMITTED;
        } else if (TX_COMPENSATED.equals(event.type())) {
          endTime = event.creationTime();
          state = TxState.COMPENSATED;
        } else if (TX_ABORTED.equals(event.type())) {
          state = TxState.FAILED;
        }
      }
      subTransactions.add(SagaSubTransaction.builder()
              .localTxId(localTxId)
              .parentTxId(started.parentTxId())
              .beginTime(beginTime)
              .endTime(endTime)
              .state(state)
              .build());
    });
    return subTransactions;
  }

  private Map<String, Object> toEventMap(TxEvent event) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("type", event.type());
    map.put("serviceName", event.serviceName());
    map.put("instanceId", event.instanceId());
    map.put("globalTxId", event.globalTxId());
    map.put("localTxId", event.localTxId());
    map.put("parentTxId", event.parentTxId());
    map.put("createTime", event.creationTime().getTime());
    long timeout = event.expiryTime().getTime() - event.creationTime().getTime();
    map.put("timeout", timeout > 0 && event.expiryTime().getTime() != TxEvent.MAX_TIMESTAMP ? timeout : 0);
    map.put("compensationMethod", event.compensationMethod());
    map.put("forwardRetries", event.retries());
    if (event.payloads() != null && event.payloads().length > 0) {
      map.put("payloads", Base64.getEncoder().encodeToString(event.payloads()));
    }
    return map;
  }
}