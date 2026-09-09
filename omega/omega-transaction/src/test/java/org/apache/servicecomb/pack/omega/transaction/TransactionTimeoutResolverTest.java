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

import org.hamcrest.MatcherAssert;
import org.junit.Test;

import static org.hamcrest.core.Is.is;

public class TransactionTimeoutResolverTest {

    @Test
    public void annotationTimeoutTakesPrecedenceOverDefaultTimeout() {
        MatcherAssert.assertThat(TransactionTimeoutResolver.resolve(10, 30), is(10));
    }

    @Test
    public void explicitZeroOnAnnotationMeansNeverTimeoutAndTakesPrecedence() {
        MatcherAssert.assertThat(TransactionTimeoutResolver.resolve(0, 30), is(0));
    }

    @Test
    public void defaultTimeoutIsUsedWhenAnnotationTimeoutIsNotSet() {
        MatcherAssert.assertThat(TransactionTimeoutResolver.resolve(TransactionTimeoutResolver.NOT_SET, 30), is(30));
    }

    @Test
    public void zeroIsUsedWhenNeitherAnnotationNorDefaultTimeoutIsSet() {
        MatcherAssert.assertThat(TransactionTimeoutResolver.resolve(TransactionTimeoutResolver.NOT_SET, 0), is(0));
    }

    @Test
    public void negativeValueIsNormalizedToZero() {
        MatcherAssert.assertThat(TransactionTimeoutResolver.resolve(TransactionTimeoutResolver.NOT_SET, -5), is(0));
        MatcherAssert.assertThat(TransactionTimeoutResolver.resolve(-5, 30), is(0));
    }
}
