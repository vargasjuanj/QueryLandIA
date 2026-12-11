# Comando SDD: `/archive`

1. Verificá que `tasks.md` tenga todas las tareas `[x]` y `verification.md` refleje `0` fallos posteriores al último cambio.
2. Mové `sdd/in-progress/<cambio>/` completo hacia `sdd/archive/<cambio>/`.
3. Actualizá `docs/BACKLOG.md`, `CHANGELOG.md`, `README.md` y `docs/WORKFLOW_EVOLUTION.md`.
4. Confirmá con `git status` y `.\scripts\verify.ps1` antes del commit final de cierre.
