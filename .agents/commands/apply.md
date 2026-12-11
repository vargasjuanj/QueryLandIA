# Comando SDD: `/apply`

1. Tomá **una sola tarea** pendiente de `sdd/in-progress/<cambio>/tasks.md`.
2. Cargá únicamente las skills necesarias en `.agents/skills/` y aplicá el cambio respetando `docs/constitution.md`.
3. Escribí/actualizá los tests de esa tarea (`@DisplayName("E<n>: ...")`, Vitest o `*IT.java`).
4. Corré el build/test correspondiente (`.\scripts\verify.ps1` o módulo afectado), tildá `[x]` en `tasks.md` y anotá la evidencia real en `progress.md`.
