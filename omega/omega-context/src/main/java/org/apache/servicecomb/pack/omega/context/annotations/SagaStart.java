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

package org.apache.servicecomb.pack.omega.context.annotations;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Indicates the annotated method will start a saga.
 */
@Retention(RUNTIME)
@Target(METHOD)
public @interface SagaStart {

  /**
   * Saga timeout, in seconds. <br>
   * Default value is -1, which means the timeout is not explicitly set on the annotation, and the
   * global default timeout configured by {@code omega.saga.default-timeout} will be used instead
   * (this value can be refreshed at runtime, e.g. Nacos config hot reload).
   * If neither the annotation nor the configuration specifies a timeout, 0 is used, which means never timeout.
   *
   * @return
   */
  int timeout() default -1;

  /**
   * Sending out SagaEnded event to Alpha once the SagaStart annotated method is finished without any error.
   * Default value is true, which means Omega sends out the SagaEnded event to Alpha once the annotated method is finished.
   * Value is false, which means Omega never sends out the SagaEnded event to Alpha once the annotated method is finished.
   */
  boolean autoClose() default true;
}
