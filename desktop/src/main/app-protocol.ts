import { readdirSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { extname, join, relative } from 'node:path';

export const APP_ORIGIN = 'app://bundle';

export const UUID = '[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}';

const INSTRUCTIONS = `/api/projects/${UUID}/instructions`;

/**
 * Rotas que a interface pode chamar. O que não está aqui é negado. Autorizar um diretório fica de
 * fora de propósito: só o processo principal faz isso, depois do seletor nativo.
 */
const INTERFACE_ROUTES: readonly {
  method: string;
  path: RegExp;
  body?: true;
  /** Consulta o GitHub: só nestas rotas o token da conta acompanha o pedido. */
  github?: true;
}[] = [
  { method: 'GET', path: /^\/api\/system\/status$/ },
  { method: 'GET', path: /^\/api\/authorized-directories$/ },
  { method: 'DELETE', path: new RegExp(`^/api/authorized-directories/${UUID}$`) },
  { method: 'GET', path: new RegExp(`^/api/authorized-directories/${UUID}/candidates$`) },
  {
    method: 'POST',
    path: new RegExp(`^/api/authorized-directories/${UUID}/projects$`),
    body: true,
  },
  { method: 'GET', path: /^\/api\/projects$/ },
  { method: 'DELETE', path: new RegExp(`^/api/projects/${UUID}$`) },
  { method: 'GET', path: new RegExp(`^/api/projects/${UUID}/inventory$`) },
  {
    method: 'GET',
    path: new RegExp(`^/api/projects/${UUID}/git(?:/(?:overview|log|commit|compare|file))?$`),
  },
  { method: 'GET', path: new RegExp(`^/api/projects/${UUID}/history/compare$`) },
  { method: 'GET', path: /^\/api\/timeline(?:\/local\/\d+)?$/ },
  { method: 'GET', path: new RegExp(`^/api/operations/${UUID}/files$`) },
  { method: 'GET', path: new RegExp(`^${INSTRUCTIONS}$`) },
  { method: 'GET', path: new RegExp(`^${INSTRUCTIONS}/[a-z]+$`) },
  { method: 'PUT', path: new RegExp(`^${INSTRUCTIONS}/[a-z]+$`), body: true },
  { method: 'GET', path: new RegExp(`^${INSTRUCTIONS}/[a-z]+/backups(?:/${UUID})?$`) },
  {
    method: 'POST',
    path: new RegExp(`^${INSTRUCTIONS}/[a-z]+/backups/${UUID}/restore$`),
    body: true,
  },
  { method: 'GET', path: new RegExp(`^/api/projects/${UUID}/skills/removed$`) },
  { method: 'POST', path: new RegExp(`^/api/projects/${UUID}/skills/removed/${UUID}$`) },
  { method: 'POST', path: /^\/api\/imports$/, body: true, github: true },
  {
    method: 'POST',
    path: new RegExp(`^/api/imports/${UUID}/prepare$`),
    body: true,
    github: true,
  },
  { method: 'GET', path: new RegExp(`^/api/imports/${UUID}/file$`) },
  { method: 'GET', path: /^\/api\/resources(?:\/(?:details|file|versions))?$/ },
  {
    method: 'POST',
    path: /^\/api\/resources\/(?:create|save|delete-file|copy|remove|restore|header)$/,
    body: true,
  },
  {
    method: 'POST',
    path: /^\/api\/resources\/(?:update|update-check)$/,
    body: true,
    github: true,
  },
  { method: 'PUT', path: /^\/api\/resources\/labels$/, body: true },
  { method: 'GET', path: /^\/api\/skill-sources$/ },
  { method: 'GET', path: /^\/api\/skill-sources\/search$/, github: true },
  { method: 'GET', path: new RegExp(`^/api/projects/${UUID}/github$`) },
  { method: 'GET', path: /^\/api\/github\/(?:repositories|skills)$/, github: true },
  {
    method: 'GET',
    path: /^\/api\/github\/repositories\/[\w.-]+\/[\w.-]+(?:\/(?:pulls|issues|commits|branches|releases|runs|checks))?$/,
    github: true,
  },
  { method: 'POST', path: /^\/api\/skill-sources$/, body: true },
  { method: 'DELETE', path: /^\/api\/skill-sources\/[\w.-]+\/[\w.-]+$/ },
  // mcp/command fica de fora: executar exige a confirmação nativa.
  { method: 'GET', path: /^\/api\/config\/(?:hooks|settings|settings\/versions|mcp)$/ },
  {
    method: 'POST',
    path: /^\/api\/config\/(?:hooks\/(?:save|remove|copy)|settings\/(?:save|list|restore)|mcp\/(?:save|remove|copy))$/,
    body: true,
  },
  // Importar e exportar template ficam de fora: o caminho vem do diálogo nativo.
  { method: 'GET', path: /^\/api\/templates$/ },
  { method: 'POST', path: /^\/api\/templates$/, body: true },
  { method: 'GET', path: new RegExp(`^/api/templates/${UUID}(?:/compare)?$`) },
  { method: 'PUT', path: new RegExp(`^/api/templates/${UUID}$`), body: true },
  { method: 'DELETE', path: new RegExp(`^/api/templates/${UUID}$`) },
  {
    method: 'POST',
    path: new RegExp(`^/api/templates/${UUID}/(?:items|items/remove|apply)$`),
    body: true,
  },
  { method: 'GET', path: /^\/api\/environment(?:\/compare)?$/ },
  { method: 'POST', path: /^\/api\/environment\/copy$/, body: true },
  { method: 'GET', path: /^\/api\/personal-config$/ },
  { method: 'DELETE', path: /^\/api\/personal-config(?:\/write)?$/ },
  { method: 'POST', path: new RegExp(`^/api/changes/${UUID}/apply$`), body: true },
  { method: 'GET', path: /^\/api\/operations$/ },
  { method: 'POST', path: new RegExp(`^/api/operations/${UUID}/undo$`) },
  { method: 'GET', path: new RegExp(`^/api/projects/${UUID}/entries$`) },
];

/** Folga sobre o maior CLAUDE.md editável (512 KB) depois de codificado em JSON. */
const MAX_BODY_BYTES = 2 * 1024 * 1024;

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
  /** Token da conta do GitHub, se houver uma conectada. */
  githubToken?: () => Promise<string | undefined>;
  csp?: string;
}

