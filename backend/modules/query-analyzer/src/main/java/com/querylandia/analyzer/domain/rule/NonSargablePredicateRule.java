package com.querylandia.analyzer.domain.rule;

import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PG-R01: Detects non-SARGable expressions, arithmetic column transforms, and leading wildcards in WHERE.
 */
public class NonSargablePredicateRule implements DiagnosticRuleStrategy {

    private static final Pattern WHERE_START = Pattern.compile("\\bWHERE\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHERE_END = Pattern.compile(
            "\\)|;|\\b(?:GROUP\\s+BY|HAVING|ORDER\\s+BY|LIMIT|OFFSET|FETCH|UNION|INTERSECT|EXCEPT)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ARITHMETIC_COLUMN_IN_WHERE =
            Pattern.compile("([a-z_][a-z0-9_.]*)\\s*([/*+-])\\s*(\\d+)\\s*=\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern GENERIC_FN_IN_WHERE =
            Pattern.compile("\\b(EXTRACT|DATE_TRUNC|LOWER|UPPER|TRIM|COALESCE)\\s*\\(", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_WILDCARD = Pattern.compile("LIKE\\s+'%[^']*'", Pattern.CASE_INSENSITIVE);

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        String sql = context.sql();
        if (sql == null || sql.isBlank()) {
            return List.of();
        }
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        String upper = sql.toUpperCase(Locale.ROOT);
        long blocks = context.analysis().summary().totalSharedBlocks();
        String wherePredicates = extractScopedWherePredicates(sql);

        Matcher arithMatcher = ARITHMETIC_COLUMN_IN_WHERE.matcher(wherePredicates);
        if (arithMatcher.find()) {
            String colExpr = arithMatcher.group(1);
            String op = arithMatcher.group(2);
            String rhsNum = arithMatcher.group(3);
            String eqTarget = arithMatcher.group(4);
            boolean integerYearSplit = "/".equals(op) && "10000".equals(rhsNum) && eqTarget.matches("^\\d{4}$");
            String guidance = integerYearSplit
                    ? "Reescribí como rango SARGable sobre entero AAAAMMDD: "
                            + colExpr
                            + " >= "
                            + eqTarget
                            + "0101 AND "
                            + colExpr
                            + " <= "
                            + eqTarget
                            + "1231."
                    : "Mové la aritmética fuera de " + colExpr + " usando límites explícitos de rango (>= AND <=).";

            findings.add(new DiagnosticFindingDto(
                    "PG-R01",
                    "HIGH",
                    "Operación aritmética sobre columna '" + colExpr + "' rompe el B-Tree",
                    "Se detectó '" + colExpr + " " + op + " " + rhsNum + " = " + eqTarget + "' en WHERE (" + blocks
                            + " bloques).",
                    "Al calcular sobre una columna dentro del WHERE, el optimizador no puede acotar límites en las hojas del B-Tree.",
                    guidance,
                    null,
                    null));
        }

        if (GENERIC_FN_IN_WHERE.matcher(wherePredicates).find()
                && context.analysis().summary().hasSeqScan()) {
            findings.add(new DiagnosticFindingDto(
                    "PG-R01",
                    "HIGH",
                    "Predicado no-SARGable en cláusula WHERE",
                    "Uso de función sobre columna en WHERE provocando Seq Scan (" + blocks + " bloques).",
                    "Aplicar funciones sobre columnas impide navegar índices B-Tree estándar por orden; requiere reescribir el filtro como rango semiabierto (>= inicio AND < fin) o usar un índice por expresión.",
                    "Reescribí el predicado aplicando límites directos sobre la columna sin envolverla en funciones.",
                    null,
                    null));
        }

        if (LEADING_WILDCARD.matcher(upper).find()) {
            findings.add(new DiagnosticFindingDto(
                    "PG-R01",
                    "MEDIUM",
                    "Comodín inicial en LIKE ('%...') rompe prefijo B-Tree",
                    "Se detectó patrón LIKE con '%' al inicio.",
                    "Un B-Tree estándar ordena de izquierda a derecha y no puede acotar rangos cuando falta el prefijo.",
                    "Evitá '%' inicial o evaluá índice GIN con pg_trgm si las búsquedas por subcadena son frecuentes.",
                    null,
                    null));
        }

        return findings;
    }

    /**
     * Collects only the active WHERE conditions without crossing CTE or subquery closing boundaries into outer SELECT projections.
     */
    private static String extractScopedWherePredicates(String sql) {
        StringBuilder sb = new StringBuilder();
        Matcher startMatcher = WHERE_START.matcher(sql);
        while (startMatcher.find()) {
            int from = startMatcher.end();
            String tail = sql.substring(from);
            Matcher endMatcher = WHERE_END.matcher(tail);
            int depth = 0;
            int endOffset = tail.length();
            for (int i = 0; i < tail.length(); i++) {
                char c = tail.charAt(i);
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    if (depth == 0) {
                        endOffset = i;
                        break;
                    }
                    depth--;
                }
            }
            String bounded = tail.substring(0, endOffset);
            if (endMatcher.find() && endMatcher.start() < endOffset) {
                endOffset = endMatcher.start();
                bounded = tail.substring(0, endOffset);
            }
            sb.append(bounded).append(' ');
        }
        return sb.toString();
    }
}
