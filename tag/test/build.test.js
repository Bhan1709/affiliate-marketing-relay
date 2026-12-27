import { execFileSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { gzipSync } from 'node:zlib';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';

const LIMIT = 10 * 1024;
const buildScript = fileURLToPath(new URL('../build.mjs', import.meta.url));
const tagRoot = fileURLToPath(new URL('..', import.meta.url));
let dir;
let outfile;
let output;
let raw;

beforeAll(() => {
  dir = mkdtempSync(join(tmpdir(), 'relay-tag-build-'));
  outfile = join(dir, 'tag.js');
  output = execFileSync(process.execPath, [buildScript, outfile], {
    cwd: tagRoot,
    encoding: 'utf8'
  });
  raw = readFileSync(outfile);
});

afterAll(() => {
  rmSync(dir, { recursive: true, force: true });
});

describe('tag bundle', () => {
  it('stays under the 10 KiB gzip budget', () => {
    const gzipped = gzipSync(raw, { level: 9 });
    expect(raw.length).toBeGreaterThan(0);
    expect(gzipped.length).toBeLessThanOrEqual(LIMIT);
    expect(output).toContain(`tag.js: ${raw.length} bytes, ${gzipped.length} bytes gzipped`);
  });

  it('contains no HTML injection or dynamic code sinks', () => {
    const code = raw.toString('utf8');
    expect(code).not.toMatch(/innerHTML|outerHTML|insertAdjacentHTML|document\.write|\beval\(|new Function/);
  });
});