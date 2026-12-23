/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.sling.metrics.prometheus.metrics4;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.sling.commons.metrics.reporting.util.WarningLimiter;

/** Adds an overflow warning to the adapter's per-metric warning policy. */
final class CollectionWarnings {
    private static final long OVERFLOW_INTERVAL = TimeUnit.MINUTES.toNanos(1);

    private final WarningLimiter<String> limiter = new WarningLimiter<>();
    private final AtomicReference<Long> lastOverflowWarning = new AtomicReference<>();

    Decision acquire(String metricName, long now) {
        return switch (limiter.tryAcquire(metricName, now)) {
            case WARN -> Decision.WARN;
            case REPEAT -> Decision.REPEAT;
            case AT_CAPACITY -> reserveOverflowWarning(now) ? Decision.OVERFLOW : Decision.REPEAT;
        };
    }

    private boolean reserveOverflowWarning(long now) {
        Long previous = lastOverflowWarning.get();
        return (previous == null || now - previous >= OVERFLOW_INTERVAL)
                && lastOverflowWarning.compareAndSet(previous, now);
    }

    enum Decision {
        WARN, OVERFLOW, REPEAT
    }
}
