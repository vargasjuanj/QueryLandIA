# Spec — 03 · Visualizador B+Tree Representativo e Inspección de Catálogo (F-03)

**Estado:** archived

## Objetivo

Construir la estructura visual del árbol B+Tree de la tabla consultada a partir de metadatos reales (`pg_indexes`, `pg_class`, cuantiles y correlación de `pg_stats`), clasificando el modo de acceso (`INDEX_ONLY_SCAN`, `INDEX_SCAN_EQ`, `INDEX_SCAN_RANGE`, `INDEX_BYPASSED`, `NO_INDEX`). *(Posteriormente ampliado con páginas físicas reales vía `pageinspect` en el cambio 08).*

## Escenarios cubiertos
- **E1:** Recorrido Root → Branch → Leaf y enlace TID cuando el índice está activo; enlaces horizontales entre hojas resaltados en rango (`INDEX_SCAN_RANGE`).
- **E2:** Omisión clara del recorrido (`INDEX_BYPASSED`) cuando una función o prefijo invertido invalida el índice.
