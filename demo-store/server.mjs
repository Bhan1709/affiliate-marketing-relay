import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { dirname, extname, join, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = dirname(fileURLToPath(import.meta.url));
const port = Number(process.env.PORT || 4173);
// Where the Relay backend lives for this shop. Unset keeps local development
// on http://localhost:8080; the deployed demo sets it empty so the shop's
// pages use same-origin relative URLs that Caddy proxies to the backend.
const relayOrigin = process.env.RELAY_ORIGIN ?? 'http://localhost:8080';
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8'
};

createServer(async (request, response) => {
  if (request.method !== 'GET' && request.method !== 'HEAD') {
    response.writeHead(405).end();
    return;
  }

  let pathname;
  try {
    pathname = decodeURIComponent(new URL(request.url, 'http://localhost').pathname);
  } catch (invalid) {
    response.writeHead(400).end();
    return;
  }

  const requested = resolve(join(root, pathname));
  if (requested !== root && !requested.startsWith(root + sep)) {
    response.writeHead(403).end();
    return;
  }

  try {
    if (extname(pathname)) {
      await send(response, requested, request.method === 'HEAD');
    } else {
      // Any extension-less path is an app route: serve the single page.
      await send(response, join(root, 'index.html'), request.method === 'HEAD');
    }
  } catch (error) {
    response.writeHead(error && error.code === 'ENOENT' ? 404 : 500).end();
  }
}).listen(port, () => console.log(`Demo shop: http://localhost:${port}`));

async function send(response, filePath, headOnly) {
  let body = await readFile(filePath);
  const type = TYPES[extname(filePath)] || 'application/octet-stream';
  // The pages and scripts carry a __RELAY_ORIGIN__ placeholder so the same
  // files work against a local backend or a relative path behind a proxy.
  if (!headOnly && (extname(filePath) === '.html' || extname(filePath) === '.js')) {
    body = Buffer.from(body.toString('utf8').replaceAll('__RELAY_ORIGIN__', relayOrigin));
  }
  response.writeHead(200, { 'Content-Type': type, 'Cache-Control': 'no-store' });
  response.end(headOnly ? undefined : body);
}