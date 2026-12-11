package com.querylandia.coach.application.port.out;

import com.querylandia.coach.domain.model.KnowledgeRule;
import java.util.Collection;
import java.util.List;

public interface TuningKnowledgePort {

    List<KnowledgeRule> findAll();

    List<KnowledgeRule> findByIds(Collection<String> ruleIds);
}
