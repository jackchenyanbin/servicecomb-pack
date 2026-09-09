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

package org.apache.servicecomb.pack.omega.transaction;

import org.apache.servicecomb.pack.common.EventType;
import org.apache.servicecomb.pack.contract.grpc.ServerMeta;
import org.apache.servicecomb.pack.omega.context.AlphaMetas;
import org.apache.servicecomb.pack.omega.context.IdGenerator;
import org.apache.servicecomb.pack.omega.context.OmegaContext;
import org.apache.servicecomb.pack.omega.context.annotations.SagaStart;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.hamcrest.MatcherAssert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.seanyinx.github.unit.scaffolding.AssertUtils.expectFailing;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.core.Is.is;
import static org.mockito.Mockito.when;

public class SagaStartAspectTest {
  private final List<TxEvent> messages = new ArrayList<>();
  private final String globalTxId = UUID.randomUUID().toString();

  private final SagaMessageSender sender = new SagaMessageSender() {
    @Override
    public void onConnected() {
    }

    @Override
    public void onDisconnected() {
    }

    @Override
    public ServerMeta onGetServerMeta() {
      return null;
    }

    @Override
    public void close() {
    }

    @Override
    public String target() {
      return "UNKNOWN";
    }

    @Override
    public AlphaResponse send(TxEvent event) {
      messages.add(event);
      return new AlphaResponse(false);
    }
  };
  private final ProceedingJoinPoint joinPoint = Mockito.mock(ProceedingJoinPoint.class);
  private final MethodSignature methodSignature = Mockito.mock(MethodSignature.class);

  @SuppressWarnings("unchecked")
  private final IdGenerator<String> idGenerator = Mockito.mock(IdGenerator.class);
  private final SagaStart sagaStart = Mockito.mock(SagaStart.class);

  private OmegaContext omegaContext;
  private SagaStartAspect aspect;

  @Before
  public void setUp() throws Exception {
    when(idGenerator.nextId()).thenReturn(globalTxId);
    when(joinPoint.getSignature()).thenReturn(methodSignature);
    when(methodSignature.getMethod()).thenReturn(this.getClass().getDeclaredMethod("doNothing"));
    // setup the default value of SagaStart
    when(sagaStart.autoClose()).thenReturn(true);
  }

