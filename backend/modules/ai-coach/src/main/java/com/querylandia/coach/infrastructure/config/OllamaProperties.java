package com.querylandia.coach.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "querylandia.ai.ollama")
public record OllamaProperties(String baseUrl, String model, int timeoutSeconds) {

    public OllamaProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://localhost:11434";
        }
        if (model == null || model.isBlank()) {
            model = "qwen2.5-coder:3b";
        }
        if (timeoutSeconds <= 0) {
            timeoutSeconds = 90;
        }
    }
}
