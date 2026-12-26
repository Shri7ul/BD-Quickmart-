package com.bdquickmart.modules.ai;

import com.bdquickmart.config.AppProperties;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Minimal Groq (OpenAI-compatible) chat-completions client.
 *
 * <p>Uses the JDK {@link HttpClient} with a per-request timeout bounded by the
 * caller's remaining budget. The API key is read from {@link AppProperties.Ai}
 * (env {@code GROQ_API_KEY}) and is only ever placed in the Authorization
 * header — it is never logged and never included in error messages.
 */
@Component
public class GroqClient {

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public GroqClient(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public ChatCompletionResponse complete(ChatCompletionRequest request, Duration timeout) {
        AppProperties.Ai ai = appProperties.ai();
        long timeoutMillis = Math.max(200L, timeout.toMillis());
        HttpRequest httpRequest;
        try {
            String body = objectMapper.writeValueAsString(request);
            httpRequest = HttpRequest.newBuilder(
                            URI.create(ai.resolvedGroqBaseUrl() + "/chat/completions"))
                    .timeout(Duration.ofMillis(timeoutMillis))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer " + ai.groqApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
        } catch (IllegalArgumentException | IOException ex) {
            throw new GroqException(false, 0, "Could not build Groq request");
        }
        try {
            HttpResponse<String> response = httpClient.send(httpRequest,
                    HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return objectMapper.readValue(response.body(), ChatCompletionResponse.class);
            }
            boolean retryable = status == 429 || status >= 500;
            throw new GroqException(retryable, status, "Groq returned HTTP " + status);
        } catch (HttpTimeoutException ex) {
            throw new GroqException(false, 0, "Groq request timed out");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new GroqException(false, 0, "Groq request interrupted");
        } catch (IOException ex) {
            throw new GroqException(true, 0, "Groq request failed");
        }
    }

    // ------------------------------------------------------------------
    // Wire DTOs (OpenAI-compatible chat completions)
    // ------------------------------------------------------------------

    public record ChatCompletionRequest(
            String model,
            List<Message> messages,
            List<Tool> tools,
            @JsonProperty("tool_choice") String toolChoice,
            Double temperature,
            @JsonProperty("max_completion_tokens") Integer maxCompletionTokens) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(
            String role,
            String content,
            @JsonProperty("tool_calls") List<ToolCall> toolCalls,
            @JsonProperty("tool_call_id") String toolCallId) {

        public static Message system(String content) {
            return new Message("system", content, null, null);
        }

        public static Message user(String content) {
            return new Message("user", content, null, null);
        }

        public static Message assistant(String content, List<ToolCall> toolCalls) {
            return new Message("assistant", content, toolCalls, null);
        }

        public static Message tool(String toolCallId, String content) {
            return new Message("tool", content, null, toolCallId);
        }
    }

    public record Tool(String type, Function function) {

        public static Tool function(String name, String description, Map<String, Object> parameters) {
            return new Tool("function", new Function(name, description, parameters));
        }
    }

    public record Function(String name, String description, Map<String, Object> parameters) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatCompletionResponse(List<Choice> choices) {

        public Choice firstChoice() {
            return choices == null || choices.isEmpty() ? null : choices.get(0);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(Message message, @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolCall(String id, String type, FunctionCall function) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FunctionCall(String name, String arguments) {
    }
}
