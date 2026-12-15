'use strict';
const http = require('http');
const assert = require('assert');
const { crawl } = require('../src/crawler');
const { buildIndex, search, findFiles } = require('../src/search');

const pages = {
  '/': '<title>Home</title><a href="/about">About</a><a href="/files/report.pdf">r</a><a href="https://other.example/x">ext</a><a href="/private/secret">s</a>',
  '/about': '<title>About us</title><p>Our annual report covers the free trial &amp; pricing.</p><a href="/files/notes.docx">n</a><script>var hidden="zzz"</script>',
  '/private/secret': '<title>Secret</title>should not be crawled',
};
const srv = http.createServer((req, res) => {
  if (req.url === '/robots.txt') return res.end('User-agent: *\nDisallow: /private\n');
  if (req.url.startsWith('/files/')) { res.writeHead(200, { 'Content-Type': 'application/octet-stream', 'Content-Length': 1234 }); return res.end(req.method === 'HEAD' ? undefined : 'x'); }
  if (pages[req.url]) { res.writeHead(200, { 'Content-Type': 'text/html' }); return res.end(pages[req.url]); }
  res.writeHead(404).end();
});
srv.listen(0, '127.0.0.1', async () => {
  try {
    const r = await crawl(`http://127.0.0.1:${srv.address().port}/`, { delayMs: 0 });
    assert.deepStrictEqual(r.pages.map(p => p.title).sort(), ['About us', 'Home']);
    assert(!r.pages.some(p => p.url.includes('private')), 'robots.txt respected');
    assert(!r.pages.some(p => p.text.includes('zzz')), 'scripts stripped');
    assert.deepStrictEqual(r.files.map(f => f.ext).sort(), ['docx', 'pdf']);
    assert.strictEqual(r.files[0].size, 1234);
    assert.strictEqual(findFiles(r.files, '.PDF').length, 1);
    const idx = buildIndex(r.pages);
    assert.strictEqual(search(idx, 'annual report')[0].title, 'About us');
    assert.strictEqual(search(idx, '"free trial"').length, 1);
    assert.deepStrictEqual(search(idx, 'about -annual').map(h => h.title), ['Home']); // About page excluded
    assert(search(idx, 'pricing')[0].snippet.includes('<mark>pricing</mark>'));
    console.log('all tests passed');
  } catch (e) { console.error(e); process.exitCode = 1; } finally { srv.close(); }
});
