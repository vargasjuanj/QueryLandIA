# Comando SDD: `/verify`

1. Comprobá uno por uno todos los escenarios `E1..En` de `sdd/in-progress/<cambio>/spec.md` contra tests reales y ejecución en vivo.
2. Corré `.\scripts\verify.ps1` y, si corresponde, `cd backend; .\mvnw.cmd -pl modules/query-analyzer -am verify -Pintegration`.
3. Registrá resultados y evidencia exacta (comandos, cantidades reales y capturas) en `sdd/in-progress/<cambio>/verification.md`. Este paso reporta con honestidad: si algo falla, vuelve a `/apply` hasta corregir y re-verificar.
4. ✋ **Checkpoint:** esperá conformidad antes de ejecutar `/archive`.
