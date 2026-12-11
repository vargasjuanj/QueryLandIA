package com.querylandia.analyzer.application.port.out;

import com.querylandia.analyzer.domain.model.ExplainAnalysis;

public interface DatabaseExplainPort {

    ExplainAnalysis executeExplainAndSample(String validatedSql);
}