/** Trata toda requisição a app://. Função pura em relação ao Electron, para ser testável. */
export function createAppProtocolHandler(options: AppProtocolOptions) {
  return async (request: Request): Promise<Response> => {
    const response = await route(request, options);
    const headers = new Headers(response.headers);
    headers.set('Content-Security-Policy', options.csp ?? PRODUCTION_CSP);
    headers.set('X-Content-Type-Options', 'nosniff');
    headers.set('Referrer-Policy', 'no-referrer');
    return new Response(response.body, { status: response.status, headers });
  };
}

async function route(
  request: Request,
  { callApi, assets, githubToken }: AppProtocolOptions,
): Promise<Response> {
  const url = new URL(request.url);
  if (url.protocol !== 'app:' || url.host !== 'bundle') return deny(404);

  const origin = request.headers.get('Origin');
  if (origin !== null && origin !== APP_ORIGIN) return deny(403);

  if (url.pathname === '/api' || url.pathname.startsWith('/api/')) {
    const allowed = INTERFACE_ROUTES.find(
      ({ method, path }) => method === request.method && path.test(url.pathname),
    );
    if (!allowed) return deny(403);
    const init: RequestInit = { method: request.method };
    if (allowed.body) {
      if (request.headers.get('Content-Type') !== 'application/json') return deny(415);
      const body = await readBody(request);
      if (!body) return deny(413);
      init.body = body;
      init.headers = { 'Content-Type': 'application/json' };
    }
    try {
      const token = allowed.github && (await githubToken?.());
      if (token) init.headers = { ...init.headers, 'X-GitHub-Token': token };
      return await callApi(url.pathname + url.search, init);
    } catch {
      return deny(502);
    }
  }
  return request.method === 'GET' ? assets(url) : deny(405);
}

/** Lê o corpo contando os bytes reais; o tamanho declarado não é confiável. */
async function readBody(request: Request): Promise<Uint8Array<ArrayBuffer> | undefined> {
  const chunks: Uint8Array[] = [];
  let size = 0;
  for await (const chunk of request.body ?? []) {
    size += chunk.byteLength;
    if (size > MAX_BODY_BYTES) return undefined;
    chunks.push(chunk);
  }
  const body = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    body.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return body;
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
