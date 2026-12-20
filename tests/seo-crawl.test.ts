import { execFile } from 'node:child_process';
import { cpSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { describe, expect, it } from 'vitest';

const { maxPages } = createRequire(import.meta.url)('../scripts/lib/crawl.js');

describe('how much of the catalogue a web build reads', () => {
  it('reads everything only for production', () => {
    expect(maxPages({ VERCEL_ENV: 'production' })).toBe(300);
    expect(maxPages({})).toBe(300);
    expect(maxPages({ VERCEL_ENV: 'preview' })).toBe(2);
    expect(maxPages({ VERCEL_ENV: 'preview', SEO_MAX_PAGES: '5' })).toBe(5);
  });

  it('never has two catalogue requests in flight', async () => {
    let open = 0;
    let most = 0;
    const asked: string[] = [];
    const server = createServer((req, res) => {
      most = Math.max(most, ++open);
      asked.push(req.url!);
      const [, kind, , , , , page] = req.url!.split('/');
      setTimeout(() => {
        open--;
        res.setHeader('Content-Type', 'application/json');
        res.end(JSON.stringify([{ id: Number(page) + 1, title: `${kind} ${page}`, type: kind }]));
      }, 30);
    });
    await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
    const root = mkdtempSync(join(tmpdir(), 'vispar-seo-'));
    try {
      cpSync('scripts', join(root, 'scripts'), { recursive: true });
      mkdirSync(join(root, 'dist'));
      writeFileSync(join(root, 'dist/index.html'), '<html><head><title>x</title></head><body><div id="root"></div></body></html>');
      const base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
      const { stdout } = await promisify(execFile)(process.execPath, [join(root, 'scripts/prerender-seo.js')], {
        env: { ...process.env, SEO_API_BASE: base, VERCEL_ENV: 'preview', SEO_MAX_PAGES: '' },
      });
      expect(stdout).toContain('2 movies, 2 series prerendered');
      expect(asked).toHaveLength(5);
      expect(most).toBe(1);
    } finally {
      server.close();
      rmSync(root, { recursive: true, force: true });
    }
  }, 20_000);
});
