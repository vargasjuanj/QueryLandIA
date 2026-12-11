# Ejemplo Strategy — `DiagnosticRuleStrategy`

Las reglas de diagnóstico implementan la interfaz `DiagnosticRuleStrategy` dentro de `domain/rule/` sin conocer tablas fijas ni infraestructura JDBC/Spring:

```java
public interface DiagnosticRuleStrategy {
    List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context);
}
```

Cada estrategia recibe `RuleEvaluationContext` (SQL analizado, árbol `ExplainAnalysis` y lista real de `TableSchemaDto` del esquema conectado):

```java
public class HighSortCostRule implements DiagnosticRuleStrategy {
    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        for (ExplainNode node : context.allNodes()) {
            if ("Sort".equals(node.nodeType())) {
                // Analiza sortKey, Disk Spill y filas reales de cualquier tabla
            }
        }
        return findings;
    }
}
```

Y `DiagnosticRuleEngine.defaultEngine()` compone la lista ordenada de estrategias, deduplica por `(ruleCode, title)`, ordena por severidad y limita a 6 hallazgos claros.
