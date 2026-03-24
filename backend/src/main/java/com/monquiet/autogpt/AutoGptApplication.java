package com.monquiet.autogpt;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.monquiet.autogpt.mapper")
public class AutoGptApplication {

    public static void main(String[] args) {
        SpringApplication.run(AutoGptApplication.class, args);
    }
}
