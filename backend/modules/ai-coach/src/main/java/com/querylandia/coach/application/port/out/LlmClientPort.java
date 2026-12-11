package com.querylandia.coach.application.port.out;

import com.querylandia.contracts.AiCoachResponseDto;
import java.util.Optional;

public interface LlmClientPort {

    Optional<AiCoachResponseDto> generateCoaching(String systemPrompt, String userPrompt, String model);

    boolean isAvailable();

    String configuredModel();
}
