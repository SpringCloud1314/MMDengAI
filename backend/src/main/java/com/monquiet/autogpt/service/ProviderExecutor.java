package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.monquiet.autogpt.dto.ProxyGatewayRouteResult;
import jakarta.servlet.http.HttpServletRequest;

public interface ProviderExecutor {
    String getProviderCode();

    ProviderExecutionResult executeChatCompletions(ProxyGatewayRouteResult route,
                                                   JsonNode payload,
                                                   HttpServletRequest request) throws Exception;

    default ProviderStreamResult executeChatCompletionsStream(ProxyGatewayRouteResult route,
                                                              JsonNode payload,
                                                              HttpServletRequest request) throws Exception {
        throw new UnsupportedOperationException("streaming not supported");
    }

    default ProviderExecutionResult executeResponses(ProxyGatewayRouteResult route,
                                                     JsonNode payload,
                                                     HttpServletRequest request) throws Exception {
        throw new UnsupportedOperationException("responses not supported");
    }

    default ProviderStreamResult executeResponsesStream(ProxyGatewayRouteResult route,
                                                        JsonNode payload,
                                                        HttpServletRequest request) throws Exception {
        throw new UnsupportedOperationException("responses streaming not supported");
    }
}
