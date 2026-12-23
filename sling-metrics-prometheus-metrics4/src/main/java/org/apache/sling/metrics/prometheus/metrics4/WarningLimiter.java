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

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

/** Tracks repeat failures within one registry without retaining every metric name. */
final class WarningLimiter {
    private static final long INTERVAL = TimeUnit.MINUTES.toNanos(1);
    static final int MAX_TRACKED_METRICS = 256;

    private final ConcurrentMap<String, Long> lastWarnings = new ConcurrentHashMap<>();
    private Long lastOverflowWarning;

    Decision acquire(String metricName, long now) {
        if (isRecent(lastWarnings.get(metricName), now)) {
            return Decision.REPEAT;
        }
        synchronized (lastWarnings) {
            Long previous = lastWarnings.get(metricName);
            if (isRecent(previous, now)) {
                return Decision.REPEAT;
            }
            if (previous == null && lastWarnings.size() >= MAX_TRACKED_METRICS) {
                lastWarnings.values().removeIf(last -> !isRecent(last, now));
                if (lastWarnings.size() >= MAX_TRACKED_METRICS) {
                    if (isRecent(lastOverflowWarning, now)) {
                        return Decision.REPEAT;
                    }
                    lastOverflowWarning = now;
                    return Decision.OVERFLOW;
                }
            }
            lastWarnings.put(metricName, now);
            return Decision.WARN;
        }
    }

    private static boolean isRecent(Long previous, long now) {
        return previous != null && now - previous < INTERVAL;
    }

    enum Decision {
        WARN, OVERFLOW, REPEAT
    }
}