  @Test
  public void newGlobalTxIdInSagaStart() throws Throwable {
    omegaContext = new OmegaContext(idGenerator);
    aspect = new SagaStartAspect(sender, omegaContext);
    aspect.advise(joinPoint, sagaStart);

    TxEvent startedEvent = messages.get(0);

    MatcherAssert.assertThat(startedEvent.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(startedEvent.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(startedEvent.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(startedEvent.type(), is(EventType.SagaStartedEvent));

    TxEvent endedEvent = messages.get(1);

    MatcherAssert.assertThat(endedEvent.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(endedEvent.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(endedEvent.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(endedEvent.type(), is(EventType.SagaEndedEvent));

    MatcherAssert.assertThat(omegaContext.globalTxId(), is(nullValue()));
    MatcherAssert.assertThat(omegaContext.localTxId(), is(nullValue()));
  }

  @Test
  public void dontSendingSagaEndMessage() throws Throwable {
    when(sagaStart.autoClose()).thenReturn(false);
    omegaContext = new OmegaContext(idGenerator);
    aspect = new SagaStartAspect(sender, omegaContext);

    aspect.advise(joinPoint, sagaStart);
    MatcherAssert.assertThat(messages.size(), is(1));
    TxEvent startedEvent = messages.get(0);

    MatcherAssert.assertThat(startedEvent.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(startedEvent.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(startedEvent.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(startedEvent.type(), is(EventType.SagaStartedEvent));

    MatcherAssert.assertThat(omegaContext.globalTxId(), is(nullValue()));
    MatcherAssert.assertThat(omegaContext.localTxId(), is(nullValue()));
  }

  @Test
  public void clearContextOnSagaStartError() throws Throwable {
    omegaContext = new OmegaContext(idGenerator);
    aspect = new SagaStartAspect(sender, omegaContext);
    RuntimeException oops = new RuntimeException("oops");

    when(joinPoint.proceed()).thenThrow(oops);

    try {
      aspect.advise(joinPoint, sagaStart);
      expectFailing(RuntimeException.class);
    } catch (RuntimeException e) {
      MatcherAssert.assertThat(e, is(oops));
    }

    MatcherAssert.assertThat(messages.size(), is(2));
    TxEvent event = messages.get(0);

    MatcherAssert.assertThat(event.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(event.type(), is(EventType.SagaStartedEvent));

    event = messages.get(1);

    MatcherAssert.assertThat(event.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(event.type(), is(EventType.TxAbortedEvent));

    MatcherAssert.assertThat(omegaContext.globalTxId(), is(nullValue()));
    MatcherAssert.assertThat(omegaContext.localTxId(), is(nullValue()));
  }

  @Test
  public void clearContextOnSagaStartErrorWithAkka() throws Throwable {
    omegaContext = new OmegaContext(idGenerator, AlphaMetas.builder().akkaEnabled(true).build());
    aspect = new SagaStartAspect(sender, omegaContext);
    RuntimeException oops = new RuntimeException("oops");

    when(joinPoint.proceed()).thenThrow(oops);

    try {
      aspect.advise(joinPoint, sagaStart);
      expectFailing(RuntimeException.class);
    } catch (RuntimeException e) {
      MatcherAssert.assertThat(e, is(oops));
    }

    MatcherAssert.assertThat(messages.size(), is(2));
    TxEvent event = messages.get(0);

    MatcherAssert.assertThat(event.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(event.type(), is(EventType.SagaStartedEvent));

    event = messages.get(1);

    MatcherAssert.assertThat(event.globalTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.localTxId(), is(globalTxId));
    MatcherAssert.assertThat(event.parentTxId(), is(nullValue()));
    MatcherAssert.assertThat(event.type(), is(EventType.SagaAbortedEvent));

    MatcherAssert.assertThat(omegaContext.globalTxId(), is(nullValue()));
    MatcherAssert.assertThat(omegaContext.localTxId(), is(nullValue()));
  }

  @Test
  public void useGlobalDefaultTimeoutFromPropertiesWhenAnnotationNotSet() throws Throwable {
    when(sagaStart.timeout()).thenReturn(-1);
    OmegaTransactionProperties properties = new OmegaTransactionProperties();
    properties.getSaga().setDefaultTimeout(30);

    omegaContext = new OmegaContext(idGenerator);
    aspect = new SagaStartAspect(sender, omegaContext, properties);
    aspect.advise(joinPoint, sagaStart);

    MatcherAssert.assertThat(messages.get(0).timeout(), is(30));
  }

  @Test
  public void annotationTimeoutTakesPrecedenceOverGlobalDefault() throws Throwable {
    when(sagaStart.timeout()).thenReturn(10);
    OmegaTransactionProperties properties = new OmegaTransactionProperties();
    properties.getSaga().setDefaultTimeout(30);

    omegaContext = new OmegaContext(idGenerator);
    aspect = new SagaStartAspect(sender, omegaContext, properties);
    aspect.advise(joinPoint, sagaStart);

    MatcherAssert.assertThat(messages.get(0).timeout(), is(10));
  }

  @Test
  public void reflectRefreshedGlobalDefaultTimeout() throws Throwable {
    when(sagaStart.timeout()).thenReturn(-1);
    OmegaTransactionProperties properties = new OmegaTransactionProperties();
    properties.getSaga().setDefaultTimeout(30);

    omegaContext = new OmegaContext(idGenerator);
    aspect = new SagaStartAspect(sender, omegaContext, properties);

    aspect.advise(joinPoint, sagaStart);
    MatcherAssert.assertThat(messages.get(0).timeout(), is(30));

    // simulate a Nacos config hot reload: the same properties instance is rebound with a new value
    messages.clear();
    properties.getSaga().setDefaultTimeout(60);

    aspect.advise(joinPoint, sagaStart);
    MatcherAssert.assertThat(messages.get(0).timeout(), is(60));
  }

  private String doNothing() {
    return "doNothing";
  }
}
