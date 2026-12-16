import { ChallengeDto } from '../../models/querylandia.models';

export const CHALLENGES_CATALOG: ChallengeDto[] = [
  {
    id: 'challenge-1',
    title: '1. Función en WHERE rompe el B-Tree',
    conceptTag: 'Non-SARGable Predicate',
    description:
      'Aunque existe idx_orders_created_at, envolver created_at en EXTRACT(YEAR/MONTH) impide navegar el B-Tree.',
    goal: 'Reescribí el WHERE para usar el índice existente, bajar a ≤ 760 bloques y lograr Rows Removed = 0 (sin crear índices).',
    hint: "Reemplazá EXTRACT(YEAR/MONTH FROM created_at) por rango semiabierto: created_at >= '2025-12-01' AND created_at < '2026-01-01'.",
    targetMaxBlocks: 760,
    initialSql: `SELECT id, customer_id, created_at, total_amount
FROM ql_sandbox.orders
WHERE EXTRACT(YEAR FROM created_at) = 2025
  AND EXTRACT(MONTH FROM created_at) = 12;`,
    expectedOutcome: 'Seq Scan (~300+ bloques) -> Bitmap/Index Scan con Rows Removed = 0.',
  },
  {
    id: 'challenge-2',
    title: '2. Prefijo izquierdo y orden de columnas',
    conceptTag: 'Leftmost Prefix & Sort Elimination',
    description:
      'El índice existente (region, customer_id) no se aprovecha bien si no filtrás por region. Además ORDER BY obliga a ordenar.',
    goal: 'Reducí las lecturas de I/O a ≤ 15 bloques y eliminá el filtro extra que descarta filas después del índice diseñando un índice B-Tree adecuado.',
    hint: 'Usá igualdad primero y rango/orden después: creá un índice compuesto en orders sobre (customer_id, created_at DESC).',
    targetMaxBlocks: 15,
    initialSql: `SELECT id, status, created_at, total_amount
FROM ql_sandbox.orders
WHERE customer_id = 421
  AND created_at >= '2025-06-01'
ORDER BY created_at DESC;`,
    expectedOutcome: 'Bitmap/Sort -> B-Tree alineado (<= 15 bloques).',
  },
  {
    id: 'challenge-3',
    title: '3. Covering Index y adiós al Heap',
    conceptTag: 'INCLUDE -> Index Only Scan',
    description:
      'Un índice tradicional sobre (customer_id) igualmente salta al Heap para leer status y total_amount.',
    goal: 'Lográ un Index Only Scan real leyendo ≤ 10 bloques totales sin saltar a la tabla (Heap) para buscar las columnas del SELECT.',
    hint: 'Creá un Covering Index en orders sobre (customer_id) con INCLUDE (status, total_amount).',
    targetMaxBlocks: 10,
    initialSql: `SELECT customer_id, status, total_amount
FROM ql_sandbox.orders
WHERE customer_id = 421;`,
    expectedOutcome: 'Index Only Scan con Heap Fetches mínimos y <= 10 bloques totales.',
  },
  {
    id: 'challenge-4',
    title: '4. Selectividad extrema e Índice Parcial',
    conceptTag: 'Partial Index & Top-N LIMIT',
    description:
      "El estado 'PENDING' representa solo ~1% de la tabla orders; indexar toda la tabla desperdicia espacio.",
    goal: "Bajá de >1.000 bloques a ≤ 35 bloques indexando únicamente el subconjunto caliente 'PENDING'.",
    hint: "Creá un índice parcial en orders sobre (created_at DESC) con predicado WHERE status = 'PENDING'.",
    targetMaxBlocks: 35,
    initialSql: `SELECT id, customer_id, created_at, total_amount
FROM ql_sandbox.orders
WHERE status = 'PENDING'
ORDER BY created_at DESC
LIMIT 20;`,
    expectedOutcome: 'Escaneo extenso -> Index Scan parcial + Limit sin Sort (<= 35 bloques).',
  },
  {
    id: 'challenge-5',
    title: '5. JOIN VIP + Pedidos Pendientes',
    conceptTag: 'JOIN Indexing (NL vs Hash)',
    description:
      "Cruzar customers (tier = 'VIP') con orders pendientes sin un índice selectivo obliga a revisar cientos de bloques.",
    goal: 'Optimizá el JOIN reduciendo las lecturas totales a ≤ 120 bloques sin modificar la consulta.',
    hint: "Creá 2 índices cubrientes parciales para que el CBO resuelva con Hash Join sin saltar al Heap: customers(id) INCLUDE (full_name) WHERE tier = 'VIP' y orders(customer_id) INCLUDE (created_at, total_amount) WHERE status = 'PENDING'.",
    targetMaxBlocks: 120,
    initialSql: `SELECT c.id, c.full_name, o.created_at, o.total_amount
FROM ql_sandbox.customers c
INNER JOIN ql_sandbox.orders o ON o.customer_id = c.id
WHERE c.tier = 'VIP'
  AND o.status = 'PENDING'
ORDER BY o.created_at DESC
LIMIT 25;`,
    expectedOutcome: 'JOIN filtrado sobre índice parcial (<= 120 bloques).',
  },
  {
    id: 'challenge-6',
    title: '6. Anti-Join: COUNT(*)=0 vs NOT EXISTS',
    conceptTag: 'Anti-Join & NULL Safety',
    description:
      'Contar filas con subconsulta (SELECT COUNT(*) ...) = 0 recorre de más en lugar de hacer cortocircuito en el primer match.',
    goal: 'Reescribí el anti-join con NOT EXISTS (sin trampa de NULL de NOT IN) y apoyalo en índice para bajar a ≤ 140 bloques.',
    hint: "Cambiá (SELECT COUNT(*) ...) = 0 por AND NOT EXISTS (SELECT 1 FROM ql_sandbox.orders o WHERE o.customer_id = c.id AND o.status = 'PENDING') y creá índice parcial orders(customer_id) WHERE status = 'PENDING'.",
    targetMaxBlocks: 140,
    initialSql: `SELECT c.id, c.full_name
FROM ql_sandbox.customers c
WHERE c.tier = 'VIP'
  AND (SELECT COUNT(*)
       FROM ql_sandbox.orders o
       WHERE o.customer_id = c.id
         AND o.status = 'PENDING') = 0
ORDER BY c.id
LIMIT 30;`,
    expectedOutcome: 'Hash/SubPlan costoso -> Anti-Join con Index Only Scan parcial (<= 140 bloques).',
  },
  {
    id: 'challenge-7',
    title: '7. Top-1 por grupo con ROW_NUMBER()',
    conceptTag: 'Window Function & Sort Elimination',
    description:
      'Calcular el último pedido de cada cliente con ROW_NUMBER() exige ordenar si ningún índice respeta PARTITION BY + ORDER BY.',
    goal: 'Acelerá el WindowAgg reduciendo el I/O total de la consulta a ≤ 180 bloques.',
    hint: 'Creá un índice cubriente en orders alineado a partición y orden: (customer_id, created_at DESC, id DESC) INCLUDE (total_amount) para alimentar WindowAgg vía Index Only Scan sin Sort ni Heap Fetches.',
    targetMaxBlocks: 180,
    initialSql: `WITH ranked AS (
  SELECT o.customer_id, o.id AS order_id, o.created_at, o.total_amount,
         ROW_NUMBER() OVER (PARTITION BY o.customer_id ORDER BY o.created_at DESC, o.id DESC) AS rn
  FROM ql_sandbox.orders o
  WHERE o.customer_id <= 10
)
SELECT customer_id, order_id, created_at, total_amount
FROM ranked
WHERE rn = 1
ORDER BY customer_id;`,
    expectedOutcome: 'Seq/Bitmap masivo -> Index Scan ordenado alimentando WindowAgg (<= 180 bloques).',
  },
  {
    id: 'challenge-8',
    title: '8. Paginación OFFSET 10000 vs Keyset',
    conceptTag: 'Keyset Pagination O(1)',
    description:
      'OFFSET 10000 obliga a leer y descartar las primeras 10.000 filas en cada página (complejidad lineal/cuadrática).',
    goal: 'Reemplazá OFFSET 10000 por paginación Keyset con tupla de cursor y bajá las lecturas a ≤ 45 bloques.',
    hint: "Quitá OFFSET 10000, agregá WHERE (created_at, id) < ('2025-06-01 00:00:00', 50000) y creá índice orders(created_at DESC, id DESC).",
    targetMaxBlocks: 45,
    initialSql: `SELECT id, customer_id, created_at, total_amount
FROM ql_sandbox.orders
ORDER BY created_at DESC, id DESC
OFFSET 10000
LIMIT 20;`,
    expectedOutcome: 'Barrido profundo por OFFSET -> Keyset directo con Index Scan (<= 45 bloques).',
  },
  {
    id: 'challenge-9',
    title: '9. Seguros Q1: Pólizas AUTO + Deuda + Siniestros',
    conceptTag: 'CTE + JOIN + SARGable + E-R-S',
    description:
      'Consulta del dominio Seguros: p.fecha_emision / 10000 = 2026 invalida cualquier índice y faltan índices E-R-S cubrientes en las 3 tablas.',
    goal: 'Reescribí p.fecha_emision / 10000 = 2026 como rango SARGable y creá índices E-R-S cubrientes en polizas, cuotas y siniestros para bajar a ≤ 180 bloques.',
    hint: 'Reemplazá p.fecha_emision / 10000 = 2026 por p.fecha_emision >= 20260101 AND p.fecha_emision <= 20261231, y creá polizas(ramo, sucursal, estado, fecha_emision) INCLUDE (poliza_id, cliente_dni), cuotas(poliza_id) INCLUDE (cuota_id, importe) WHERE pagada = \'N\' y siniestros(estado, poliza_id). Recordá incluir cuota_id en INCLUDE para habilitar Index Only Scan en COUNT(c.cuota_id).',
    targetMaxBlocks: 180,
    initialSql: `WITH siniestros_por_poliza AS (
  SELECT poliza_id, COUNT(*) AS cant_abiertos
  FROM ql_sandbox.siniestros
  WHERE estado = 'ABIERTO'
  GROUP BY poliza_id
)
SELECT p.poliza_id, p.cliente_dni,
       COUNT(c.cuota_id) AS cuotas_impagas,
       SUM(c.importe) AS deuda_total,
       COALESCE(sa.cant_abiertos, 0) AS siniestros_abiertos
FROM ql_sandbox.polizas p
INNER JOIN ql_sandbox.cuotas c
   ON c.poliza_id = p.poliza_id
  AND c.pagada = 'N'
LEFT JOIN siniestros_por_poliza sa
   ON sa.poliza_id = p.poliza_id
WHERE p.ramo = 'AUTO'
  AND p.sucursal = 'MENDOZA'
  AND p.estado = 'VIGENTE'
  AND p.fecha_emision / 10000 = 2026
GROUP BY p.poliza_id, p.cliente_dni, sa.cant_abiertos
HAVING SUM(c.importe) > 50000
ORDER BY deuda_total DESC
FETCH FIRST 10 ROWS ONLY;`,
    expectedOutcome: 'Seq Scan en 3 tablas -> Rango SARGable + Index Only Scans E-R-S (<= 180 bloques).',
  },
  {
    id: 'challenge-10',
    title: '10. Seguros Q2: Cuotas Impagas sin Siniestros',
    conceptTag: 'Anti-Join NOT EXISTS + Top-N',
    description:
      'Traer las 10 cuotas impagas más próximas a vencer de pólizas vigentes sin siniestros obliga a recorrer las cuotas sin índice ni orden.',
    goal: 'Diseñá índices en cuotas y siniestros para evitar el Seq Scan + Sort y bajar las lecturas totales a ≤ 120 bloques sin cambiar la consulta.',
    hint: 'Creá cuotas(pagada, fecha_vencimiento) INCLUDE (poliza_id, nro_cuota, importe) y siniestros(poliza_id) para cortar de inmediato en FETCH FIRST 10 ROWS.',
    targetMaxBlocks: 120,
    initialSql: `SELECT c.poliza_id, c.nro_cuota, c.fecha_vencimiento, c.importe
FROM ql_sandbox.cuotas c
INNER JOIN ql_sandbox.polizas p
   ON p.poliza_id = c.poliza_id
WHERE c.pagada = 'N'
  AND p.estado = 'VIGENTE'
  AND NOT EXISTS (
    SELECT 1
    FROM ql_sandbox.siniestros s
    WHERE s.poliza_id = p.poliza_id
  )
ORDER BY c.fecha_vencimiento ASC
FETCH FIRST 10 ROWS ONLY;`,
    expectedOutcome: 'Seq Scan + Sort en cuotas -> Index Only Scan Top-N + Anti-Join (<= 120 bloques).',
  },
];
