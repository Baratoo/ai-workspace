// Instala o JDK 25 em .tools/, sem tocar em PATH, JAVA_HOME ou outros JDKs do computador.
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readdirSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { exe, isWindows, jdk, root, run } from './paths.mjs';

const URL =
  'https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_windows_hotspot_25.0.5.1_2.zip';
const SHA256 = '849d380ab0a64d9098e7d3a2de28beb73841c3b255c8284f019ccd8748c5eb5b';

if (existsSync(join(jdk, 'bin', exe('java')))) {
  console.log('JDK 25 já está em .tools/jdk-25');
  process.exit(0);
}
if (!isWindows) {
  console.error('Instalação automática só no Windows. Extraia um JDK 25 em .tools/jdk-25.');
  process.exit(1);
}

console.log('Baixando Temurin 25 (cerca de 141 MB)...');
const response = await fetch(URL);
if (!response.ok) throw new Error(`Download falhou: HTTP ${response.status}`);
const content = Buffer.from(await response.arrayBuffer());
if (createHash('sha256').update(content).digest('hex') !== SHA256) {
  throw new Error('SHA-256 não confere; o arquivo foi descartado.');
}

const staging = join(root, '.tools/jdk-staging');
rmSync(staging, { recursive: true, force: true });
mkdirSync(staging, { recursive: true });
writeFileSync(join(staging, 'jdk.zip'), content);
// O tar do próprio Windows lê zip.
run(join(process.env.SystemRoot, 'System32/tar.exe'), ['-xf', 'jdk.zip'], { cwd: staging });
const extracted = readdirSync(staging).find((name) => name.startsWith('jdk-'));
renameSync(join(staging, extracted), jdk);
rmSync(staging, { recursive: true, force: true });
console.log('JDK 25 instalado em .tools/jdk-25');
