# SDD Spec 09 — Refinamiento Material 3 (`Azure + Blue`) y Barra Única

- **Estado:** Verificado y archivado en `sdd/archive/09-material3-azure-ui-refinement/`.
- **Motivación:** Reemplazar la estética inicial de prototipo oscuro con cian neón, gradientes multicolor, grilla punteada y repetición de emojis por una interfaz sobria, consistente con **Angular Material 3 (`Azure + Blue`)**, manteniendo intacta toda la funcionalidad hexagonal, WASM y local.

## Alcance funcional y visual

1. **Paleta Material 3 (`frontend/src/styles.scss`):**
   - Tema principal cambiado de `mat.$cyan-palette` + `mat.$orange-palette` a `mat.$azure-palette` + `mat.$blue-palette`.
   - Verde semántico calmado `--accent-emerald: light-dark(#2e7d32, #66bb6a)` y contraste legible en `.btn-emerald` para modos claro y oscuro.
   - Botones con radio uniforme `6px` y botón tonal plano `.btn-ai` sin gradientes multicolor.
2. **Barra superior en fila única y botón flotante IA (`top-bar.component.*`, `ai-coach-drawer.component.*`):**
   - Disposición horizontal sin quiebre de línea en escritorio (`>= 1180px`), removiendo atributos `mat-*-button` que mezclaban estilos tipo píldora con botones rectangulares.
   - Sustitución de emojis Unicode por etiquetas limpias y SVG monocromo (`sol`/`luna`) para cambio de tema.
   - Disparador de **IA Coach / Diagnóstico** trasladado a un botón flotante Material 3 con estrella de 4 puntas y contador de hallazgos (`.ai-fab`) en el vértice inferior derecho del área de trabajo, despejando la barra superior.
3. **Superficies planas en canvas y paneles (`explain-tree`, `btree-visualizer`, `ai-coach-drawer`, `sql-editor`, modales):**
   - Eliminación del fondo punteado en `.canvas-viewport`, brillo neón en nodos SVG `.bt-node.hi` y gradiente en `.drawer-header`.
4. **Actualización documental del Harness:**
   - Sincronización de `docs/constitution.md` con la paleta `Azure + Blue` y remoción de copy redundante.

## Criterios de aceptación

- `.\scripts\verify.ps1` verde (`0` fallos: Spotless, JUnit + ArchUnit, Vitest 15/15 y build de producción Angular).
- Barra superior en una sola fila en `1440x900` (`height <= 60px`) tanto en modo `Demo Navegador (WASM)` como en modo `PostgreSQL Local` (con píldoras `PG`, `Ollama` y botón `Conectar PG`).
- Verificación visual en tema Oscuro y Claro sin errores de consola.
- Flujo vivo completo sobre Docker `--profile cloud-sim`: PostgreSQL 17 + `pageinspect` real + respuesta real no degradada de `Ollama Local (qwen2.5-coder:3b)` + comparación Antes/Después + conexión externa Solo Lectura.
