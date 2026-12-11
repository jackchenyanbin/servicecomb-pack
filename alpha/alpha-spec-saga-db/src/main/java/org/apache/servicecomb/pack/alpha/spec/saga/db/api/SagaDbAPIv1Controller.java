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

import org.apache.servicecomb.pack.alpha.core.api.APIv1;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.GlobalTransaction;
import org.apache.servicecomb.pack.alpha.core.fsm.repository.model.PagingGlobalTransactions;
import org.apache.servicecomb.pack.alpha.core.metrics.AlphaMetrics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/alpha/api/v1")
public class SagaDbAPIv1Controller {

    private static final int MAX_PAGE_SIZE = 500;

  @Autowired
  APIv1 apIv1;

  @GetMapping(value = "/metrics")
  public ResponseEntity<AlphaMetrics> metrics() {
    return ResponseEntity.ok(apIv1.getMetrics());
  }

    @GetMapping(value = "/transaction/{globalTxId}")
    public ResponseEntity<GlobalTransaction> getTransactionByGlobalTxId(@PathVariable String globalTxId)
            throws Exception {
        GlobalTransaction globalTransaction = apIv1.getTransactionByGlobalTxId(globalTxId);
        if (globalTransaction == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(globalTransaction);
    }

    @GetMapping(value = "/transaction")
    public ResponseEntity<PagingGlobalTransactions> getTransactions(
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "page", required = false, defaultValue = "0") int page,
            @RequestParam(value = "size", required = false, defaultValue = "50") int size)
            throws Exception {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page must be >= 0 and size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return ResponseEntity.ok(apIv1.getTransactions(state, page, size));
    }

    @GetMapping(value = "/transaction/statistics")
    public ResponseEntity<Map<String, Long>> getTransactionStatistics() throws Exception {
        return ResponseEntity.ok(apIv1.getTransactionStatistics());
    }

    @GetMapping(value = "/transaction/slow")
    public ResponseEntity<List<GlobalTransaction>> getSlowTransactions(
            @RequestParam(value = "size", required = false, defaultValue = "10") int size)
            throws Exception {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return ResponseEntity.ok(apIv1.getSlowTransactions(size));
    }
}
