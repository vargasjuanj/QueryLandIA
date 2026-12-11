package com.querylandia.analyzerservice.events;

import com.querylandia.contracts.ExplainResponseDto;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "querylandia.aws.sqs", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpAnalysisEventPublisher implements AnalysisEventPublisher {

    @Override
    public void publishExplainCompleted(ExplainResponseDto response) {
        // Local-first mode: no cloud event emission required
    }
}
