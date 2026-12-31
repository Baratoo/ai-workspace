import { build } from 'esbuild';

const shared = {
  bundle: true,
  platform: 'node',
  target: 'node24',
  format: 'cjs',
  external: ['electron'],
  logLevel: 'warning',
};

await Promise.all([
  build({ ...shared, entryPoints: ['src/main/main.ts'], outfile: 'dist/main.cjs' }),
  build({ ...shared, entryPoints: ['src/preload/preload.ts'], outfile: 'dist/preload.cjs' }),
]);
