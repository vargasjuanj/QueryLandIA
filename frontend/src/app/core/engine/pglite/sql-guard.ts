import { CreateIndexRequest } from '../../models/querylandia.models';

export function validateReadOnlySelectSql(rawSql: string): string {
  const trimmed = (rawSql ?? '').trim();
  if (!trimmed) {
    throw new Error('La consulta SQL no puede estar vacía.');
  }
  const withoutTrailingSemicolon = trimmed.replace(/;\s*$/, '').trim();
  const strippedStrings = withoutTrailingSemicolon.replace(/'([^']|'')*'/g, "''");
  if (strippedStrings.includes(';')) {
    throw new Error('Solo se permite una única sentencia SELECT / WITH por análisis.');
  }
  const upper = strippedStrings.toUpperCase().trimStart();
  if (!(upper.startsWith('SELECT') || upper.startsWith('WITH') || upper.startsWith('('))) {
    throw new Error('Solo se permiten consultas de lectura SELECT / WITH en QueryLandIA.');
  }
  const forbidden = /\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|CREATE|GRANT|REVOKE|COPY|VACUUM|DO)\b/i;
  if (forbidden.test(strippedStrings)) {
    throw new Error('Operación DDL/DML bloqueada en el editor de consultas.');
  }
  return withoutTrailingSemicolon;
}

export function buildCreateIndexDdl(request: CreateIndexRequest): { indexName: string; ddl: string } {
  const safeTable = request.table.trim().toLowerCase().replace(/^ql_sandbox\./, '');
  if (!['orders', 'customers', 'polizas', 'cuotas', 'siniestros'].includes(safeTable)) {
    throw new Error(`Tabla no permitida en sandbox: ${request.table}`);
  }
  if (!request.keyColumns || request.keyColumns.length === 0 || request.keyColumns.length > 4) {
    throw new Error('Debe indicar entre 1 y 4 columnas clave para el índice.');
  }

  const keySql = request.keyColumns.map((col) => {
    const parts = col.trim().split(':');
    const colName = parts[0].replace(/[^a-zA-Z0-9_]/g, '').toLowerCase();
    const dir = parts[1]?.toUpperCase() === 'DESC' ? ' DESC' : '';
    return `${colName}${dir}`;
  });

  const method = (request.method ?? 'BTREE').toUpperCase();
  const incList = request.includeColumns?.map((c) => c.trim().toLowerCase()).join(',') ?? '';
  const partialSig = `${request.partialColumn ?? ''}=${request.partialValue ?? ''}`;
  const slug = Math.abs(
    Array.from(`${safeTable}:${method}:${keySql.join(',')}:${incList}:${partialSig}`).reduce(
      (acc, ch) => (acc * 31 + ch.charCodeAt(0)) | 0,
      7
    )
  )
    .toString(36)
    .slice(0, 6);
  const indexName = `idx_ql_exp_${slug}`;

  let ddl = `CREATE INDEX IF NOT EXISTS ${indexName} ON ql_sandbox.${safeTable} USING ${method} (${keySql.join(', ')})`;

  if (request.includeColumns && request.includeColumns.length > 0) {
    const inc = request.includeColumns.map((c) => c.replace(/[^a-zA-Z0-9_]/g, '').toLowerCase());
    ddl += ` INCLUDE (${inc.join(', ')})`;
  }

  if (request.partialColumn && request.partialValue) {
    const pCol = request.partialColumn.replace(/[^a-zA-Z0-9_]/g, '').toLowerCase();
    const pVal = request.partialValue.replace(/'/g, "''");
    ddl += ` WHERE ${pCol} = '${pVal}'`;
  }

  return { indexName, ddl: `${ddl};` };
}
