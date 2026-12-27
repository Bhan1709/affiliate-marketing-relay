import { mkdirSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { gzipSync } from 'node:zlib';
import { build } from 'esbuild';

const here = dirname(fileURLToPath(import.meta.url));
const outfile = resolve(process.argv[2] || '../backend/target/classes/static/tag.js');
mkdirSync(dirname(outfile), { recursive: true });

await build({
  entryPoints: [resolve(here, 'src/relay.js')],
  outfile,
  bundle: true,
  minify: true,
  format: 'iife',
  target: ['es2017'],
  legalComments: 'none'
});

const raw = readFileSync(outfile);
const gzipped = gzipSync(raw, { level: 9 });
const limit = 10 * 1024;
console.log(`tag.js: ${raw.length} bytes, ${gzipped.length} bytes gzipped (limit ${limit})`);
if (gzipped.length > limit) {
  console.error(`tag.js is too large: ${gzipped.length} gzipped bytes exceeds ${limit}`);
  process.exit(1);
}