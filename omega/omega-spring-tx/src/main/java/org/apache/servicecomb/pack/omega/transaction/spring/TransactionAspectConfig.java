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

package org.apache.servicecomb.pack.omega.transaction.spring;

import org.apache.servicecomb.pack.omega.context.OmegaContext;
import org.apache.servicecomb.pack.omega.transaction.CallbackContext;
import org.apache.servicecomb.pack.omega.transaction.CompensationMessageHandler;
import org.apache.servicecomb.pack.omega.transaction.MessageHandler;
import org.apache.servicecomb.pack.omega.transaction.OmegaTransactionProperties;
import org.apache.servicecomb.pack.omega.transaction.SagaMessageSender;
import org.apache.servicecomb.pack.omega.transaction.SagaStartAspect;
import org.apache.servicecomb.pack.omega.transaction.TransactionAspect;
import org.apache.servicecomb.pack.omega.transaction.tcc.CoordinateMessageHandler;
import org.apache.servicecomb.pack.omega.transaction.tcc.ParametersContext;
import org.apache.servicecomb.pack.omega.transaction.tcc.TccMessageHandler;
import org.apache.servicecomb.pack.omega.transaction.tcc.TccMessageSender;
import org.apache.servicecomb.pack.omega.transaction.tcc.TccParticipatorAspect;
import org.apache.servicecomb.pack.omega.transaction.tcc.TccStartAspect;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@Configuration
@EnableAspectJAutoProxy
public class TransactionAspectConfig {

  /**
   * Bound from the {@code omega} prefix. Registered as a {@code @ConfigurationProperties} bean so
   * that Spring Cloud rebinds this very instance on a config refresh event (e.g. Nacos hot reload),
   * which lets {@code omega.saga.default-timeout} and {@code omega.tcc.default-timeout} be changed
   * at runtime without restarting the application.
   */
  @Bean
  @ConfigurationProperties(prefix = "omega")
  OmegaTransactionProperties omegaTransactionProperties() {
    return new OmegaTransactionProperties();
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('saga')")
  MessageHandler messageHandler(SagaMessageSender sender,
      @Qualifier("compensationContext") CallbackContext context, OmegaContext omegaContext) {
    return new CompensationMessageHandler(sender, context);
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('saga')")
  SagaStartAspect sagaStartAspect(SagaMessageSender sender, OmegaContext context,
                                  OmegaTransactionProperties properties) {
    return new SagaStartAspect(sender, context, properties);
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('saga')")
  TransactionAspect transactionAspect(SagaMessageSender sender, OmegaContext context) {
    return new TransactionAspect(sender, context);
  }

  @ConditionalOnExpression("'${omega.spec.names}'.contains('saga')")
  @Bean
  CompensableAnnotationProcessor compensableAnnotationProcessor(OmegaContext omegaContext,
      @Qualifier("compensationContext") CallbackContext compensationContext) {
    return new CompensableAnnotationProcessor(omegaContext, compensationContext);
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('tcc')")
  TccMessageHandler coordinateMessageHandler(
      TccMessageSender tccMessageSender,
      @Qualifier("coordinateContext") CallbackContext coordinateContext,
      OmegaContext omegaContext,
      ParametersContext parametersContext) {
    return new CoordinateMessageHandler(tccMessageSender, coordinateContext, omegaContext, parametersContext);
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('tcc')")
  TccStartAspect tccStartAspect(
      TccMessageSender tccMessageSender,
      OmegaContext context,
      OmegaTransactionProperties properties) {
    return new TccStartAspect(tccMessageSender, context, properties);
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('tcc')")
  TccParticipatorAspect tccParticipatorAspect(
      TccMessageSender tccMessageSender,
      OmegaContext context, ParametersContext parametersContext) {
    return new TccParticipatorAspect(tccMessageSender, context, parametersContext);
  }

  @Bean
  @ConditionalOnExpression("'${omega.spec.names}'.contains('tcc')")
  ParticipateAnnotationProcessor participateAnnotationProcessor(OmegaContext omegaContext,
      @Qualifier("coordinateContext") CallbackContext coordinateContext) {
    return new ParticipateAnnotationProcessor(omegaContext, coordinateContext);
  }
}
