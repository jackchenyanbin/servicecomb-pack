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

package org.apache.servicecomb.pack.alpha.spec.saga.akka.repository.elasticsearch;

import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch._types.mapping.FieldType;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.GlobalTransaction;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.PagingGlobalTransactions;
import org.apache.servicecomb.pack.alpha.spec.saga.akka.metrics.MetricsService;
import org.apache.servicecomb.pack.alpha.spec.saga.akka.properties.ElasticsearchProperties;
import org.apache.servicecomb.pack.alpha.spec.saga.akka.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchAggregation;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchAggregations;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.client.elc.NativeQueryBuilder;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.springframework.data.elasticsearch.core.query.IndexQuery;
import org.springframework.data.elasticsearch.core.query.IndexQueryBuilder;

public class ElasticsearchTransactionRepository implements TransactionRepository {

  private static final Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  public static final String INDEX_NAME = "alpha_global_transaction";
  private final ElasticsearchOperations template;
  private final MetricsService metricsService;
  private final ObjectMapper mapper = new ObjectMapper();
  private int batchSize;
  private int batchSizeCounter;
  private int refreshTime;
  private final List<IndexQuery> queries = new ArrayList<>();
  private final Object lock = new Object();

  public ElasticsearchTransactionRepository(ElasticsearchProperties elasticsearchProperties,
      ElasticsearchOperations elasticsearchOperations, MetricsService metricsService) {
    this.template = elasticsearchOperations;
    this.batchSize = elasticsearchProperties.getBatchSize();
    this.refreshTime = elasticsearchProperties.getRefreshTime();
    this.metricsService = metricsService;
    if (this.refreshTime > 0) {
      new Thread(new RefreshTimer(), "elasticsearch-repository-refresh").start();
    }
  }

  @Override
  public void send(GlobalTransaction transaction) throws Exception {
    synchronized (lock) {
      long begin = System.currentTimeMillis();
      queries.add(convert(transaction));
      batchSizeCounter++;
      metricsService.metrics().doRepositoryReceived();
      if (batchSize == 0 || batchSizeCounter == batchSize) {
        save(begin);
        batchSizeCounter = 0;
      }
    }
  }

  @Override
  public GlobalTransaction getGlobalTransactionByGlobalTxId(String globalTxId) {
    NativeQuery query = NativeQuery.builder()
        .withIds(Collections.singletonList(globalTxId))
        .build();
    SearchHit<GlobalTransactionDocument> result = this.template.searchOne(query, GlobalTransactionDocument.class);
    return result.getContent();
  }

  @Override
  public PagingGlobalTransactions getGlobalTransactions(int page, int size) {
    return getGlobalTransactions(null, page, size);
  }

  @Override
  public PagingGlobalTransactions getGlobalTransactions(String state, int page, int size) {
    long start = System.currentTimeMillis();
    PagingGlobalTransactions pagingGlobalTransactions;
    List<GlobalTransaction> globalTransactions = new ArrayList();
    try{
      if (this.template.indexOps(IndexCoordinates.of(INDEX_NAME)).exists()) {
        NativeQueryBuilder queryBuilder = NativeQuery.builder();
        if (state != null && state.trim().length() > 0) {
          final String stateValue = state;
          queryBuilder.withQuery(Query.of(q -> q.term(t -> t.field("state.keyword").value(stateValue))));
        } else {
          queryBuilder.withQuery(Query.of(q -> q.matchAll(m -> m)));
        }
        queryBuilder.withSort(SortOptions.of(so ->
            so.field(f -> f.field("beginTime").order(SortOrder.Desc).unmappedType(FieldType.Date))));
        queryBuilder.withPageable(PageRequest.of(page, size));

        SearchHits<GlobalTransactionDocument> result = this.template.search(queryBuilder.build(), GlobalTransactionDocument.class);
        result.forEach(hit -> {
          try {
            globalTransactions.add(hit.getContent());
          } catch (Exception e) {
            LOG.error(e.getMessage(), e);
          }
        });
        pagingGlobalTransactions = PagingGlobalTransactions.builder().page(page).size(size).total(result.getTotalHits())
            .globalTransactions(globalTransactions).elapsed(System.currentTimeMillis() - start).build();
      } else {
        LOG.warn("[alpha_global_transaction] index not exist");
        pagingGlobalTransactions = PagingGlobalTransactions.builder().page(page).size(size).total(0)
            .globalTransactions(globalTransactions).elapsed(System.currentTimeMillis() - start).build();
      }
    }catch (Exception ex){
      LOG.error(ex.getMessage(),ex);
      pagingGlobalTransactions = PagingGlobalTransactions.builder().page(page).size(size).total(0)
          .globalTransactions(globalTransactions).elapsed(System.currentTimeMillis() - start).build();
    }
    LOG.info("Query total hits {}, return page {}, size {}", pagingGlobalTransactions.getTotal(), page, size);
    return pagingGlobalTransactions;
  }

