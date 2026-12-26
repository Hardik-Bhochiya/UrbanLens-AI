package com.urbanlens.location.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(LocationProperties.class)
public class LocationConfig {
    @Bean
    RestClient googleMapsRestClient(RestClient.Builder builder, LocationProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Math.min(properties.connectTimeout().toMillis(), Integer.MAX_VALUE));
        factory.setReadTimeout((int) Math.min(properties.readTimeout().toMillis(), Integer.MAX_VALUE));
        return builder.baseUrl(properties.googleMapsBaseUrl()).requestFactory(factory).build();
    }
}
