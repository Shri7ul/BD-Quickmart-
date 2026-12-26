package com.bdquickmart.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Application-level configuration bound from environment variables.
 *
 * <p>Prefix: {@code app.}. Values are overridable via
 * {@code APP_*} environment variables, for example {@code APP_API_VERSION=v1}.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Api api,
        Cors cors,
        Ai ai) {

    public record Api(String version, String basePath) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Ai(String geminiApiKey, String groqApiKey, String chatModel,
                     String embeddingModel, boolean enabled, String groqModel,
                     String groqBaseUrl, int maxMessageLength, int maxHistoryTurns,
                     int maxToolIterations, int timeoutSeconds, int rateLimitPerMinute,
                     int retryBackoffMillis) {

        public String resolvedGroqModel() {
            return (groqModel == null || groqModel.isBlank())
                    ? "openai/gpt-oss-120b" : groqModel.trim();
        }

        public String resolvedGroqBaseUrl() {
            String base = (groqBaseUrl == null || groqBaseUrl.isBlank())
                    ? "https://api.groq.com/openai/v1" : groqBaseUrl.trim();
            return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        }

        public int resolvedMaxMessageLength() {
            return maxMessageLength > 0 ? maxMessageLength : 500;
        }

        public int resolvedMaxHistoryTurns() {
            return maxHistoryTurns > 0 ? maxHistoryTurns : 10;
        }

        public int resolvedMaxToolIterations() {
            return maxToolIterations > 0 ? maxToolIterations : 4;
        }

        public int resolvedTimeoutSeconds() {
            return timeoutSeconds > 0 ? timeoutSeconds : 15;
        }

        public int resolvedRateLimitPerMinute() {
            return rateLimitPerMinute > 0 ? rateLimitPerMinute : 20;
        }

        public int resolvedRetryBackoffMillis() {
            return retryBackoffMillis > 0 ? retryBackoffMillis : 400;
        }

        public boolean hasGroqKey() {
            return groqApiKey != null && !groqApiKey.isBlank();
        }
    }
}
