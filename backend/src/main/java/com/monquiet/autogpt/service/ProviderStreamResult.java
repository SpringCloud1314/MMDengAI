package com.monquiet.autogpt.service;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import okhttp3.Response;

import java.io.IOException;
import java.io.InputStream;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProviderStreamResult implements AutoCloseable {
    private int statusCode;
    private String contentType;
    private InputStream bodyStream;
    private String rawBody;
    private String providerModel;
    private Response response;

    public boolean isSuccess() {
        return statusCode >= 200 && statusCode < 300;
    }

    @Override
    public void close() throws IOException {
        if (response != null) {
            response.close();
            return;
        }
        if (bodyStream != null) {
            bodyStream.close();
        }
    }
}
