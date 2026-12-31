// Desenvolvimento: Vite com recarga instantânea e Electron, que por sua vez inicia o backend.
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';
import { root, runNode } from './paths.mjs';

if (!existsSync(join(root, 'backend/target/ai-workspace-backend.jar'))) {
  runNode(join(root, 'scripts/mvnw.mjs'), ['-q', '-B', 'package', '-DskipTests']);
}
runNode('build.mjs', [], { cwd: join(root, 'desktop') });

const { createServer } = await import(
  new URL('../frontend/node_modules/vite/dist/node/index.js', import.meta.url).href
);
const server = await createServer({ root: join(root, 'frontend') });
await server.listen();

const electron = createRequire(join(root, 'desktop/package.json'))('electron');
const child = spawn(electron, [join(root, 'desktop')], {
  stdio: 'inherit',
  env: { ...process.env, AIW_DEV_SERVER: 'http://127.0.0.1:5173' },
});
child.on('exit', async (code) => {
  await server.close();
  process.exit(code ?? 0);
});
