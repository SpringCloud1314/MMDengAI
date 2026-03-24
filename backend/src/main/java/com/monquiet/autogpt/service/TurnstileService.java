package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.config.TurnstileConfigProperties;
import jakarta.servlet.http.HttpServletRequest;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class TurnstileService {

    private static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    @Autowired
    private TurnstileConfigProperties properties;

    @Autowired
    @Qualifier("defaultOkHttpClient")
    private OkHttpClient defaultOkHttpClient;

    @Autowired
    private ObjectMapper objectMapper;

    public boolean isEnabled() {
        return StringUtils.hasText(properties.getSiteKey()) && StringUtils.hasText(properties.getSecret());
    }

    public String getSiteKey() {
        return properties.getSiteKey();
    }

    public boolean verify(String token, HttpServletRequest request) {
        if (!isEnabled()) {
            return true;
        }
        if (!StringUtils.hasText(token)) {
            return false;
        }
        String ip = request != null ? request.getRemoteAddr() : null;
        RequestBody form = new FormBody.Builder()
                .add("secret", properties.getSecret())
                .add("response", token)
                .add("remoteip", ip != null ? ip : "")
                .build();
        Request httpRequest = new Request.Builder()
                .url(VERIFY_URL)
                .post(form)
                .build();
        try (Response response = defaultOkHttpClient.newCall(httpRequest).execute()) {
            if (response.body() == null) {
                return false;
            }
            JsonNode json = objectMapper.readTree(response.body().string());
            return json.has("success") && json.get("success").asBoolean(false);
        } catch (Exception e) {
            return false;
        }
    }
}
