package com.querylandia.analyzerservice.events;

import com.querylandia.contracts.ExplainResponseDto;

public interface AnalysisEventPublisher {

    void publishExplainCompleted(ExplainResponseDto response);
}
