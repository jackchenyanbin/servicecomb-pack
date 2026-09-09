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

/**
 * Configuration properties of Omega transaction, bound from the {@code omega} prefix.
 * <p>
 * It is registered as a {@code @ConfigurationProperties} bean (see the spring configuration in
 * omega-spring-tx), so that the values can be refreshed dynamically at runtime, e.g. Nacos config
 * hot reload. Spring Cloud rebinds the very same bean instance on a refresh event, and the aspects
 * read the values on every invocation, therefore a refreshed value takes effect immediately without
 * restarting the application.
 * <p>
 * This class is a plain POJO on purpose, so that the omega-transaction module does not need to
 * depend on Spring Boot.
 */
public class OmegaTransactionProperties {

    private Saga saga = new Saga();

    private Tcc tcc = new Tcc();

    public Saga getSaga() {
        return saga;
    }

    public void setSaga(Saga saga) {
        this.saga = saga;
    }

    public Tcc getTcc() {
        return tcc;
    }

    public void setTcc(Tcc tcc) {
        this.tcc = tcc;
    }

    public static class Saga {

        /**
         * Global default saga timeout, in seconds. It is used when {@code @SagaStart} does not set the
         * timeout explicitly. Bound from {@code omega.saga.default-timeout}. 0 means never timeout.
         */
        private int defaultTimeout = 0;

        public int getDefaultTimeout() {
            return defaultTimeout;
        }

        public void setDefaultTimeout(int defaultTimeout) {
            this.defaultTimeout = defaultTimeout;
        }
    }

    public static class Tcc {

        /**
         * Global default TCC timeout, in seconds. It is used when {@code @TccStart} does not set the
         * timeout explicitly. Bound from {@code omega.tcc.default-timeout}. 0 means never timeout.
         */
        private int defaultTimeout = 0;

        public int getDefaultTimeout() {
            return defaultTimeout;
        }

        public void setDefaultTimeout(int defaultTimeout) {
            this.defaultTimeout = defaultTimeout;
        }
    }
}
