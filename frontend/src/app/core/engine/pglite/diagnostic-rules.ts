import {
  CreateIndexRequest,
  DiagnosticFindingDto,
  ExplainPlanNodeDto,
  ExplainSummaryDto,
  TableSchemaDto,
} from '../../models/querylandia.models';
import { flattenPlanNodes } from './explain-parser';

const SQL_KEYWORDS = new Set([
  'select',
  'from',
  'where',
  'and',
  'or',
  'not',
  'null',
  'true',
  'false',
  'is',
  'in',
  'like',
  'between',
  'case',
  'when',
  'then',
  'else',
  'end',
  'as',
  'asc',
  'desc',
  'limit',
  'offset',
  'fetch',
  'order',
  'group',
  'having',
  'join',
  'on',
  'inner',
  'left',
  'right',
  'extract',
  'year',
  'month',
  'day',
  'date_trunc',
]);

export function evaluateDiagnostics(
  sql: string,
  planTree: ExplainPlanNodeDto,
  summary: ExplainSummaryDto,
  schema: TableSchemaDto[]
): DiagnosticFindingDto[] {
  const findings: DiagnosticFindingDto[] = [];
  const allNodes = flattenPlanNodes(planTree);
  const lowerSql = sql.toLowerCase();

  // PG-R01 Non-SARGable (generic arithmetic / date / string functions / leading wildcard inside scoped WHERE clauses)
  const wherePredicates = extractAllScopedWhereClauses(sql);
  const arith = wherePredicates.match(/([a-z_][a-z0-9_.]*)\s*([/*+-])\s*(\d+)\s*=\s*(\d+)/i);
  if (arith) {
    const [, colExpr, op, rhsNum, eqTarget] = arith;
    const isYearIntSplit = op === '/' && rhsNum === '10000' && /^\d{4}$/.test(eqTarget);
    findings.push({
      ruleCode: 'PG-R01',
      severity: 'HIGH',
      title: `Operación aritmética sobre columna '${colExpr}' rompe el B-Tree`,
      evidence: `Se detectó '${colExpr} ${op} ${rhsNum} = ${eqTarget}' en WHERE (${summary.totalSharedBlocks} bloques).`,
      explanation: `Al calcular sobre ${colExpr}, el optimizador no puede acotar límites START/STOP en las hojas del B-Tree.`,
      suggestedAction: isYearIntSplit
        ? `Reescribí como rango SARGable sobre entero AAAAMMDD: ${colExpr} >= ${eqTarget}0101 AND ${colExpr} <= ${eqTarget}1231.`
        : `Mové la aritmética fuera de ${colExpr} usando límites explícitos de rango (>= AND <=).`,
      suggestedIndex: null,
      suggestedSql: null,
    });
  }

  if (/\b(EXTRACT|DATE_TRUNC|LOWER|UPPER|TRIM|COALESCE)\s*\(/i.test(wherePredicates) && summary.hasSeqScan) {
    findings.push({
      ruleCode: 'PG-R01',
      severity: 'HIGH',
      title: 'Predicado no-SARGable en cláusula WHERE',
      evidence: `Uso de función sobre columna en WHERE provocando Seq Scan (${summary.totalSharedBlocks} bloques).`,
      explanation:
        'Aplicar funciones sobre columnas impide navegar índices B-Tree estándar; conviene reescribir como rango semiabierto (>= inicio AND < fin).',
      suggestedAction: 'Reescribí el filtro comparando directamente la columna sin envolverla en funciones.',
      suggestedIndex: null,
      suggestedSql: null,
    });
  }

  if (/LIKE\s+'%[^']*'/i.test(sql)) {
    findings.push({
      ruleCode: 'PG-R01',
      severity: 'MEDIUM',
      title: "Comodín inicial en LIKE ('%...') rompe prefijo B-Tree",
      evidence: "Se detectó patrón LIKE con '%' al inicio.",
      explanation: 'Un B-Tree estándar ordena de izquierda a derecha y no acota rangos cuando falta el prefijo.',
      suggestedAction: "Evitá '%' inicial o evaluá un índice GIN con pg_trgm.",
      suggestedIndex: null,
      suggestedSql: null,
    });
  }

  // PG-R02 Seq Scan Large Table
  if (!/WHERE[\s\S]*\b(EXTRACT|DATE_TRUNC)\s*\(/i.test(sql)) {
    for (const node of allNodes) {
      if (
        node.nodeType === 'Seq Scan' &&
        node.relationName &&
        (node.sharedHitBlocks + node.sharedReadBlocks >= 40 || node.rowsRemovedByFilter >= 500)
      ) {
        findings.push({
          ruleCode: 'PG-R02',
          severity: 'HIGH',
          title: `Full Seq Scan en tabla '${node.relationName}'`,
          evidence: `Seq Scan leyó ${node.sharedHitBlocks + node.sharedReadBlocks} bloques y descartó ${node.rowsRemovedByFilter} filas en Filter.`,
          explanation:
            'PostgreSQL recorrió todas las páginas del Heap porque ningún índice utilizable cubrió los predicados líderes del WHERE.',
          suggestedAction:
            'Crear un índice B-Tree alineado con columnas de igualdad primero y rango / ORDER BY después.',
          suggestedIndex: inferGenericIndex(sql, node, schema),
          suggestedSql: null,
        });
      }
    }
  }

  // PG-R03 Filter / Bitmap Skip Scan after suboptimal index
  for (const node of allNodes) {
    const isIdx =
      node.nodeType === 'Index Scan' ||
      node.nodeType === 'Index Only Scan' ||
      node.nodeType === 'Bitmap Heap Scan';
    if (!isIdx) continue;

    const evaluated = node.actualRows + node.rowsRemovedByFilter;
    const ratio = evaluated > 0 ? (node.rowsRemovedByFilter * 100) / evaluated : 0;
    const childIdxName = node.children.find((c) => c.indexName)?.indexName ?? node.indexName ?? '';
    const leadingCol = extractLeadingIndexColumn(node.relationName, childIdxName, schema);
    const missingLeadingPrefix =
      node.nodeType === 'Bitmap Heap Scan' &&
      leadingCol !== null &&
      !new RegExp(`\\b${escapeRegex(leadingCol)}\\b`, 'i').test(lowerSql);

    if ((node.rowsRemovedByFilter > 0 && ratio >= 50) || missingLeadingPrefix) {
      findings.push({
        ruleCode: 'PG-R03',
        severity: missingLeadingPrefix ? 'HIGH' : 'MEDIUM',
        title: missingLeadingPrefix
          ? `Prefijo izquierdo perdido en índice '${childIdxName}'`
          : `Descarte alto tras índice en ${node.nodeType}`,
        evidence: `El nodo descartó ${node.rowsRemovedByFilter} filas (${ratio.toFixed(1)}%) con Filter: ${node.filter ?? ''}.`,
        explanation: missingLeadingPrefix
          ? `El índice comienza por '${leadingCol}', pero la consulta no filtra por esa columna líder y obliga a recorrer Bitmap Index + Heap.`
          : 'El índice acotó parte de la búsqueda, pero faltó al menos una columna selectiva dentro de la clave compuesta del índice.',
        suggestedAction:
          'Alinear un índice compuesto poniendo igualdades líderes primero y rango/ORDER BY después.',
        suggestedIndex: inferGenericIndex(sql, node, schema),
        suggestedSql: null,
      });
    }
  }

  // PG-R04 Covering Index & Heap Fetches
  for (const node of allNodes) {
    const isHeapJumpingScan = node.nodeType === 'Index Scan' || node.nodeType === 'Bitmap Heap Scan';
    if (
      isHeapJumpingScan &&
      node.relationName &&
      node.sharedHitBlocks + node.sharedReadBlocks >= 5 &&
      !lowerSql.includes('select *')
    ) {
      const tableCols = columnsForTable(node.relationName, schema);
      const keyCols = extractIndexCondColumns(node, tableCols);
      const includes = extractProjectedColumns(sql, tableCols, keyCols);
      if (keyCols.length > 0 && includes.length > 0) {
        findings.push({
          ruleCode: 'PG-R04',
          severity: 'HIGH',
          title: `${node.nodeType} en '${node.relationName}' salta al Heap (candidato a Index Only Scan)`,
          evidence: `Consumió ${node.sharedHitBlocks + node.sharedReadBlocks} bloques accediendo al Heap para proyectar ${includes.join(', ')}.`,
          explanation:
            'Las columnas que pide el SELECT fuera de la clave obligan a PostgreSQL a ir de las hojas a la tabla (Heap) por cada fila.',
          suggestedAction: `Evaluar un Covering Index con INCLUDE (${includes.join(', ')}) para lograr Index Only Scan.`,
          suggestedIndex: {
            table: node.relationName,
            keyColumns: keyCols,
            includeColumns: includes,
            partialColumn: null,
            partialValue: null,
            method: 'BTREE',
          },
          suggestedSql: null,
        });
      } else if (node.sharedHitBlocks + node.sharedReadBlocks >= 20) {
        findings.push({
          ruleCode: 'PG-R04',
          severity: 'MEDIUM',
          title: `${node.nodeType} en '${node.relationName}' salta al Heap`,
          evidence: `Leyó ${node.sharedHitBlocks + node.sharedReadBlocks} bloques para recuperar columnas fuera del índice.`,
          explanation:
            'Cuando el índice no incluye las columnas del SELECT, el motor debe visitar la tabla (Heap) por cada fila.',
          suggestedAction: 'Si la consulta es frecuente, evaluá agregar INCLUDE (...) con las columnas del SELECT.',
          suggestedIndex: null,
          suggestedSql: null,
        });
      }
    } else if (node.nodeType === 'Index Only Scan' && node.heapFetches > 0) {
      findings.push({
        ruleCode: 'PG-R04',
        severity: 'LOW',
        title: `Index Only Scan realizó ${node.heapFetches} Heap Fetches`,
        evidence: `Heap Fetches = ${node.heapFetches} (Visibility Map parcialmente sucio).`,
        explanation:
          'PostgreSQL consulta el Heap para verificar visibilidad MVCC en páginas modificadas recientemente.',
        suggestedAction: 'Ejecutar VACUUM ANALYZE para actualizar el Visibility Map.',
        suggestedIndex: null,
        suggestedSql: null,
      });
    }
  }

  // PG-R05 Deep OFFSET & COUNT(*)=0 Anti-Join (universal)
  const offsetMatch = sql.match(/\bOFFSET\s+(\d+)\b/i);
  if (offsetMatch) {
    const offset = Number(offsetMatch[1]);
    if (offset >= 100) {
      findings.push({
        ruleCode: 'PG-R05',
        severity: 'HIGH',
        title: `Paginación OFFSET profunda (${offset} filas descartadas)`,
        evidence: `El motor recorre y descarta ${offset} registros leyendo ${summary.totalSharedBlocks} bloques antes de entregar 1 página.`,
        explanation:
          'OFFSET escala linealmente según la profundidad de página. Keyset busca directo desde el último cursor visto.',
        suggestedAction:
          'Reemplazar OFFSET grande por filtro Keyset usando la última tupla ordenada (WHERE (col_orden, pk) < (último_valor, último_pk)) con un índice en ese orden.',
        suggestedIndex: null,
        suggestedSql: null,
      });
    }
  }

  if (/\(\s*SELECT\s+COUNT\s*\(\s*\*\s*\)\s+FROM\s+[\s\S]+?\)\s*=\s*0/i.test(sql)) {
    findings.push({
      ruleCode: 'PG-R05',
      severity: 'HIGH',
      title: 'Anti-Join con subconsulta COUNT(*)=0 evita cortocircuito',
      evidence:
        'COUNT(*) cuenta todas las coincidencias internas; NOT EXISTS se detiene en el primer registro y es inmune a la trampa NULL de NOT IN.',
      explanation:
        'Reemplazar subconsultas COUNT(*)=0 o NOT IN por NOT EXISTS corta el escaneo en la primera fila coincidente.',
      suggestedAction:
        'Reemplazar (SELECT COUNT(*) ...) = 0 por AND NOT EXISTS (SELECT 1 FROM ... WHERE ...) apoyado en un índice sobre la clave de unión.',
      suggestedIndex: null,
      suggestedSql: null,
    });
  }

  if (/\bROW_NUMBER\s*\(\s*\)\s*OVER\b/i.test(sql) && summary.hasSort) {
    findings.push({
      ruleCode: 'PG-R06',
      severity: 'MEDIUM',
      title: 'WindowAgg con Sort previo para ROW_NUMBER()',
      evidence: 'El motor ordena en memoria/disco antes de numerar cada partición de la ventana.',
      explanation:
        'Alinear un índice compuesto con (PARTITION BY ..., ORDER BY ...) permite alimentar WindowAgg en orden sin Sort pesado.',
      suggestedAction:
        'Evaluar un índice compuesto alineado con las columnas de PARTITION BY primero y ORDER BY después.',
      suggestedIndex: null,
      suggestedSql: null,
    });
  }

  // PG-R06 Explicit Sort
  for (const node of allNodes) {
    if (node.nodeType === 'Sort') {
      const diskSpill = node.sortSpaceType?.toLowerCase() === 'disk';
      if (diskSpill || node.actualRows >= 2 || node.exclusiveTimeMs >= 0.2) {
        findings.push({
          ruleCode: 'PG-R06',
          severity: diskSpill ? 'HIGH' : 'MEDIUM',
          title: diskSpill ? 'Ordenamiento desbordando a Disco (Disk Spill)' : 'Operador Sort explícito en plan',
          evidence: `Sort (${node.sortKey.join(', ')}) sobre ${node.actualRows} filas (${node.exclusiveTimeMs} ms).`,
          explanation: 'El orden de salida de ORDER BY no coincide con el recorrido físico del índice.',
          suggestedAction:
            'Alinear el índice compuesto poniendo las igualdades primero y las columnas de ORDER BY después (con misma dirección DESC/ASC).',
          suggestedIndex: null,
          suggestedSql: null,
        });
      }
    }
  }

  // PG-R07 Bad Row Estimate (only worst offender >= 10x)
  let worstNode: ExplainPlanNodeDto | null = null;
  let worstRatio = 0;
  for (const node of allNodes) {
    if (node.planRows > 0 && node.actualRows > 0 && Math.abs(node.actualRows - node.planRows) >= 50) {
      const ratio = Math.max(node.actualRows / node.planRows, node.planRows / node.actualRows);
      if (ratio >= 10 && ratio > worstRatio) {
        worstRatio = ratio;
        worstNode = node;
      }
    }
  }
  if (worstNode) {
    findings.push({
      ruleCode: 'PG-R07',
      severity: 'MEDIUM',
      title: `Estimación de filas desviada${worstNode.relationName ? ` en '${worstNode.relationName}'` : ''} (${Math.round(worstRatio)}x)`,
      evidence: `Plan estimó ${worstNode.planRows} filas vs. ${worstNode.actualRows} reales.`,
      explanation:
        'Diferencias altas entre filas estimadas y reales suelen indicar estadísticas desactualizadas o correlación entre columnas.',
      suggestedAction: 'Ejecutar ANALYZE para actualizar las estadísticas del optimizador.',
      suggestedIndex: null,
      suggestedSql: null,
    });
  }

  // PG-R08 Prefix redundancy + Over-indexing alert (scoped to queried tables)
  const scannedTables = new Set(allNodes.map((n) => n.relationName?.toLowerCase()).filter(Boolean));
  const scopedSchema = schema.filter(
    (t) =>
      lowerSql.trim() === '' ||
      scannedTables.has(t.tableName.toLowerCase()) ||
      new RegExp(`\\b${escapeRegex(t.tableName.toLowerCase())}\\b`).test(lowerSql)
  );
  const targetSchema = scopedSchema.length > 0 ? scopedSchema : schema;

  for (const t of targetSchema) {
    const parsed = t.indexes
      .map((idx) => {
        const m = idx.indexDefinition?.match(
          /USING\s+btree\s*\(([^)]+)\)(?:\s+INCLUDE\s*\([^)]+\))?(?:\s+WHERE\s+(.+))?$/i
        );
        if (!m) return null;
        const keys = m[1].split(',').map((s) => s.trim().toLowerCase().replace(/\s+/g, ' '));
        const whereClause = (m[2] ?? '').trim().toLowerCase();
        return { name: idx.indexName, keys, whereClause };
      })
      .filter((x): x is { name: string; keys: string[]; whereClause: string } => x !== null && x.keys.length > 0);

    let redundantPair = false;
    for (let i = 0; i < parsed.length && !redundantPair; i++) {
      for (let j = 0; j < parsed.length; j++) {
        if (i === j) continue;
        const a = parsed[i];
        const b = parsed[j];
        if (
          a.whereClause === b.whereClause &&
          a.keys.length <= b.keys.length &&
          a.keys.every((k, idx) => k === b.keys[idx])
        ) {
          redundantPair = true;
          findings.push({
            ruleCode: 'PG-R08',
            severity: 'MEDIUM',
            title: `Índice redundante por prefijo en '${t.tableName}'`,
            evidence: `${a.name} (${a.keys.join(', ')}) queda cubierto por ${b.name} (${b.keys.join(', ')}).`,
            explanation:
              'Un índice que es prefijo izquierdo exacto de otro B-Tree duplica costo DML y espacio sin aportar nueva selectividad.',
            suggestedAction: `Considerar eliminar ${a.name} si es experimental o consolidar con INCLUDE.`,
            suggestedIndex: null,
            suggestedSql: null,
          });
          break;
        }
      }
    }

    if (t.indexes.length >= 4) {
      findings.push({
        ruleCode: 'PG-R08',
        severity: 'LOW',
        title: `Sobre-indexación en tabla '${t.tableName}' (${t.indexes.length} índices)`,
        evidence: `${t.indexes.length} índices activos degradan la velocidad de INSERT/UPDATE/DELETE.`,
        explanation: 'Cada índice B-Tree adicional debe mantenerse sincronizado en cada operación de escritura.',
        suggestedAction:
          'Revisar índices experimentales redundantes y eliminar los que no reduzcan bloques en tus consultas.',
        suggestedIndex: null,
        suggestedSql: null,
      });
    }
  }

  const deduped = new Map<string, DiagnosticFindingDto>();
  for (const f of findings) {
    const k = `${f.ruleCode}|${f.title}`;
    if (!deduped.has(k)) deduped.set(k, f);
  }
  const rank = (s: string) => (s === 'HIGH' ? 0 : s === 'MEDIUM' ? 1 : 2);
  return Array.from(deduped.values())
    .sort((a, b) => rank(a.severity) - rank(b.severity))
    .slice(0, 6);
}

function columnsForTable(tableName: string | undefined | null, schema: TableSchemaDto[]): Set<string> {
  if (!tableName) return new Set();
  const target = tableName.toLowerCase();
  const cols = new Set<string>();
  for (const t of schema) {
    if (t.tableName.toLowerCase() === target) {
      for (const c of t.columns ?? []) {
        cols.add(c.name.toLowerCase());
      }
    }
  }
  return cols;
}

function inferGenericIndex(
  sql: string,
  node: ExplainPlanNodeDto,
  schema: TableSchemaDto[]
): CreateIndexRequest | null {
  const table = node.relationName?.trim();
  if (!table) return null;
  const tableCols = columnsForTable(table, schema);
  const filter = node.filter ?? '';
  const wherePart = extractWhereClause(sql);
  const orderedKeys = new Map<string, string>();

  const collect = (text: string, pattern: RegExp) => {
    for (const m of text.matchAll(pattern)) {
      if (orderedKeys.size >= 3) break;
      const col = m[1].toLowerCase();
      if (SQL_KEYWORDS.has(col)) continue;
      if (tableCols.size === 0 || tableCols.has(col)) {
        if (!orderedKeys.has(col)) orderedKeys.set(col, col);
      }
    }
  };

  const eqRe = /\b(?:[a-z_][a-z0-9_]*\.)?([a-z_][a-z0-9_]*)\s*=/gi;
  const rngRe = /\b(?:[a-z_][a-z0-9_]*\.)?([a-z_][a-z0-9_]*)\s*(?:>=|<=|>|<|BETWEEN\b)/gi;
  collect(filter, eqRe);
  if (tableCols.size > 0) collect(wherePart, eqRe);
  collect(filter, rngRe);
  if (tableCols.size > 0) collect(wherePart, rngRe);

  const om = sql.match(/\bORDER\s+BY\s+([\s\S]+?)(?:\bLIMIT\b|\bOFFSET\b|\bFETCH\b|;|$)/i);
  if (om) {
    const hasJoin = /\bjoin\b/i.test(sql);
    for (const rawTok of om[1].split(',')) {
      if (orderedKeys.size >= 3) break;
      const t = rawTok.trim().toLowerCase();
      if (!t) continue;
      const isDesc = /\bdesc\b/.test(t);
      const col = t
        .replace(/\b(asc|desc|nulls|first|last)\b/g, '')
        .trim()
        .split('.')
        .pop()!
        .replace(/"/g, '')
        .trim();
      if (!col || SQL_KEYWORDS.has(col)) continue;
      if (tableCols.size > 0 ? tableCols.has(col) : !hasJoin) {
        const formatted = isDesc ? `${col}:desc` : col;
        if (!orderedKeys.has(col) || orderedKeys.get(col) === col) {
          orderedKeys.set(col, isDesc ? formatted : orderedKeys.get(col) ?? formatted);
        }
      }
    }
  }

  if (orderedKeys.size === 0) return null;
  return {
    table,
    keyColumns: Array.from(orderedKeys.values()),
    includeColumns: [],
    partialColumn: null,
    partialValue: null,
    method: 'BTREE',
  };
}

function extractLeadingIndexColumn(
  tableName: string | undefined | null,
  indexName: string,
  schema: TableSchemaDto[]
): string | null {
  if (!indexName) return null;
  for (const t of schema) {
    if (tableName && t.tableName.toLowerCase() !== tableName.toLowerCase()) continue;
    for (const idx of t.indexes) {
      if (idx.indexName.toLowerCase() !== indexName.toLowerCase() || !idx.indexDefinition) continue;
      const m = idx.indexDefinition.match(/USING\s+btree\s*\(([^)]+)\)/i);
      if (m) {
        return m[1].split(',')[0].trim().toLowerCase().replace(/"/g, '').split(/\s+/)[0] || null;
      }
    }
  }
  return null;
}

function extractIndexCondColumns(node: ExplainPlanNodeDto, tableCols: Set<string>): string[] {
  const cond = node.indexCond || node.children.find((c) => c.indexCond)?.indexCond || '';
  if (!cond) return [];
  const cols: string[] = [];
  for (const m of cond.matchAll(/\b(?:[a-z_][a-z0-9_]*\.)?([a-z_][a-z0-9_]*)\s*(?:=|>=|<=|>|<)/gi)) {
    const col = m[1].toLowerCase();
    if (!SQL_KEYWORDS.has(col) && (tableCols.size === 0 || tableCols.has(col)) && !cols.includes(col)) {
      cols.push(col);
    }
  }
  return cols;
}

function extractProjectedColumns(sql: string, tableCols: Set<string>, keyCols: string[]): string[] {
  if (tableCols.size === 0) return [];
  const m = sql.match(/^\s*(?:WITH[\s\S]+?\)\s*)?SELECT\s+(?:DISTINCT\s+)?([\s\S]+?)\bFROM\b/i);
  if (!m || m[1].includes('*')) return [];
  const keySet = new Set(keyCols.map((k) => k.split(':')[0].toLowerCase()));
  const extras: string[] = [];
  for (const item of m[1].split(',')) {
    if (extras.length >= 4) break;
    let tok = item.trim().toLowerCase().replace(/\s+as\s+[a-z_][a-z0-9_]*$/, '').trim();
    if (tok.includes('(') || tok.includes(' ')) continue;
    tok = tok.split('.').pop()!.replace(/"/g, '').trim();
    if (tableCols.has(tok) && !keySet.has(tok) && !extras.includes(tok)) {
      extras.push(tok);
    }
  }
  return extras;
}

function extractWhereClause(sql: string): string {
  const lower = sql.toLowerCase();
  const idx = lower.indexOf('where');
  if (idx < 0) return '';
  const tail = sql.slice(idx + 5);
  const tailLower = tail.toLowerCase();
  let cut = tail.length;
  for (const kw of ['group by', 'having', 'order by', 'limit', 'offset', 'fetch']) {
    const pos = tailLower.indexOf(kw);
    if (pos >= 0 && pos < cut) cut = pos;
  }
  return tail.slice(0, cut);
}

function escapeRegex(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function extractAllScopedWhereClauses(sql: string): string {
  const segments: string[] = [];
  const re = /\bWHERE\b/gi;
  let match: RegExpExecArray | null;
  while ((match = re.exec(sql)) !== null) {
    const tail = sql.slice(match.index + match[0].length);
    let depth = 0;
    let endOffset = tail.length;
    for (let i = 0; i < tail.length; i++) {
      const ch = tail[i];
      if (ch === '(') depth++;
      else if (ch === ')') {
        if (depth === 0) {
          endOffset = i;
          break;
        }
        depth--;
      }
    }
    let slice = tail.slice(0, endOffset);
    const stopMatch = slice.match(/\b(?:GROUP\s+BY|HAVING|ORDER\s+BY|LIMIT|OFFSET|FETCH|UNION|INTERSECT|EXCEPT)\b|;/i);
    if (stopMatch && stopMatch.index !== undefined) {
      slice = slice.slice(0, stopMatch.index);
    }
    segments.push(slice);
  }
  return segments.join(' ');
}
