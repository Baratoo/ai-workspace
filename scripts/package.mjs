// Gera o instalador Windows com um runtime Java reduzido. Uso: pnpm package [--dir]
import { rmSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';
import { exe, jdk, root, run, runNode } from './paths.mjs';

// java.desktop: java.beans, usado pelo Spring. jdk.unsupported: sun.misc.Unsafe.
const MODULES = [
  'java.base',
  'java.desktop',
  'java.instrument',
  'java.logging',
  'java.management',
  'java.naming',
  'java.net.http',
  'java.security.jgss',
  'java.sql',
  'java.xml',
  'jdk.unsupported',
];

const desktop = join(root, 'desktop');
const runtime = join(desktop, 'out/runtime');

rmSync(runtime, { recursive: true, force: true });
run(join(jdk, 'bin', exe('jlink')), [
  '--add-modules',
  MODULES.join(','),
  '--strip-debug',
  '--no-header-files',
  '--no-man-pages',
  '--compress=zip-6',
  '--output',
  runtime,
]);

const builder = createRequire(join(desktop, 'package.json')).resolve('electron-builder/cli.js');
runNode(builder, ['--win', ...process.argv.slice(2), '--publish', 'never'], { cwd: desktop });
