package com.monquiet.autogpt.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class AppTimeZoneConfig {

    @Value("${app.timezone:Asia/Shanghai}")
    private String appTimeZone;

    @PostConstruct
    public void init() {
        TimeZone.setDefault(TimeZone.getTimeZone(appTimeZone));
    }
}
