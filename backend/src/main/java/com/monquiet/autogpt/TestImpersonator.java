package com.monquiet.autogpt;

import com.github.zhkl0228.impersonator.ImpersonatorApi;
import com.github.zhkl0228.impersonator.ImpersonatorFactory;
import okhttp3.OkHttpClient;
import okhttp3.OkHttpClientFactory;
import okhttp3.Request;
import okhttp3.Response;

public class TestImpersonator {
    public static void main(String[] args) {
        try {
            System.out.println("Starting Impersonator Test...");
            
            ImpersonatorApi api = ImpersonatorFactory.macChrome();
            OkHttpClient client = OkHttpClientFactory.create(api).newHttpClient();
            
            Request request = new Request.Builder()
                    .url("https://apimail.qinggu1314.dpdns.org")
                    .get()
                    .build();
                    
            try (Response response = client.newCall(request).execute()) {
                System.out.println("Response Code: " + response.code());
                if (response.body() != null) {
                    System.out.println(response.body().string().substring(0, 50));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
