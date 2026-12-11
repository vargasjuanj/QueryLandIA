# ADR-0006 — Tema Angular Material 3, Ollama Adaptativo y Consolidación v1 (`QueryLandIA`)

- **Estado:** Aceptada (2026-12-10)
- **Alcance:** `frontend/`, `backend/modules/ai-coach/`, `backend/pom.xml`, `docs/`

## Contexto
1. **Estética repetida en frontend:** La primera interfaz usaba variables CSS ad-hoc con paleta azul/índigo/violeta similar a temas oscuros genéricos, sin una librería oficial de diseño que brinde soporte nativo de tokens y modo claro/oscuro.
2. **Parámetro `"think": false` en Ollama `0.32+`:** El adaptador `OllamaLocalAiAdapter` enviaba incondicionalmente `"think": false` en `/api/chat`. En Ollama moderno, los modelos no razonadores como `qwen2.5-coder:3b` rechazan ese campo con HTTP 400 (*does not support thinking*), provocando silenciosamente la caída al fallback determinista dentro del bloque `catch` sin advertir al desarrollador.
3. **Consolidación de producto (`QueryLandIA 1.0.0`) y marca limpia en UI:** La aplicación nunca fue publicada como versión previa; mantener el rótulo `v2` y referencias explícitas al libro *"Use The Index, Luke!"* dentro de la interfaz distraía al usuario final.

## Decisión
1. **Adoptar Angular Material 3 (`@angular/material` + `@angular/cdk` v21):**
   - Definir tema M3 oficial (`mat.theme` con `mat.$cyan-palette` primario y `mat.$orange-palette` terciario) y soporte dinámico `color-scheme: light dark` con botón de cambio claro/oscuro.
   - Mapear los tokens visuales (`--bg-*`, `--border-*`, `--text-*`, `--accent-*`) a `--mat-sys-*` y utilizar `MatButtonModule` / `MatTooltipModule` en las acciones principales.
   - Eliminar boilerplate sin uso (`app.routes.ts` vacío, `frontend/.vscode/`, `frontend/README.md`).
2. **Enviar `"think": false` solo cuando el modelo soporta thinking:**
   - Implementar `supportsThinking(model)` en `OllamaLocalAiAdapter` (`qwen3`, `deepseek-r1`, `qwq`, `gpt-oss`, `phi4-reasoning`) y omitir el campo `"think"` para `qwen2.5-coder:3b` y demás modelos estándar.
   - Registrar fallos de `/api/chat` con SLF4J `WARN` sin romper la resiliencia `degradedMode: true`.
3. **Consolidar branding y carpeta única `QueryLandIA` (`1.0.0`):**
   - Unificar artefactos Maven a `1.0.0`, eliminar menciones visibles a `"v2"` y a libros externos en la UI (manteniendo los principios de indexación B-Tree en el motor de conocimiento interno), clarificar el selector de motor (`Demo Navegador` vs `PostgreSQL Local`) y retirar la carpeta prototipo previa no publicada.

## Consecuencias
- **Positivas:** Interfaz profesional basada en Material Design 3 con modo claro/oscuro, integración real y verificada con `qwen2.5-coder:3b` local sin fallos HTTP 400 silenciosos, y repositorio limpio bajo versión `1.0.0`.
- **Negativas / Trade-offs:** La incorporación de `@angular/material` incrementa ligeramente el tamaño del bundle inicial respecto a CSS puro, manteniéndose cómodamente dentro del presupuesto configurado.
