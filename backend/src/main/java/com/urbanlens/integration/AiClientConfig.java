package com.urbanlens.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class AiClientConfig {
    @Bean
    RestClient aiClient(RestClient.Builder builder, @Value("${AI_SERVICE_URL}") String url) {
        return builder.baseUrl(url).build();
    }
}
