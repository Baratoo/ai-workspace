/** Só páginas do GitHub, por HTTPS, sem usuário nem porta. */
export function isGitHubUrl(url: unknown): url is string {
  if (typeof url !== 'string' || !URL.canParse(url)) return false;
  const { protocol, host, username, password } = new URL(url);
  return protocol === 'https:' && host === 'github.com' && username === '' && password === '';
}
