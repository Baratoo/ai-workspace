import { expect, it } from 'vitest';
import { isGitHubUrl } from './github-url';

it('aceita só páginas do GitHub', () => {
  expect(isGitHubUrl('https://github.com/dona/repo/tree/abc')).toBe(true);
  for (const url of [
    'http://github.com/x',
    'https://github.com.evil.example/x',
    'https://github.com@evil.example/x',
    'https://user@github.com/x',
    'https://github.com:8443/x',
    'file:///C:/Windows/System32/calc.exe',
    'ms-settings:',
    '',
    null,
  ]) {
    expect(isGitHubUrl(url), String(url)).toBe(false);
  }
});
