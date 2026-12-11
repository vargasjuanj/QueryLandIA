package com.querylandia.coachservice.web;

import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.coach.application.usecase.AskAiCoachUseCase;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/ai")
public class InternalAiCoachController {

    private final AskAiCoachUseCase askAiCoachUseCase;
    private final LlmClientPort llmClientPort;

    public InternalAiCoachController(AskAiCoachUseCase askAiCoachUseCase, LlmClientPort llmClientPort) {
        this.askAiCoachUseCase = askAiCoachUseCase;
        this.llmClientPort = llmClientPort;
    }

    @PostMapping("/coach")
    public AiCoachResponseDto coach(@Valid @RequestBody AiCoachRequest request) {
        return askAiCoachUseCase.ask(request);
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "service", "ai-coach-service",
                "ollamaAvailable", llmClientPort.isAvailable(),
                "model", llmClientPort.configuredModel());
    }
}
