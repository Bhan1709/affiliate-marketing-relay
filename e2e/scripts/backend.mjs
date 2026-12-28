#!/usr/bin/env node
/**
 * Starts the Spring Boot backend for the browser E2E suite and the k6 load
 * job.
 *
 * Playwright's webServer command must be a single shell command, but the
 * Maven wrapper is `./mvnw` on Linux and `mvnw.cmd` on Windows. This script
 * picks the right wrapper and also waits for MySQL to accept connections
 * first, so a slow CI service container cannot kill the boot.
 */
import { spawn } from 'node:child_process';
import net from 'node:net';
import { existsSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const repoRoot = resolve(here, '..', '..');
const backendDir = resolve(repoRoot, 'backend');

const dbHost = process.env.RELAY_DB_HOST || '127.0.0.1';
const dbPort = Number(process.env.RELAY_DB_PORT || 3306);

function waitForPort(host, port, timeoutMs) {
  const deadline = Date.now() + timeoutMs;
  return new Promise((resolvePromise, rejectPromise) => {
    function attempt() {
      const socket = net.connect({ host, port });
      socket.once('connect', () => {
        socket.destroy();
        resolvePromise();
      });
      socket.once('error', () => {
        socket.destroy();
        if (Date.now() > deadline) {
          rejectPromise(new Error(
            `MySQL at ${host}:${port} never accepted a connection within ${timeoutMs} ms. ` +
            'Locally, start it with: docker compose -f infra/docker-compose.yaml up -d'));
        } else {
          setTimeout(attempt, 500);
        }
      });
    }
    attempt();
  });
}

if (!existsSync(resolve(backendDir, 'target')) && !existsSync(resolve(repoRoot, 'tag', 'node_modules'))) {
  console.error(
    'The backend build bundles tag/src through tag/build.mjs, which needs ' +
    'tag/node_modules. Run: npm ci --prefix tag');
  process.exit(1);
}

const isWindows = process.platform === 'win32';
const command = isWindows ? 'mvnw.cmd' : './mvnw';
const args = [
  'spring-boot:run',
  // The local profile logs every SQL statement at DEBUG; keep the test output readable.
  '-Dspring-boot.run.arguments=--logging.level.org.springframework.jdbc.core=INFO'
];

try {
  await waitForPort(dbHost, dbPort, 90_000);
} catch (error) {
  console.error(error.message);
  process.exit(1);
}
console.log(`MySQL is up at ${dbHost}:${dbPort}; starting Spring Boot from ${backendDir}`);

const child = spawn(command, args, { cwd: backendDir, stdio: 'inherit', shell: isWindows });

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => {
    child.kill(signal);
    process.exit(signal === 'SIGINT' ? 130 : 143);
  });
}

child.on('exit', (code, signal) => {
  if (signal) process.exit(1);
  process.exit(code ?? 1);
});