  public Map<String, Long> getTransactionStatistics() {
    Map<String, Long> statistics = new HashMap<>();

    NativeQuery query = NativeQuery.builder()
        .withQuery(Query.of(q -> q.matchAll(m -> m)))
        .withAggregation("count_group_by_state",
            Aggregation.of(a -> a.terms(t -> t.field("state.keyword"))))
        .build();
    SearchHits<GlobalTransactionDocument> result = this.template.search(query,
        GlobalTransactionDocument.class, IndexCoordinates.of(INDEX_NAME));
    if (result.getTotalHits() > 0 && result.hasAggregations()) {
      ElasticsearchAggregations aggregations = (ElasticsearchAggregations) result.getAggregations();
      ElasticsearchAggregation aggregation = aggregations.get("count_group_by_state");
      if (aggregation != null) {
        aggregation.aggregation().getAggregate().sterms().buckets().array()
            .forEach(bucket -> statistics.put(bucket.key().stringValue(), bucket.docCount()));
      }
    }

    return statistics;
  }

  @Override
  public List<GlobalTransaction> getSlowGlobalTransactionsTopN(int n) {
    List<GlobalTransaction> globalTransactions = new ArrayList();
    NativeQuery query = NativeQuery.builder()
        .withQuery(Query.of(q -> q.matchAll(m -> m)))
        .withSort(SortOptions.of(so ->
            so.field(f -> f.field("durationTime").order(SortOrder.Desc))))
        .withPageable(PageRequest.of(0,n))
        .build();
    SearchHits<GlobalTransactionDocument> result = this.template.search(query,GlobalTransactionDocument.class);
    result.forEach(hit -> {
      globalTransactions.add(hit.getContent());
    });
    return globalTransactions;
  }

  private IndexQuery convert(GlobalTransaction transaction) throws JsonProcessingException {
    return new IndexQueryBuilder()
        .withId(transaction.getGlobalTxId())
        .withSource(mapper.writeValueAsString(transaction))
        .build();
  }

  private void save(long begin) {
    template.bulkIndex(queries, IndexCoordinates.of(INDEX_NAME));
    template.indexOps(IndexCoordinates.of(INDEX_NAME)).refresh();
    metricsService.metrics().doRepositoryAccepted(queries.size());
    long end = System.currentTimeMillis();
    metricsService.metrics().doRepositoryAvgTime((end - begin) / queries.size());
    if (LOG.isDebugEnabled()) {
      LOG.debug("save queries={}, received={}, accepted={}", queries.size(),
          metricsService.metrics().getRepositoryReceived(),
          metricsService.metrics().getRepositoryAccepted());
    }
    queries.clear();
  }

  class RefreshTimer implements Runnable {

    @Override
    public void run() {
      while (true) {
        try {
          synchronized (lock) {
            if (!queries.isEmpty()) {
              save(System.currentTimeMillis());
            }
          }
        } catch (Exception e) {
          LOG.error(e.getMessage(), e);
        } finally {
          try {
            Thread.sleep(refreshTime);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.error(e.getMessage(), e);
          }
        }
      }
    }
  }
}
