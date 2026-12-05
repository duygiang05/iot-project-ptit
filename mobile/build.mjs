import { cpSync, existsSync, mkdirSync, rmSync } from 'node:fs';
import { resolve } from 'node:path';
import { build } from 'esbuild';

const root = resolve(import.meta.dirname);
const output = resolve(root, 'www');
rmSync(output, { recursive: true, force: true });
mkdirSync(output, { recursive: true });
cpSync(resolve(root, 'src'), output, { recursive: true });
cpSync(resolve(root, '../frontend/shared-data.js'), resolve(output, 'shared-data.js'));
cpSync(resolve(root, 'node_modules/leaflet/dist'), resolve(output, 'vendor/leaflet'), { recursive: true });
const pushConfigured = existsSync(resolve(root, 'android/app/google-services.json'));
await build({ entryPoints: [resolve(root, 'src/app.js')], bundle: true,
  outfile: resolve(output, 'app.js'), platform: 'browser', format: 'iife', target: 'es2020',
  define: { __SMARTCANE_FIREBASE_CONFIGURED__: JSON.stringify(pushConfigured) } });
console.log('Mobile web assets built from mobile/src and shared-data.js');
