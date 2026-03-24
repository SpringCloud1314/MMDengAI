package com.monquiet.autogpt.config;

import com.github.zhkl0228.impersonator.ImpersonatorApi;
import com.github.zhkl0228.impersonator.ImpersonatorFactory;
import okhttp3.OkHttpClient;
import okhttp3.OkHttpClientFactory;
import okhttp3.ConnectionSpec;
import okhttp3.TlsVersion;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Configuration
public class OkHttpConfig {

    @Bean
    @Qualifier("impersonatorOkHttpClient")
    public OkHttpClient impersonatorOkHttpClient() {
        try {
            // 使用 impersonator 强制伪造 Chrome 指纹
            ImpersonatorApi api = ImpersonatorFactory.macChrome();
            OkHttpClient baseClient = OkHttpClientFactory.create(api).newHttpClient();

            return baseClient.newBuilder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .build();
        } catch (Exception e) {
            throw new RuntimeException("初始化 impersonator OkHttp 客户端异常", e);
        }
    }

    @Bean
    @Qualifier("safariImpersonatorOkHttpClient")
    public OkHttpClient safariImpersonatorOkHttpClient() {
        try {
            // Safari 指纹用于 Sentinel
            ImpersonatorApi api = ImpersonatorFactory.macSafari();
            OkHttpClient baseClient = OkHttpClientFactory.create(api).newHttpClient();

            return baseClient.newBuilder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .build();
        } catch (Exception e) {
            throw new RuntimeException("初始化 Safari impersonator OkHttp 客户端异常", e);
        }
    }

    @Bean
    @Primary
    @Qualifier("defaultOkHttpClient")
    public OkHttpClient defaultOkHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    @Bean
    @Qualifier("tls12OkHttpClient")
    public OkHttpClient tls12OkHttpClient() {
        ConnectionSpec tls12Only = new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                .tlsVersions(TlsVersion.TLS_1_2)
                .build();

        return new OkHttpClient.Builder()
                .connectionSpecs(List.of(tls12Only, ConnectionSpec.CLEARTEXT))
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
    }
}
