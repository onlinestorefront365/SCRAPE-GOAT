'use strict';
// Local web UI. Binds to 127.0.0.1 only — it is a personal tool, not a service.
const http = require('http');
const fs = require('fs');
const path = require('path');
const { crawl } = require('./crawler');
const { buildIndex, search, findFiles } = require('./search');

function start({ port = 8080, data }) {
  let state = null, index = null, job = null;
  const setState = s => { state = s; index = buildIndex(s.pages); };
  if (fs.existsSync(data)) { try { setState(JSON.parse(fs.readFileSync(data, 'utf8'))); } catch {} }

  const json = (res, code, obj) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(obj)); };
  const body = req => new Promise(r => { let b = ''; req.on('data', c => { b += c; if (b.length > 1e5) req.destroy(); }); req.on('end', () => { try { r(JSON.parse(b || '{}')); } catch { r({}); } }); });

  const srv = http.createServer(async (req, res) => {
    const u = new URL(req.url, 'http://x');
    if (req.method === 'GET' && u.pathname === '/') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      return res.end(fs.readFileSync(path.join(__dirname, '..', 'public', 'index.html')));
    }
    if (u.pathname === '/api/status') return json(res, 200, { job, site: state && { startUrl: state.startUrl, crawledAt: state.crawledAt, pages: state.pages.length, files: state.files.length } });
    if (u.pathname === '/api/search') return json(res, 200, index ? search(index, u.searchParams.get('q') || '', 20) : []);
    if (u.pathname === '/api/files') return json(res, 200, state ? findFiles(state.files, u.searchParams.get('types') || '') : []);
    if (req.method === 'POST' && u.pathname === '/api/crawl') {
      const b = await body(req);
      if (b.confirm !== true) return json(res, 400, { error: 'You must confirm you own this site or have permission to crawl it.' });
      if (job?.running) return json(res, 409, { error: 'A crawl is already running.' });
      let url; try { url = new URL(b.url); if (!/^https?:$/.test(url.protocol)) throw 0; } catch { return json(res, 400, { error: 'Enter a valid http(s) URL.' }); }
      job = { running: true, log: [] };
      crawl(url.href, { maxPages: Math.min(+b.maxPages || 100, 1000), onProgress: m => { job.log.push(m); if (job.log.length > 50) job.log.shift(); } })
        .then(r => { setState(r); fs.mkdirSync(path.dirname(data), { recursive: true }); fs.writeFileSync(data, JSON.stringify(r)); job.running = false; })
        .catch(e => { job.running = false; job.error = e.message; });
      return json(res, 202, { started: true });
    }
    json(res, 404, { error: 'not found' });
  });
  srv.listen(port, '127.0.0.1', () => console.error(`Web UI: http://127.0.0.1:${port}`));
  return srv;
}
module.exports = { start };
