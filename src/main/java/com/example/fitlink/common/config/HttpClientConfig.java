package com.example.fitlink.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * The outbound HTTP client for third-party APIs (Strava, Fitbit,
 * Garmin). RestClient ships with spring-web, so no new dependency.
 *
 * THE TIMEOUTS ARE THE POINT. RestClient's default factory has none, so
 * a provider that accepts a connection and then stops responding holds
 * a request thread indefinitely. A handful of those during an outage
 * exhausts Tomcat's pool and takes down endpoints that have nothing to
 * do with fitness providers — the classic way one flaky dependency
 * becomes a full outage.
 */
@Configuration
public class HttpClientConfig {

    @Bean
    public RestClient fitnessProviderRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        // Generous enough for a slow provider, short enough that a hung
        // one fails fast rather than pinning a thread.
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory).build();
    }
}
