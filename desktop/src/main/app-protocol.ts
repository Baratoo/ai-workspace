import { readdirSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { extname, join, relative } from 'node:path';

export const APP_ORIGIN = 'app://bundle';

const UUID = '[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}';

/**
 * Rotas que a interface pode chamar. O que não está aqui é negado. Autorizar um diretório fica de
 * fora de propósito: só o processo principal faz isso, depois do seletor nativo.
 */
const INTERFACE_ROUTES: readonly { method: string; path: RegExp }[] = [
  { method: 'GET', path: /^\/api\/system\/status$/ },
  { method: 'GET', path: /^\/api\/authorized-directories$/ },
  { method: 'DELETE', path: new RegExp(`^/api/authorized-directories/${UUID}$`) },
  { method: 'GET', path: new RegExp(`^/api/authorized-directories/${UUID}/entries$`) },
];

const MIME_TYPES: Record<string, string> = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
};

const PRODUCTION_CSP = [
  "default-src 'none'",
  "script-src 'self'",
  "style-src 'self'",
  "font-src 'self'",
  "img-src 'self' data:",
  "connect-src 'self'",
  "base-uri 'none'",
  "form-action 'none'",
  "frame-ancestors 'none'",
].join('; ');

type Fetcher = (pathAndQuery: string, init: RequestInit) => Promise<Response>;
type AssetSource = (url: URL) => Promise<Response>;

export interface AppProtocolOptions {
  callApi: Fetcher;
  assets: AssetSource;
  csp?: string;
}

/** Trata toda requisição a app://. Função pura em relação ao Electron, para ser testável. */
export function createAppProtocolHandler({ callApi, assets, csp }: AppProtocolOptions) {
  return async (request: Request): Promise<Response> => {
    const response = await route(request, callApi, assets);
    const headers = new Headers(response.headers);
    headers.set('Content-Security-Policy', csp ?? PRODUCTION_CSP);
    headers.set('X-Content-Type-Options', 'nosniff');
    headers.set('Referrer-Policy', 'no-referrer');
    return new Response(response.body, { status: response.status, headers });
  };
}

async function route(request: Request, callApi: Fetcher, assets: AssetSource): Promise<Response> {
  const url = new URL(request.url);
  if (url.protocol !== 'app:' || url.host !== 'bundle') return deny(404);

  const origin = request.headers.get('Origin');
  if (origin !== null && origin !== APP_ORIGIN) return deny(403);

  if (url.pathname === '/api' || url.pathname.startsWith('/api/')) {
    const allowed = INTERFACE_ROUTES.some(
      ({ method, path }) => method === request.method && path.test(url.pathname),
    );
    if (!allowed) return deny(403);
    try {
      return await callApi(url.pathname + url.search, { method: request.method });
    } catch {
      return deny(502);
    }
  }
  return request.method === 'GET' ? assets(url) : deny(405);
}

/**
 * Serve somente os arquivos existentes no pacote quando o aplicativo abriu. A busca é por
 * igualdade exata em um índice; o texto da URL nunca vira caminho de disco.
 */
export function bundledAssets(directory: string): AssetSource {
  const index = new Map<string, string>();
  for (const entry of readdirSync(directory, { recursive: true, withFileTypes: true })) {
    if (!entry.isFile()) continue;
    const file = join(entry.parentPath, entry.name);
    index.set(`/${relative(directory, file).replaceAll('\\', '/')}`, file);
  }
  return async (url) => {
    const file = index.get(url.pathname === '/' ? '/index.html' : url.pathname);
    if (!file) return deny(404);
    const type = MIME_TYPES[extname(file)] ?? 'application/octet-stream';
    return new Response(new Uint8Array(await readFile(file)), {
      headers: { 'Content-Type': type },
    });
  };
}

function deny(status: number): Response {
  return new Response(null, { status });
}
