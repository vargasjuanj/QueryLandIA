# Verification — 07 · Gimnasio SQL, CBO y Conector PG Externo (F-08, F-10, F-11)

- 10/10 retos verificados empíricamente contra PostgreSQL 17.
- Prueba API + navegador en vivo contra BD externa nueva (`tienda_externa`, solo lectura `422` ante DDL y `qwen2.5-coder:3b` `degradedMode: false`).
- `.\scripts\verify.ps1` + `PostgresExplainIT`: passed.
