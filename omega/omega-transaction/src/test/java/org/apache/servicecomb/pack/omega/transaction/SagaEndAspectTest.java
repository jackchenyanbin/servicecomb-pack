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
import org.apache.servicecomb.pack.omega.context.IdGenerator;
import org.apache.servicecomb.pack.omega.context.OmegaContext;
import org.apache.servicecomb.pack.omega.context.annotations.SagaEnd;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SagaEndAspectTest {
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
  private final SagaEnd sagaEnd = Mockito.mock(SagaEnd.class);

  private final OmegaContext omegaContext = Mockito.mock(OmegaContext.class);
  private SagaEndAspect aspect;

  @Before
  public void setUp() throws Exception {
    when(omegaContext.globalTxId()).thenReturn(globalTxId);
    when(omegaContext.localTxId()).thenReturn(globalTxId);
    when(joinPoint.getSignature()).thenReturn(methodSignature);
    when(methodSignature.getMethod()).thenReturn(this.getClass().getDeclaredMethod("doNothing"));
  }

  @Test
  public void sagaEndWithoutError() throws Throwable {
    aspect = new SagaEndAspect(sender, omegaContext);
    aspect.advise(joinPoint, sagaEnd);
      MatcherAssert.assertThat(messages.size(), is(1));
    TxEvent endedEvent = messages.get(0);

      MatcherAssert.assertThat(endedEvent.globalTxId(), is(globalTxId));
      MatcherAssert.assertThat(endedEvent.localTxId(), is(globalTxId));
      MatcherAssert.assertThat(endedEvent.parentTxId(), is(nullValue()));
      MatcherAssert.assertThat(endedEvent.type(), is(EventType.SagaEndedEvent));

    verify(omegaContext).clear();
  }



  @Test
  public void sagaEndWithErrors() throws Throwable {

    aspect = new SagaEndAspect(sender, omegaContext);
    RuntimeException oops = new RuntimeException("oops");

    when(joinPoint.proceed()).thenThrow(oops);

    try {
      aspect.advise(joinPoint, sagaEnd);
      expectFailing(RuntimeException.class);
    } catch (RuntimeException e) {
        MatcherAssert.assertThat(e, is(oops));
    }

      MatcherAssert.assertThat(messages.size(), is(1));
    TxEvent event = messages.get(0);

      MatcherAssert.assertThat(event.globalTxId(), is(globalTxId));
      MatcherAssert.assertThat(event.localTxId(), is(globalTxId));
      MatcherAssert.assertThat(event.parentTxId(), is(nullValue()));
      MatcherAssert.assertThat(event.type(), is(EventType.SagaAbortedEvent));

    verify(omegaContext).clear();
  }




  private String doNothing() {
    return "doNothing";
  }
}
