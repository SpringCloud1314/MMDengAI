package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProxyGatewayAuthContext;
import com.monquiet.autogpt.service.ProxyGatewayService;
import com.monquiet.autogpt.service.ProxyKeyAuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/v1")
public class ProxyGatewayController {

    @Autowired
    private ProxyKeyAuthService proxyKeyAuthService;

    @Autowired
    private ProxyGatewayService proxyGatewayService;

    @GetMapping("/models")
    public ResponseEntity<Object> models(HttpServletRequest request) {
        try {
            ProxyGatewayAuthContext authContext = proxyKeyAuthService.authenticate(request);
            if (authContext == null) {
                return openAiError(HttpStatus.UNAUTHORIZED, "invalid_api_key", "Invalid or missing API key");
            }
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(proxyGatewayService.buildModelsResponse(authContext));
        } catch (IllegalArgumentException ex) {
            return openAiError(HttpStatus.FORBIDDEN, "insufficient_quota", ex.getMessage());
        }
    }

    @PostMapping("/chat/completions")
    public ResponseEntity<Object> chatCompletions(HttpServletRequest request,
                                                  @RequestBody(required = false) JsonNode payload) {
        try {
            ProxyGatewayAuthContext authContext = proxyKeyAuthService.authenticate(request);
            if (authContext == null) {
                return openAiError(HttpStatus.UNAUTHORIZED, "invalid_api_key", "Invalid or missing API key");
            }
            return proxyGatewayService.proxyChatCompletions(authContext, payload, request);
        } catch (IllegalArgumentException ex) {
            return openAiError(HttpStatus.FORBIDDEN, "insufficient_quota", ex.getMessage());
        } catch (Exception ex) {
            return openAiError(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error", "proxy gateway error");
        }
    }

    @PostMapping("/responses")
    public ResponseEntity<Object> responses(HttpServletRequest request,
                                            @RequestBody(required = false) JsonNode payload) {
        try {
            ProxyGatewayAuthContext authContext = proxyKeyAuthService.authenticate(request);
            if (authContext == null) {
                return openAiError(HttpStatus.UNAUTHORIZED, "invalid_api_key", "Invalid or missing API key");
            }
            return proxyGatewayService.proxyResponses(authContext, payload, request);
        } catch (IllegalArgumentException ex) {
            return openAiError(HttpStatus.FORBIDDEN, "insufficient_quota", ex.getMessage());
        } catch (Exception ex) {
            return openAiError(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error", "proxy gateway error");
        }
    }

    private ResponseEntity<Object> openAiError(HttpStatus status, String type, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("message", message);
        error.put("type", type);
        error.put("code", type);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", error);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }
}
