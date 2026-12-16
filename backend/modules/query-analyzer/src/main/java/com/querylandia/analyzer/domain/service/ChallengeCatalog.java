package com.querylandia.analyzer.domain.service;

import com.querylandia.contracts.ChallengeDto;
import java.util.List;

/** Preloaded 10 PostgreSQL B-Tree indexing & SQL tuning challenges over ql_sandbox. */
public final class ChallengeCatalog {

    private static final List<ChallengeDto> CHALLENGES = List.of(
            new ChallengeDto(
                    "challenge-1",
                    "1. Función en WHERE rompe el B-Tree",
                    "Non-SARGable Predicate",
                    "Aunque existe idx_orders_created_at, envolver created_at en EXTRACT(YEAR/MONTH) impide navegar el B-Tree.",
                    "Reescribí el WHERE para usar el índice existente, bajar a ≤ 760 bloques y lograr Rows Removed = 0 (sin crear índices).",
                    "Reemplazá EXTRACT(YEAR/MONTH FROM created_at) por rango semiabierto: created_at >= '2025-12-01' AND created_at < '2026-01-01'.",
                    760,
                    """
                    SELECT id, customer_id, created_at, total_amount
                    FROM ql_sandbox.orders
                    WHERE EXTRACT(YEAR FROM created_at) = 2025
                      AND EXTRACT(MONTH FROM created_at) = 12;""",
                    "Seq Scan (~900+ bloques) -> Bitmap/Index Scan con Rows Removed = 0."),
            new ChallengeDto(
                    "challenge-2",
                    "2. Prefijo izquierdo y orden de columnas",
                    "Leftmost Prefix & Sort Elimination",
                    "El índice existente (region, customer_id) no se aprovecha bien si no filtrás por region. Además ORDER BY obliga a ordenar.",
                    "Reducí las lecturas de I/O a ≤ 15 bloques y eliminá el filtro extra que descarta filas después del índice diseñando un índice B-Tree adecuado.",
                    "Usá igualdad primero y rango/orden después: creá un índice compuesto en orders sobre (customer_id, created_at DESC).",
                    15,
                    """
                    SELECT id, status, created_at, total_amount
                    FROM ql_sandbox.orders
                    WHERE customer_id = 421
                      AND created_at >= '2025-06-01'
                    ORDER BY created_at DESC;""",
                    "Bitmap/Sort (~100 bloques) -> B-Tree alineado (<= 15 bloques)."),
            new ChallengeDto(
                    "challenge-3",
                    "3. Covering Index y adiós al Heap",
                    "INCLUDE -> Index Only Scan",
                    "Un índice tradicional sobre (customer_id) igualmente salta al Heap para leer status y total_amount.",
                    "Lográ un Index Only Scan real leyendo ≤ 10 bloques totales sin saltar a la tabla (Heap) para buscar las columnas del SELECT.",
                    "Creá un Covering Index en orders sobre (customer_id) con INCLUDE (status, total_amount).",
                    10,
                    """
                    SELECT customer_id, status, total_amount
                    FROM ql_sandbox.orders
                    WHERE customer_id = 421;""",
                    "Index Only Scan con Heap Fetches mínimos y <= 10 bloques totales."),
            new ChallengeDto(
                    "challenge-4",
                    "4. Selectividad extrema e Índice Parcial",
                    "Partial Index & Top-N LIMIT",
                    "El estado 'PENDING' representa solo ~1% de la tabla orders; indexar toda la tabla desperdicia espacio.",
                    "Bajá de >1.000 bloques a ≤ 35 bloques indexando únicamente el subconjunto caliente 'PENDING'.",
                    "Creá un índice parcial en orders sobre (created_at DESC) con predicado WHERE status = 'PENDING'.",
                    35,
                    """
                    SELECT id, customer_id, created_at, total_amount
                    FROM ql_sandbox.orders
                    WHERE status = 'PENDING'
                    ORDER BY created_at DESC
                    LIMIT 20;""",
                    "Escaneo extenso -> Index Scan parcial + Limit sin Sort (<= 35 bloques)."),
            new ChallengeDto(
                    "challenge-5",
                    "5. JOIN VIP + Pedidos Pendientes",
                    "JOIN Indexing (NL vs Hash)",
                    "Cruzar customers (tier = 'VIP') con orders pendientes sin un índice selectivo obliga a revisar cientos de bloques.",
                    "Optimizá el JOIN reduciendo las lecturas totales a ≤ 120 bloques sin modificar la consulta.",
                    "Creá 2 índices cubrientes parciales para que el CBO resuelva con Hash Join sin saltar al Heap: customers(id) INCLUDE (full_name) WHERE tier = 'VIP' y orders(customer_id) INCLUDE (created_at, total_amount) WHERE status = 'PENDING'.",
                    120,
                    """
                    SELECT c.id, c.full_name, o.created_at, o.total_amount
                    FROM ql_sandbox.customers c
                    INNER JOIN ql_sandbox.orders o ON o.customer_id = c.id
                    WHERE c.tier = 'VIP'
                      AND o.status = 'PENDING'
                    ORDER BY o.created_at DESC
                    LIMIT 25;""",
                    "JOIN filtrado sobre índice parcial (<= 120 bloques)."),
            new ChallengeDto(
                    "challenge-6",
                    "6. Anti-Join: COUNT(*)=0 vs NOT EXISTS",
                    "Anti-Join & NULL Safety",
                    "Contar filas con subconsulta (SELECT COUNT(*) ...) = 0 recorre de más en lugar de hacer cortocircuito en el primer match.",
                    "Reescribí el anti-join con NOT EXISTS (sin trampa de NULL de NOT IN) y apoyalo en índice para bajar a ≤ 140 bloques.",
                    "Cambiá (SELECT COUNT(*) ...) = 0 por AND NOT EXISTS (SELECT 1 FROM ql_sandbox.orders o WHERE o.customer_id = c.id AND o.status = 'PENDING') y creá índice parcial orders(customer_id) WHERE status = 'PENDING'.",
                    140,
                    """
                    SELECT c.id, c.full_name
                    FROM ql_sandbox.customers c
                    WHERE c.tier = 'VIP'
                      AND (SELECT COUNT(*)
                           FROM ql_sandbox.orders o
                           WHERE o.customer_id = c.id
                             AND o.status = 'PENDING') = 0
                    ORDER BY c.id
                    LIMIT 30;""",
                    "Hash/SubPlan costoso -> Anti-Join con Index Only Scan parcial (<= 140 bloques)."),
            new ChallengeDto(
                    "challenge-7",
                    "7. Top-1 por grupo con ROW_NUMBER()",
                    "Window Function & Sort Elimination",
                    "Calcular el último pedido de cada cliente con ROW_NUMBER() exige ordenar si ningún índice respeta PARTITION BY + ORDER BY.",
                    "Acelerá el WindowAgg reduciendo el I/O total de la consulta a ≤ 180 bloques.",
                    "Creá un índice cubriente en orders alineado a partición y orden: (customer_id, created_at DESC, id DESC) INCLUDE (total_amount) para alimentar WindowAgg vía Index Only Scan sin Sort ni Heap Fetches.",
                    180,
                    """
                    WITH ranked AS (
                      SELECT o.customer_id, o.id AS order_id, o.created_at, o.total_amount,
                             ROW_NUMBER() OVER (PARTITION BY o.customer_id ORDER BY o.created_at DESC, o.id DESC) AS rn
                      FROM ql_sandbox.orders o
                      WHERE o.customer_id <= 10
                    )
                    SELECT customer_id, order_id, created_at, total_amount
                    FROM ranked
                    WHERE rn = 1
                    ORDER BY customer_id;""",
                    "Seq/Bitmap masivo -> Index Scan ordenado alimentando WindowAgg (<= 180 bloques)."),
            new ChallengeDto(
                    "challenge-8",
                    "8. Paginación OFFSET 10000 vs Keyset",
                    "Keyset Pagination O(1)",
                    "OFFSET 10000 obliga a leer y descartar las primeras 10.000 filas en cada página (complejidad lineal/cuadrática).",
                    "Reemplazá OFFSET 10000 por paginación Keyset con tupla de cursor y bajá las lecturas a ≤ 45 bloques.",
                    "Quitá OFFSET 10000, agregá WHERE (created_at, id) < ('2025-06-01 00:00:00', 50000) y creá índice orders(created_at DESC, id DESC).",
                    45,
                    """
                    SELECT id, customer_id, created_at, total_amount
                    FROM ql_sandbox.orders
                    ORDER BY created_at DESC, id DESC
                    OFFSET 10000
                    LIMIT 20;""",
                    "Barrido profundo por OFFSET -> Keyset directo con Index Scan (<= 45 bloques)."),
            new ChallengeDto(
                    "challenge-9",
                    "9. Seguros Q1: Pólizas AUTO + Deuda + Siniestros",
                    "CTE + JOIN + SARGable + E-R-S",
                    "Consulta del dominio Seguros (10k pólizas, 60k cuotas): p.fecha_emision / 10000 = 2026 invalida cualquier índice y faltan índices E-R-S cubrientes en las 3 tablas.",
                    "Reescribí p.fecha_emision / 10000 = 2026 como rango SARGable y creá índices E-R-S cubrientes en polizas, cuotas y siniestros para bajar a ≤ 180 bloques.",
                    "Reemplazá p.fecha_emision / 10000 = 2026 por p.fecha_emision >= 20260101 AND p.fecha_emision <= 20261231, y creá polizas(ramo, sucursal, estado, fecha_emision) INCLUDE (poliza_id, cliente_dni), cuotas(poliza_id) INCLUDE (cuota_id, importe) WHERE pagada = 'N' y siniestros(estado, poliza_id). Recordá incluir cuota_id en INCLUDE para habilitar Index Only Scan en COUNT(c.cuota_id).",
                    180,
                    """
                    WITH siniestros_por_poliza AS (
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
                    FETCH FIRST 10 ROWS ONLY;""",
                    "Seq Scan en 3 tablas -> Rango SARGable + Index Only Scans E-R-S (<= 180 bloques)."),
            new ChallengeDto(
                    "challenge-10",
                    "10. Seguros Q2: Cuotas Impagas sin Siniestros",
                    "Anti-Join NOT EXISTS + Top-N",
                    "Traer las 10 cuotas impagas más próximas a vencer de pólizas vigentes sin siniestros obliga a recorrer las 60.000 cuotas sin índice ni orden.",
                    "Diseñá índices en cuotas y siniestros para evitar el Seq Scan + Sort y bajar las lecturas totales a ≤ 120 bloques sin cambiar la consulta.",
                    "Creá cuotas(pagada, fecha_vencimiento) INCLUDE (poliza_id, nro_cuota, importe) y siniestros(poliza_id) para cortar de inmediato en FETCH FIRST 10 ROWS.",
                    120,
                    """
                    SELECT c.poliza_id, c.nro_cuota, c.fecha_vencimiento, c.importe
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
                    FETCH FIRST 10 ROWS ONLY;""",
                    "Seq Scan + Sort en 60k cuotas -> Index Only Scan Top-N + Anti-Join (<= 120 bloques)."));

    private ChallengeCatalog() {}

    public static List<ChallengeDto> all() {
        return CHALLENGES;
    }
}
