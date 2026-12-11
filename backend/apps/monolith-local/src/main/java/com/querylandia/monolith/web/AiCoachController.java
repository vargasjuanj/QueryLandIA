package com.querylandia.monolith.web;

import com.querylandia.coach.application.usecase.AskAiCoachUseCase;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
public class AiCoachController {

    private final AskAiCoachUseCase askAiCoachUseCase;

    public AiCoachController(AskAiCoachUseCase askAiCoachUseCase) {
        this.askAiCoachUseCase = askAiCoachUseCase;
    }

    @PostMapping("/coach")
    public AiCoachResponseDto coach(@Valid @RequestBody AiCoachRequest request) {
        return askAiCoachUseCase.ask(request);
    }
}
