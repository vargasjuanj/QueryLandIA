import { ExplainSummaryDto, PlanComparisonDto } from '../../models/querylandia.models';

export function comparePlans(baseline: ExplainSummaryDto, candidate: ExplainSummaryDto): PlanComparisonDto {
  const blocksDelta = candidate.totalSharedBlocks - baseline.totalSharedBlocks;
  const reductionPct =
    baseline.totalSharedBlocks > 0
      ? round1(((baseline.totalSharedBlocks - candidate.totalSharedBlocks) * 100) / baseline.totalSharedBlocks)
      : 0;
  const rowsRemovedDelta = candidate.totalRowsRemovedByFilter - baseline.totalRowsRemovedByFilter;
  const execTimeDelta = round2(candidate.executionTimeMs - baseline.executionTimeMs);
  const heapFetchesDelta = candidate.totalHeapFetches - baseline.totalHeapFetches;
  const operatorTransition = `${baseline.rootNodeType} -> ${candidate.rootNodeType}`;

  let verdict: string;
  let explanation: string;
  if (blocksDelta < 0 || (blocksDelta === 0 && rowsRemovedDelta < 0)) {
    verdict = 'IMPROVED';
    explanation = `Reducción empírica de I/O: ${baseline.totalSharedBlocks} -> ${candidate.totalSharedBlocks} bloques (${reductionPct.toFixed(1)}% menos lecturas).`;
  } else if (blocksDelta > 0) {
    verdict = 'REGRESSION';
    explanation = `Regresión detectada: el nuevo plan leyó ${blocksDelta} bloques adicionales respecto al baseline.`;
  } else {
    verdict = 'NEUTRAL';
    explanation = `Sin cambios significativos en bloques leídos (${candidate.totalSharedBlocks} bloques).`;
  }

  return {
    sharedBlocksDelta: blocksDelta,
    sharedBlocksReductionPct: reductionPct,
    rowsRemovedDelta,
    executionTimeDeltaMs: execTimeDelta,
    heapFetchesDelta,
    operatorTransition,
    verdict,
    explanation,
  };
}

function round1(n: number): number {
  return Math.round(n * 10) / 10;
}

function round2(n: number): number {
  return Math.round(n * 100) / 100;
}
