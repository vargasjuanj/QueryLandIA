# PG-R08 — Costo de Escritura DML, Sobre-Indexación y Predicados Catch-All

* **Regla asociada:** `PG-R08`
* **Costo oculto en `INSERT` / `UPDATE` / `DELETE`:** Cada índice adicional obliga a PostgreSQL a mantener otro B-Tree (además de poder bloquear optimizaciones HOT en `UPDATE`). Cuando una tabla acumula 4+ índices, conviene revisar índices redundantes por prefijo (ej. `(a)` es redundante si ya existe `(a, b)`) y consolidar usando `INCLUDE`.
* **Antipatrón Catch-All (`WHERE ($1 IS NULL OR col = $1)`):** Obliga al planner a generar un plan genérico conservador (frecuentemente `Seq Scan`) que ignora índices selectivos. Separar por predicados activos según parámetros presentes.
