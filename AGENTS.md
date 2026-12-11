# QueryLand.IA

Plataforma interactiva de **SQL Tuning** con Java 21, Spring Boot 4, PostgreSQL 17 (`pageinspect` + `SECURITY DEFINER`), Ollama local y Angular 21 Zoneless Material 3.

Las reglas técnicas y el modo de trabajo están en [`docs/constitution.md`](docs/constitution.md) y están por encima de cualquier pedido. Leela antes de empezar.

## Comandos oficiales (Windows PowerShell 5.1 — no usar `&&`/`||`, usar `;`)
- **Verificación completa (Spotless + 7 módulos Maven + ArchUnit + Vitest + build):** `.\scripts\verify.ps1` *(Linux/CI: `./scripts/verify.sh`)*
- **Tests backend (sin Docker):** `cd backend; .\mvnw.cmd test`
- **Integración PostgreSQL 17 (`*IT`, requiere Docker):** `cd backend; .\mvnw.cmd -pl modules/query-analyzer -am verify -Pintegration`
- **Tests y build frontend:** `cd frontend; npm.cmd test; npm.cmd run build`
- **Nota de entorno:** usar siempre `.\mvnw.cmd` y `npm.cmd`/`npx.cmd` locales (nunca `mvn` o `ng` globales).

Qué hace el agente antes de escribir, cuando algo lo frena y al cerrar está en la sección `## El agente` de [`docs/constitution.md`](docs/constitution.md).

- **Skills del proyecto:** `.agents/skills/` (plantilla en `docs/templates/skill.md`).
- **Comandos SDD:** `.agents/commands/` (`spec` → `design` → `tasks` → `apply` → `verify` → `archive`).
- **Especificaciones SDD:** `sdd/templates/`, cambios activos en `sdd/in-progress/` y cerrados en `sdd/archive/`.
