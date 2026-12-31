// Executa o Maven Wrapper com o JDK do projeto.
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { join } from 'node:path';
import { isWindows, jdk, root } from './paths.mjs';

const env = { ...process.env };
if (existsSync(jdk)) env.JAVA_HOME = jdk;

const args = process.argv.slice(2);
const cwd = join(root, 'backend');
const result = isWindows
  ? spawnSync('cmd.exe', ['/d', '/c', '.\\mvnw.cmd', ...args], { stdio: 'inherit', cwd, env })
  : spawnSync('./mvnw', args, { stdio: 'inherit', cwd, env });
process.exit(result.status ?? 1);
