# PG-R02 — B-Tree, Prefijo Izquierdo e Igualdad antes que Rango

* **Regla asociada:** `PG-R02`
* **Estructura física:** En PostgreSQL el B-Tree (`nbtree`) almacena páginas internas de enrutamiento y **páginas hoja enlazadas horizontalmente** con pares `(clave, ctid)` apuntando al Heap.
* **Regla del prefijo izquierdo (*Leftmost Prefix*):**
  * Un índice compuesto `(region, customer_id)` sirve para `WHERE region = 'AR'` y para `WHERE region = 'AR' AND customer_id = 421`, **pero NO puede usarse eficazmente si falta `region` en el `WHERE`**.
* **Orden óptimo en índices compuestos:**
  1. Primero columnas filtradas por **igualdad (`=`)**, porque fijan un subrango exacto en el B-Tree.
  2. Luego columnas de **rango (`>=`, `BETWEEN`, `<`)** o de **`ORDER BY`** (priorizando `(igualdad, ORDER BY / rango)` cuando se busca eliminar un `Sort`).
