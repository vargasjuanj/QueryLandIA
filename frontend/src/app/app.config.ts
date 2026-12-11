import { provideHttpClient, withFetch } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { BackendHttpEngine } from './core/engine/backend-http.engine';
import { PGliteBrowserEngine } from './core/engine/pglite-browser.engine';
import { BACKEND_ENGINE, PGLITE_ENGINE } from './core/engine/query-engine.port';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withFetch()),
    { provide: BACKEND_ENGINE, useExisting: BackendHttpEngine },
    { provide: PGLITE_ENGINE, useExisting: PGliteBrowserEngine },
  ],
};
