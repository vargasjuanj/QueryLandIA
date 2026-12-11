package com.querylandia.coach.application.usecase;

import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.coach.application.port.out.TuningKnowledgePort;
import com.querylandia.coach.domain.model.CoachPromptPair;
import com.querylandia.coach.domain.model.KnowledgeRule;
import com.querylandia.coach.domain.service.AiCoachPromptBuilder;
import com.querylandia.coach.domain.service.AiSuggestionValidator;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class AskAiCoachUseCase {

    private final TuningKnowledgePort knowledgePort;
    private final LlmClientPort llmClientPort;
    private final AiCoachPromptBuilder promptBuilder;
    private final AiSuggestionValidator suggestionValidator;

    public AskAiCoachUseCase(
            TuningKnowledgePort knowledgePort,
            LlmClientPort llmClientPort,
            AiCoachPromptBuilder promptBuilder,
            AiSuggestionValidator suggestionValidator) {
        this.knowledgePort = knowledgePort;
        this.llmClientPort = llmClientPort;
        this.promptBuilder = promptBuilder;
        this.suggestionValidator = suggestionValidator;
    }

    public AiCoachResponseDto ask(AiCoachRequest request) {
        Set<String> targetRuleIds = new LinkedHashSet<>();
        for (DiagnosticFindingDto finding : request.diagnostics()) {
            if (finding.ruleCode() != null && !finding.ruleCode().isBlank()) {
                targetRuleIds.add(finding.ruleCode());
            }
        }
        if (targetRuleIds.isEmpty()) {
            targetRuleIds.add("PG-R02");
            targetRuleIds.add("PG-R04");
        }

        List<KnowledgeRule> relevantRules = knowledgePort.findByIds(targetRuleIds);
        CoachPromptPair promptPair = promptBuilder.build(request, relevantRules);

        try {
            Optional<AiCoachResponseDto> llmResponse = llmClientPort.generateCoaching(
                    promptPair.systemPrompt(), promptPair.userPrompt(), llmClientPort.configuredModel());
            if (llmResponse.isPresent()) {
                return suggestionValidator.validateAndSanitize(request, llmResponse.get());
            }
        } catch (Exception ignored) {
            // Fall through deterministically so the UX never breaks if Ollama is offline or errors out
        }

        return suggestionValidator.buildFallbackResponse(
                request, relevantRules, "deterministic-fallback (" + llmClientPort.configuredModel() + ")");
    }
}
