/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.sling.metrics.prometheus.metrics4;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Assert;
import org.junit.Test;

/** Tests warning isolation and bounded capacity in {@link WarningLimiter}. */
public class WarningLimiterTest {
    /** A failure does not consume another instrument's or registry's first warning. */
    @Test
    public void limitsRepeatsPerMetricAndRegistry() {
        WarningLimiter first = new WarningLimiter();
        WarningLimiter second = new WarningLimiter();
        long start = -10;
        long interval = TimeUnit.MINUTES.toNanos(1);

        Assert.assertEquals(WarningLimiter.Decision.WARN, first.acquire("a", start));
        Assert.assertEquals(WarningLimiter.Decision.REPEAT, first.acquire("a", start + interval - 1));
        Assert.assertEquals(WarningLimiter.Decision.WARN, first.acquire("b", start + interval - 1));
        Assert.assertEquals(WarningLimiter.Decision.WARN, second.acquire("a", start + interval - 1));
        Assert.assertEquals(WarningLimiter.Decision.WARN, first.acquire("a", start + interval));
        Assert.assertEquals(WarningLimiter.Decision.REPEAT, first.acquire("b", start + interval));
    }

    /** Untracked failures share a diagnostic when full; expired entries free capacity. */
    @Test
    public void sharesOverflowAndReusesExpiredCapacity() {
        WarningLimiter limiter = new WarningLimiter();
        long interval = TimeUnit.MINUTES.toNanos(1);
        for (int i = 0; i < WarningLimiter.MAX_TRACKED_METRICS; i++) {
            Assert.assertEquals(WarningLimiter.Decision.WARN, limiter.acquire("metric" + i, 0));
        }

        Assert.assertEquals(WarningLimiter.Decision.OVERFLOW, limiter.acquire("overflow", 1));
        Assert.assertEquals(WarningLimiter.Decision.REPEAT, limiter.acquire("another", interval - 1));
        Assert.assertEquals(WarningLimiter.Decision.REPEAT, limiter.acquire("metric0", interval - 1));
        Assert.assertEquals(WarningLimiter.Decision.WARN, limiter.acquire("another", interval));
        Assert.assertEquals(WarningLimiter.Decision.REPEAT, limiter.acquire("another", interval + 1));
    }

    /**
     * Concurrent requests at expiry produce one fresh warning for the metric.
     * @throws Exception if a competing request fails to complete
     */
    @Test
    public void allowsOnlyOneConcurrentWarningWhenAMetricExpires() throws Exception {
        WarningLimiter limiter = new WarningLimiter();
        Assert.assertEquals(WarningLimiter.Decision.WARN, limiter.acquire("shared", 0));
        long expiry = TimeUnit.MINUTES.toNanos(1);
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService callers = Executors.newFixedThreadPool(2);
        try {
            Future<WarningLimiter.Decision> first = callers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return limiter.acquire("shared", expiry);
            });
            start.await(5, TimeUnit.SECONDS);
            WarningLimiter.Decision second = limiter.acquire("shared", expiry);
            Assert.assertNotEquals(second, first.get(5, TimeUnit.SECONDS));
        } finally {
            callers.shutdownNow();
        }
    }
}
