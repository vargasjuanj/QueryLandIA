import { AiCoachRequest, AiCoachResponseDto } from '../../models/querylandia.models';

export function buildDeterministicAiAdvice(request: AiCoachRequest): AiCoachResponseDto {
  const findings = request.diagnostics;
  const citedRules = Array.from(new Set(findings.map((f) => f.ruleCode)));

  const qNote = formatQuestionNote(request);

  if (findings.length === 0) {
    const diagnosis = request.summary.hasIndexOnlyScan
      ? 'Plan óptimo con Index Only Scan (0 saltos al Heap)'
      : `Plan saludable (${request.summary.rootNodeType})`;
    return {
      degradedMode: true,
      model: 'pg-rules-wasm',
      diagnosis,
      whyItHappened: `PostgreSQL leyó ${request.summary.totalSharedBlocks} bloques en ${request.summary.executionTimeMs} ms usando ${request.summary.rootNodeType}.${qNote}`,
      recommendation:
        'El plan ya aprovecha el B-Tree eficientemente. Podés probar otra consulta o quitar índices experimentales.',
      suggestedIndex: null,
      suggestedSql: null,
      citedRules: citedRules.length > 0 ? citedRules : ['PG-R02', 'PG-R04'],
    };
  }

  const primary = findings[0];
  const withIndex = findings.find((f) => f.suggestedIndex != null)?.suggestedIndex ?? null;
  const withSql = findings.find((f) => f.suggestedSql != null)?.suggestedSql ?? null;

  return {
    degradedMode: true,
    model: 'pg-rules-wasm',
    diagnosis: `${primary.title} [${primary.ruleCode}]`,
    whyItHappened: `${primary.evidence} ${primary.explanation}${qNote}`,
    recommendation: primary.suggestedAction,
    suggestedIndex: withIndex,
    suggestedSql: withSql,
    citedRules,
  };
}

function formatQuestionNote(request: AiCoachRequest): string {
  const q = request.userQuestion?.trim();
  if (!q) return '';
  const s = request.summary;
  const flags = [
    s.hasSort ? 'incluye Sort' : '',
    s.hasSeqScan ? 'realiza Seq Scan sobre el Heap' : '',
    s.hasIndexOnlyScan ? 'opera con Index Only Scan' : '',
  ]
    .filter(Boolean)
    .join(', ');
  return ` Respecto a tu consulta ("${q}"): el plan actual usa ${s.rootNodeType} con ${s.totalSharedBlocks} bloques en ${s.executionTimeMs} ms${flags ? ` (${flags})` : ''}.`;
}
