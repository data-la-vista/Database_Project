package com.alexu.dispatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "dispatch")
public class DispatchProperties {

    private Priority priority = new Priority();
    private Assignment assignment = new Assignment();
    private Jwt jwt = new Jwt();

    public Priority getPriority() {
        return priority;
    }

    public void setPriority(Priority priority) {
        this.priority = priority;
    }

    public Assignment getAssignment() {
        return assignment;
    }

    public void setAssignment(Assignment assignment) {
        this.assignment = assignment;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public static class Priority {
        private Map<Integer, Double> severityWeights = new LinkedHashMap<>(Map.of(
                1, 10.0,
                2, 20.0,
                3, 30.0,
                4, 40.0,
                5, 50.0
        ));
        private double agingRatePerMinute = 15.0;

        public Map<Integer, Double> getSeverityWeights() {
            return severityWeights;
        }

        public void setSeverityWeights(Map<Integer, Double> severityWeights) {
            this.severityWeights = severityWeights;
        }

        public double getAgingRatePerMinute() {
            return agingRatePerMinute;
        }

        public void setAgingRatePerMinute(double agingRatePerMinute) {
            this.agingRatePerMinute = agingRatePerMinute;
        }

        public double weightFor(int severity) {
            return severityWeights.getOrDefault(severity, severity * 10.0);
        }
    }

    public static class Assignment {
        private int maxBatchSize = 50;
        private Retry retry = new Retry();

        public int getMaxBatchSize() {
            return maxBatchSize;
        }

        public void setMaxBatchSize(int maxBatchSize) {
            this.maxBatchSize = maxBatchSize;
        }

        public Retry getRetry() {
            return retry;
        }

        public void setRetry(Retry retry) {
            this.retry = retry;
        }

        public static class Retry {
            private int maxAttempts = 5;
            private long initialBackoffMs = 20;
            private long maxBackoffMs = 150;

            public int getMaxAttempts() {
                return maxAttempts;
            }

            public void setMaxAttempts(int maxAttempts) {
                this.maxAttempts = maxAttempts;
            }

            public long getInitialBackoffMs() {
                return initialBackoffMs;
            }

            public void setInitialBackoffMs(long initialBackoffMs) {
                this.initialBackoffMs = initialBackoffMs;
            }

            public long getMaxBackoffMs() {
                return maxBackoffMs;
            }

            public void setMaxBackoffMs(long maxBackoffMs) {
                this.maxBackoffMs = maxBackoffMs;
            }
        }
    }

    public static class Jwt {
        private String secret = "AlexandriaUnivRapidDispatchPhase1SecretKeyChangeMe2026!";
        private long expirationMs = 86_400_000L;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getExpirationMs() {
            return expirationMs;
        }

        public void setExpirationMs(long expirationMs) {
            this.expirationMs = expirationMs;
        }
    }
}
