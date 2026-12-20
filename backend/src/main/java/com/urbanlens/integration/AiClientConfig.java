package com.urbanlens.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.lang.NonNull;
import org.springframework.web.client.RestClient;

@Configuration
public class AiClientConfig {
    @Bean
    RestClient aiClient(RestClient.Builder builder,
            @Value("${urbanlens.integration.ai-base-url}") @NonNull String url) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(2_000);
        requestFactory.setReadTimeout(5_000);
        return builder.baseUrl(url).requestFactory(requestFactory).build();
    }
}
