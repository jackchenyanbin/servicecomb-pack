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

package org.apache.servicecomb.pack.integration.tests.resttemplate;

import org.apache.servicecomb.pack.alpha.core.TxEvent;
import org.apache.servicecomb.pack.omega.context.OmegaContext;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.List;
import java.util.Queue;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.core.Is.is;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.OK;

@RunWith(SpringRunner.class)
@SpringBootTest(classes = {GreetingApplication.class, EclipseLinkJpaConfiguration.class}, webEnvironment = WebEnvironment.DEFINED_PORT,
    properties = {"omega.spec.names=saga", "server.port=8080", "spring.application.name=greeting-service"})
public class PackIT {
  private static final String serviceName = "greeting-service";

  @Autowired
  private TestRestTemplate restTemplate;

  @Autowired
  private OmegaContext omegaContext;

  @Autowired
  private TxEventEnvelopeRepository eventRepo;

  @Autowired
  private CommandEnvelopeRepository commandRepo;

  @Autowired
  private Queue<String> compensatedMessages;

  @Autowired
  private GreetingService greetingService;

  @After
  public void tearDown() throws Exception {
    eventRepo.deleteAll();
    commandRepo.deleteAll();
    compensatedMessages.clear();
    greetingService.resetCount();
  }

  @Test(timeout = 5000)
  public void updatesTxStateToAlpha() throws Exception {
    ResponseEntity<String> entity = restTemplate.getForEntity("/greet?name={name}",
        String.class,
        "mike");

      MatcherAssert.assertThat(entity.getStatusCode(), is(OK));
      MatcherAssert.assertThat(entity.getBody(), is("Greetings, mike; Bonjour, mike"));

    List<String> distinctGlobalTxIds = eventRepo.findDistinctGlobalTxId();
      MatcherAssert.assertThat(distinctGlobalTxIds.size(), greaterThanOrEqualTo(1));

    String globalTxId = distinctGlobalTxIds.get(0);
    List<TxEvent> events = eventRepo.findByGlobalTxIdOrderByCreationTime(globalTxId);

      MatcherAssert.assertThat(events.size(), is(6));

    TxEvent sagaStartedEvent = events.get(0);
      MatcherAssert.assertThat(sagaStartedEvent.type(), is("SagaStartedEvent"));
      MatcherAssert.assertThat(sagaStartedEvent.localTxId(), is(globalTxId));
      MatcherAssert.assertThat(sagaStartedEvent.parentTxId(), is(nullValue()));
      MatcherAssert.assertThat(sagaStartedEvent.serviceName(), is(serviceName));
      MatcherAssert.assertThat(sagaStartedEvent.instanceId(), is(notNullValue()));

    TxEvent txStartedEvent1 = events.get(1);
      MatcherAssert.assertThat(txStartedEvent1.type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(txStartedEvent1.localTxId(), is(notNullValue()));
      MatcherAssert.assertThat(txStartedEvent1.parentTxId(), is(globalTxId));
      MatcherAssert.assertThat(txStartedEvent1.serviceName(), is(serviceName));
      MatcherAssert.assertThat(txStartedEvent1.instanceId(), is(sagaStartedEvent.instanceId()));

    TxEvent txEndedEvent1 = events.get(2);
      MatcherAssert.assertThat(txEndedEvent1.type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(txEndedEvent1.localTxId(), is(txStartedEvent1.localTxId()));
      MatcherAssert.assertThat(txEndedEvent1.parentTxId(), is(globalTxId));
      MatcherAssert.assertThat(txEndedEvent1.serviceName(), is(serviceName));
      MatcherAssert.assertThat(txEndedEvent1.instanceId(), is(txStartedEvent1.instanceId()));

    TxEvent txStartedEvent2 = events.get(3);
      MatcherAssert.assertThat(txStartedEvent2.type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(txStartedEvent2.localTxId(), is(notNullValue()));
      MatcherAssert.assertThat(txStartedEvent2.parentTxId(), is(globalTxId));
      MatcherAssert.assertThat(txStartedEvent2.serviceName(), is(serviceName));
      MatcherAssert.assertThat(txStartedEvent2.instanceId(), is(notNullValue()));

    TxEvent txEndedEvent2 = events.get(4);
      MatcherAssert.assertThat(txEndedEvent2.type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(txEndedEvent2.localTxId(), is(txStartedEvent2.localTxId()));
      MatcherAssert.assertThat(txEndedEvent2.parentTxId(), is(globalTxId));
      MatcherAssert.assertThat(txEndedEvent2.serviceName(), is(serviceName));
      MatcherAssert.assertThat(txEndedEvent2.instanceId(), is(txStartedEvent2.instanceId()));

    TxEvent sagaEndedEvent = events.get(5);
      MatcherAssert.assertThat(sagaEndedEvent.type(), is("SagaEndedEvent"));
      MatcherAssert.assertThat(sagaEndedEvent.localTxId(), is(globalTxId));
      MatcherAssert.assertThat(sagaEndedEvent.parentTxId(), is(nullValue()));
      MatcherAssert.assertThat(sagaEndedEvent.serviceName(), is(serviceName));
      MatcherAssert.assertThat(sagaEndedEvent.instanceId(), is(notNullValue()));

      MatcherAssert.assertThat(compensatedMessages.isEmpty(), is(true));
  }

  @Test(timeout = 10000)
  public void compensatesFailedGlobalTransaction() throws Exception {
    ResponseEntity<String> entity = restTemplate.getForEntity("/greet?name={name}",
        String.class,
        GreetingController.TRESPASSER);

      MatcherAssert.assertThat(entity.getStatusCode(), is(INTERNAL_SERVER_ERROR));

    await().atMost(4, SECONDS).until(() -> eventRepo.count() == 8);

    List<String> distinctGlobalTxIds = eventRepo.findDistinctGlobalTxId();
      MatcherAssert.assertThat(distinctGlobalTxIds.size(), greaterThanOrEqualTo(1));

    String globalTxId = distinctGlobalTxIds.get(0);
    List<TxEvent> events = eventRepo.findByGlobalTxIdOrderByCreationTime(globalTxId);
      MatcherAssert.assertThat(events.size(), is(8));

    TxEvent sagaStartedEvent = events.get(0);
      MatcherAssert.assertThat(sagaStartedEvent.type(), is("SagaStartedEvent"));

    TxEvent txStartedEvent1 = events.get(1);
      MatcherAssert.assertThat(txStartedEvent1.type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(2).type(), is("TxEndedEvent"));

    TxEvent txStartedEvent2 = events.get(3);
      MatcherAssert.assertThat(txStartedEvent2.type(), is("TxStartedEvent"));

    TxEvent txAbortedEvent = events.get(4);
      MatcherAssert.assertThat(txAbortedEvent.type(), is("TxAbortedEvent"));
      MatcherAssert.assertThat(txAbortedEvent.localTxId(), is(txStartedEvent2.localTxId()));
      MatcherAssert.assertThat(txAbortedEvent.parentTxId(), is(globalTxId));
      MatcherAssert.assertThat(txAbortedEvent.serviceName(), is(serviceName));
      MatcherAssert.assertThat(txAbortedEvent.instanceId(), is(txStartedEvent2.instanceId()));

    // The TxAbortedEvent and TxCompensatedEvent could arrive in different order
    TxEvent event = events.get(5);
    checkedLastTwoEvents(globalTxId, txStartedEvent1, event);

    event = events.get(6);
    checkedLastTwoEvents(globalTxId, txStartedEvent1, event);

      MatcherAssert.assertThat(compensatedMessages, Matchers.contains("Goodbye, " + GreetingController.TRESPASSER));
  }

  private void checkedLastTwoEvents(String globalTxId, TxEvent txStartedEvent1, TxEvent event) {
    if ("TxAbortedEvent".equals(event.type())) {
      // check the globalTx
      checkGloableTransactionEvent(event, globalTxId);
    } else {
      checkCompensatedTransactionEvent(event, txStartedEvent1, globalTxId);
    }
  }

  private void checkCompensatedTransactionEvent(TxEvent txCompensatedEvent, TxEvent txStartedEvent, String globalTxId) {
      MatcherAssert.assertThat(txCompensatedEvent.localTxId(), is(txStartedEvent.localTxId()));
      MatcherAssert.assertThat(txCompensatedEvent.parentTxId(), is(globalTxId));
      MatcherAssert.assertThat(txCompensatedEvent.serviceName(), is(serviceName));
      MatcherAssert.assertThat(txCompensatedEvent.instanceId(), is(txStartedEvent.instanceId()));
  }

  private void checkGloableTransactionEvent(TxEvent txAbortedEvent, String globalTxId) {
      MatcherAssert.assertThat(txAbortedEvent.localTxId(), is(globalTxId));
      MatcherAssert.assertThat(txAbortedEvent.globalTxId(), is(globalTxId));
      MatcherAssert.assertThat(txAbortedEvent.parentTxId(), is(nullValue()));
  }

  @Test(timeout = 5000)
  public void updatesEmbeddedTxStateToAlpha() throws Exception {
    ResponseEntity<String> entity = restTemplate.getForEntity("/goodMorning?name={name}",
        String.class,
        "mike");

      MatcherAssert.assertThat(entity.getStatusCode(), is(OK));
      MatcherAssert.assertThat(entity.getBody(), is("Good morning, Bonjour, mike"));

    List<String> distinctGlobalTxIds = eventRepo.findDistinctGlobalTxId();
      MatcherAssert.assertThat(distinctGlobalTxIds.size(), greaterThanOrEqualTo(1));

    String globalTxId = distinctGlobalTxIds.get(0);
    List<TxEvent> events = eventRepo.findByGlobalTxIdOrderByCreationTime(globalTxId);

      MatcherAssert.assertThat(events.size(), is(6));

    TxEvent sagaStartedEvent = events.get(0);
      MatcherAssert.assertThat(sagaStartedEvent.type(), is("SagaStartedEvent"));

    TxEvent txStartedEvent1 = events.get(1);
      MatcherAssert.assertThat(txStartedEvent1.type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(txStartedEvent1.localTxId(), is(notNullValue()));
      MatcherAssert.assertThat(txStartedEvent1.parentTxId(), is(globalTxId));

    TxEvent txStartedEvent2 = events.get(2);
      MatcherAssert.assertThat(txStartedEvent2.type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(txStartedEvent2.localTxId(), is(notNullValue()));
      MatcherAssert.assertThat(txStartedEvent2.parentTxId(), is(txStartedEvent1.localTxId()));

    TxEvent txEndedEvent2 = events.get(3);
      MatcherAssert.assertThat(txEndedEvent2.type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(txEndedEvent2.localTxId(), is(txStartedEvent2.localTxId()));
      MatcherAssert.assertThat(txEndedEvent2.parentTxId(), is(txStartedEvent1.localTxId()));

    TxEvent txEndedEvent1 = events.get(4);
      MatcherAssert.assertThat(txEndedEvent1.type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(txEndedEvent1.localTxId(), is(txStartedEvent1.localTxId()));
      MatcherAssert.assertThat(txEndedEvent1.parentTxId(), is(globalTxId));

    TxEvent sagaEndedEvent = events.get(5);
      MatcherAssert.assertThat(sagaEndedEvent.type(), is("SagaEndedEvent"));

      MatcherAssert.assertThat(compensatedMessages.isEmpty(), is(true));
  }

  @Test(timeout = 15000)
  public void retrySubTransactionSuccess() {
    ResponseEntity<String> entity = restTemplate.getForEntity("/open?name={name}&retries={retries}",
        String.class,
        "eric",
        2);

      MatcherAssert.assertThat(entity.getStatusCode(), is(OK));
      MatcherAssert.assertThat(entity.getBody(), is("Greetings, eric; Welcome to visit the zoo, eric"));

    await().atMost(10, SECONDS).until(() -> eventRepo.count() == 7);

    List<String> distinctGlobalTxIds = eventRepo.findDistinctGlobalTxId();
      MatcherAssert.assertThat(distinctGlobalTxIds.size(), greaterThanOrEqualTo(1));

    String globalTxId = distinctGlobalTxIds.get(0);
    List<TxEvent> events = eventRepo.findByGlobalTxIdOrderByCreationTime(globalTxId);
      MatcherAssert.assertThat(events.size(), is(7));

      MatcherAssert.assertThat(events.get(0).type(), is("SagaStartedEvent"));
      MatcherAssert.assertThat(events.get(1).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(2).type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(events.get(3).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(4).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(5).type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(events.get(6).type(), is("SagaEndedEvent"));

      MatcherAssert.assertThat(compensatedMessages.isEmpty(), is(true));
  }

  @Test(timeout = 15000)
  public void compensateWhenRetryReachesMaximum() throws InterruptedException {
    // retries 3 times and then compensate
    ResponseEntity<String> entity = restTemplate.getForEntity("/open?name={name}&retries={retries}",
        String.class,
        GreetingController.TRESPASSER,
        5);

      MatcherAssert.assertThat(entity.getStatusCode(), is(INTERNAL_SERVER_ERROR));

    await().atMost(10, SECONDS).until(() -> eventRepo.count() == 10);

    List<String> distinctGlobalTxIds = eventRepo.findDistinctGlobalTxId();
      MatcherAssert.assertThat(distinctGlobalTxIds.size(), greaterThanOrEqualTo(1));

    String globalTxId = distinctGlobalTxIds.get(0);
    List<TxEvent> events = eventRepo.findByGlobalTxIdOrderByCreationTime(globalTxId);
      MatcherAssert.assertThat(events.size(), is(10));

      MatcherAssert.assertThat(events.get(0).type(), is("SagaStartedEvent"));
      MatcherAssert.assertThat(events.get(1).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(2).type(), is("TxEndedEvent"));
      MatcherAssert.assertThat(events.get(3).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(4).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(5).type(), is("TxStartedEvent"));
      MatcherAssert.assertThat(events.get(7).type(), is("TxAbortedEvent"));
      MatcherAssert.assertThat(events.get(8).type(), is("TxCompensatedEvent"));
      MatcherAssert.assertThat(events.get(9).type(), is("SagaEndedEvent"));

      MatcherAssert.assertThat(compensatedMessages, Matchers.contains("Goodbye, " + GreetingController.TRESPASSER));
  }
}
