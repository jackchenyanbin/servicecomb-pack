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
 * Resolves the effective transaction timeout, following the priority:
 * explicit timeout declared on the annotation &gt; global default timeout loaded from
 * configuration &gt; 0 (which means never timeout).
 */
public final class TransactionTimeoutResolver {

    /**
     * Sentinel value used as the default of the {@code timeout} attribute in
     * {@link org.apache.servicecomb.pack.omega.context.annotations.SagaStart} and
     * {@link org.apache.servicecomb.pack.omega.context.annotations.TccStart}, indicating that the
     * timeout is not explicitly set on the annotation.
     */
    public static final int NOT_SET = -1;

    private TransactionTimeoutResolver() {
    }

    /**
     * @param annotationTimeout the timeout value declared on the annotation, {@link #NOT_SET} if it is
     *                          not explicitly set by the user
     * @param defaultTimeout    the global default timeout loaded from configuration, 0 if it is not
     *                          configured
     * @return the effective timeout in seconds, 0 means never timeout
     */
    public static int resolve(int annotationTimeout, int defaultTimeout) {
        if (annotationTimeout != NOT_SET) {
            return Math.max(annotationTimeout, 0);
        }
        return Math.max(defaultTimeout, 0);
    }
}
