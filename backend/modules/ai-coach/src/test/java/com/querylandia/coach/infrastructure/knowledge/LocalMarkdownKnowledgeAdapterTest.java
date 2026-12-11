package com.querylandia.coach.infrastructure.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.coach.domain.model.KnowledgeRule;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocalMarkdownKnowledgeAdapterTest {

    private final LocalMarkdownKnowledgeAdapter adapter = new LocalMarkdownKnowledgeAdapter();

    @Test
    void loadsAllEightUseTheIndexLukePostgresRules() {
        List<KnowledgeRule> all = adapter.findAll();
        assertThat(all).hasSize(8);
        assertThat(all.stream().map(KnowledgeRule::ruleId))
                .containsExactly("PG-R01", "PG-R02", "PG-R03", "PG-R04", "PG-R05", "PG-R06", "PG-R07", "PG-R08");
        assertThat(all).allSatisfy(rule -> {
            assertThat(rule.title()).isNotBlank();
            assertThat(rule.content()).contains(rule.ruleId());
        });
    }

    @Test
    void findByIdsFiltersMatchedRulesAndFallsBackWhenEmpty() {
        List<KnowledgeRule> subset = adapter.findByIds(List.of("PG-R01", "PG-R04"));
        assertThat(subset).hasSize(2);
        assertThat(subset.stream().map(KnowledgeRule::ruleId)).containsExactly("PG-R01", "PG-R04");

        List<KnowledgeRule> emptyMatch = adapter.findByIds(List.of("UNKNOWN-RULE"));
        assertThat(emptyMatch).hasSize(8);
    }
}
