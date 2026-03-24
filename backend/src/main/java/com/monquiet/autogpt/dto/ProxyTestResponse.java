package com.monquiet.autogpt.dto;

import lombok.Data;

@Data
public class ProxyTestResponse {
    private boolean ok;
    private String ip;
    private String colo;
    private String loc;
    private String ts;
    private String message;

    public static ProxyTestResponse failed(String message) {
        ProxyTestResponse r = new ProxyTestResponse();
        r.setOk(false);
        r.setMessage(message);
        return r;
    }
}
