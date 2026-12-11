package com.querylandia.coach.infrastructure.config;

import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.coach.application.port.out.TuningKnowledgePort;
import com.querylandia.coach.application.usecase.AskAiCoachUseCase;
import com.querylandia.coach.domain.service.AiCoachPromptBuilder;
import com.querylandia.coach.domain.service.AiSuggestionValidator;
import com.querylandia.coach.infrastructure.knowledge.LocalMarkdownKnowledgeAdapter;
import com.querylandia.coach.infrastructure.ollama.OllamaLocalAiAdapter;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableConfigurationProperties(OllamaProperties.class)
public class AiCoachBeanConfig {

    @Bean
    public TuningKnowledgePort tuningKnowledgePort() {
        return new LocalMarkdownKnowledgeAdapter();
    }

    @Bean
    public AiCoachPromptBuilder aiCoachPromptBuilder() {
        return new AiCoachPromptBuilder();
    }

    @Bean
    public AiSuggestionValidator aiSuggestionValidator() {
        return new AiSuggestionValidator();
    }

    @Bean
    public LlmClientPort llmClientPort(OllamaProperties properties, ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory inferenceFactory = new SimpleClientHttpRequestFactory();
        inferenceFactory.setConnectTimeout(Duration.ofSeconds(5));
        inferenceFactory.setReadTimeout(Duration.ofSeconds(Math.max(60, properties.timeoutSeconds())));

        RestClient inferenceClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(inferenceFactory)
                .build();

        SimpleClientHttpRequestFactory healthFactory = new SimpleClientHttpRequestFactory();
        healthFactory.setConnectTimeout(Duration.ofSeconds(2));
        healthFactory.setReadTimeout(Duration.ofSeconds(2));

        RestClient healthClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(healthFactory)
                .build();

        return new OllamaLocalAiAdapter(inferenceClient, healthClient, properties, objectMapper);
    }

    @Bean
    public AskAiCoachUseCase askAiCoachUseCase(
            TuningKnowledgePort tuningKnowledgePort,
            LlmClientPort llmClientPort,
            AiCoachPromptBuilder aiCoachPromptBuilder,
            AiSuggestionValidator aiSuggestionValidator) {
        return new AskAiCoachUseCase(tuningKnowledgePort, llmClientPort, aiCoachPromptBuilder, aiSuggestionValidator);
    }
}
