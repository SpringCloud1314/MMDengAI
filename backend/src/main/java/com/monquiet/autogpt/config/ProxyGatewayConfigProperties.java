package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.proxy.gateway")
public class ProxyGatewayConfigProperties {
    /**
     * Upstream base URL for Codex OAuth-backed responses requests.
     * Example: https://chatgpt.com/backend-api/codex
     */
    private String codexBaseUrl = "https://chatgpt.com/backend-api/codex";

    /**
     * Responses path appended to codexBaseUrl when codexResponsesUrl is not set.
     */
    private String codexResponsesPath = "/responses";

    /**
     * Optional full URL override for Codex responses.
     */
    private String codexResponsesUrl;

    /**
     * Upstream base URL for OpenAI-compatible requests.
     * Example: https://api.openai.com
     */
    private String baseUrl = "https://api.openai.com";

    /**
     * Chat completions path appended to baseUrl when chatCompletionsUrl is not set.
     */
    private String chatCompletionsPath = "/v1/chat/completions";

    /**
     * Optional full URL override for chat completions.
     */
    private String chatCompletionsUrl;

    /**
     * Responses path appended to baseUrl when responsesUrl is not set.
     */
    private String responsesPath = "/v1/responses";

    /**
     * Optional full URL override for responses.
     */
    private String responsesUrl;
}
