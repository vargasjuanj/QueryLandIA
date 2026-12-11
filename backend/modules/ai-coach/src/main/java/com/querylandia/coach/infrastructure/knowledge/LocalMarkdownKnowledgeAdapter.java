package com.querylandia.coach.infrastructure.knowledge;

import com.querylandia.coach.application.port.out.TuningKnowledgePort;
import com.querylandia.coach.domain.model.KnowledgeRule;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Loads curated PostgreSQL B-Tree indexing Markdown rules (PG-R01..PG-R08) from classpath resources.
 */
public class LocalMarkdownKnowledgeAdapter implements TuningKnowledgePort {

    private static final Pattern RULE_FILE_PATTERN = Pattern.compile("(PG-R\\d{2})");
    private final Map<String, KnowledgeRule> rulesById;

    public LocalMarkdownKnowledgeAdapter() {
        this.rulesById = loadFromClasspath();
    }

    @Override
    public List<KnowledgeRule> findAll() {
        return List.copyOf(rulesById.values());
    }

    @Override
    public List<KnowledgeRule> findByIds(Collection<String> ruleIds) {
        if (ruleIds == null || ruleIds.isEmpty()) {
            return findAll();
        }
        List<KnowledgeRule> matched = new ArrayList<>();
        for (String id : ruleIds) {
            if (id == null) {
                continue;
            }
            KnowledgeRule rule = rulesById.get(id.trim().toUpperCase(java.util.Locale.ROOT));
            if (rule != null) {
                matched.add(rule);
            }
        }
        return matched.isEmpty() ? findAll() : List.copyOf(matched);
    }

    private static Map<String, KnowledgeRule> loadFromClasspath() {
        Map<String, KnowledgeRule> loaded = new LinkedHashMap<>();
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("classpath*:knowledge/postgres/PG-R*.md");
            java.util.Arrays.sort(resources, java.util.Comparator.comparing(r -> String.valueOf(r.getFilename())));
            for (Resource res : resources) {
                String filename = res.getFilename();
                if (filename == null) {
                    continue;
                }
                Matcher m = RULE_FILE_PATTERN.matcher(filename);
                if (!m.find()) {
                    continue;
                }
                String ruleId = m.group(1);
                String content = new String(res.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                String title = extractTitle(content, ruleId);
                String summary = extractSummary(content);
                loaded.put(ruleId, new KnowledgeRule(ruleId, title, summary, content));
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Error cargando base de conocimiento Postgres PG-Rxx", ex);
        }
        return java.util.Collections.unmodifiableMap(loaded);
    }

    private static String extractTitle(String content, String fallback) {
        for (String line : content.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("#")) {
                return trimmed.replaceFirst("^#+\\s*", "").trim();
            }
        }
        return fallback;
    }

    private static String extractSummary(String content) {
        for (String line : content.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("* **Regla")) {
                return trimmed.replaceFirst("^[*\\-]+\\s*", "").trim();
            }
        }
        return content;
    }
}
