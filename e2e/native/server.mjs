// Stands in for GitHub and for our own server, so that the pictures can show an update, a message, and a
// connection that is lost.
// Usage: node server.mjs <key> <certificate> <folder with releases.json, notices.json and mode>
// Everything else is passed on to the real server, unless the mode says otherwise:
// "off" answers nobody, "down" is an error of our server, "slow" lets it take 12 seconds.
import { readFileSync } from 'node:fs';
import { createServer, request } from 'node:https';
import { join } from 'node:path';

const [key, cert, folder] = process.argv.slice(2);
const own = [
  ['api.github.com', '/repos/', 'releases.json'],
  ['cdnd.ehsanjs.ir', '/api/notices', 'notices.json'],
];

createServer({ key: readFileSync(key), cert: readFileSync(cert) }, async (req, res) => {
  const host = (req.headers.host ?? '').split(':')[0];
  const mode = readFileSync(join(folder, 'mode'), 'utf8').trim();
  if (mode === 'off') return req.socket.destroy();
  const file = own.find(([name, path]) => host === name && req.url.startsWith(path))?.[2];
  console.log(`${req.method} ${host}${file ? ` ${file}` : ''}`);
  if (file) {
    // Read each time: the script changes them while the apps run.
    res.writeHead(200, { 'content-type': 'application/json; charset=utf-8' });
    res.end(readFileSync(join(folder, file)));
    return;
  }
  if (host === 'cdnd.ehsanjs.ir') {
    if (mode === 'down') return res.writeHead(503).end();
    if (mode === 'slow') await new Promise((resolve) => setTimeout(resolve, 12_000));
  }
  const real = request({ host, path: req.url, method: req.method, headers: req.headers }, (answer) => {
    res.writeHead(answer.statusCode ?? 502, answer.headers);
    answer.pipe(res);
  });
  real.on('error', () => res.writeHead(502).end());
  req.pipe(real);
}).listen(443);
