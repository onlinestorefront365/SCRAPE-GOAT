'use strict';
// Polite same-site crawler. Only follows links on the starting host,
// obeys robots.txt, rate-limits itself, and identifies itself honestly.

const UA = 'own-site-scraper/1.0 (owner-run crawler)';
const FILE_EXT = /\.([a-z0-9]{2,5})$/i;
const HTML_EXT = new Set(['html', 'htm', 'php', 'asp', 'aspx', 'jsp', 'shtml']);

const ENT = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' };
const decode = s => s.replace(/&(#x?[0-9a-f]+|[a-z]+);/gi, (m, e) => {
  if (e[0] === '#') {
    const n = e[1].toLowerCase() === 'x' ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10);
    return Number.isFinite(n) && n < 0x110000 ? String.fromCodePoint(n) : m;
  }
  return ENT[e.toLowerCase()] ?? m;
});

function htmlToText(html) {
  return decode(
    html.replace(/<(script|style|noscript|template|svg)[\s\S]*?<\/\1>/gi, ' ')
        .replace(/<!--[\s\S]*?-->/g, ' ')
        .replace(/<[^>]+>/g, ' ')
  ).replace(/\s+/g, ' ').trim();
}

function extractLinks(html, base) {
  const out = new Set();
  const re = /<(?:a|link|iframe|embed|source|img)\b[^>]*?\b(?:href|src)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/gi;
  let m;
  while ((m = re.exec(html))) {
    const raw = decode((m[1] ?? m[2] ?? m[3] ?? '').trim());
    if (!raw || /^(mailto|tel|javascript|data):/i.test(raw)) continue;
    try { const u = new URL(raw, base); u.hash = ''; if (/^https?:$/.test(u.protocol)) out.add(u.href); } catch {}
  }
  return [...out];
}

function parseRobots(txt) {
  const rules = []; let applies = false, delay = 0;
  for (const line of txt.split(/\r?\n/)) {
    const [k, ...v] = line.replace(/#.*/, '').split(':');
    if (!v.length) continue;
    const key = k.trim().toLowerCase(), val = v.join(':').trim();
    if (key === 'user-agent') applies = val === '*' || /own-site-scraper/i.test(val);
    else if (applies && key === 'disallow' && val) rules.push(val);
    else if (applies && key === 'crawl-delay') delay = Math.max(delay, Number(val) || 0);
  }
  return { allowed: p => !rules.some(r => p.startsWith(r.replace(/\*.*$/, '').replace(/\$$/, ''))), delay };
}

const sleep = ms => new Promise(r => setTimeout(r, ms));

/**
 * crawl(startUrl, opts) -> { pages: [{url,title,text,status}], files: [{url,ext,type,size,foundOn}] }
 * opts: maxPages, maxDepth, delayMs, onProgress(msg), signal
 */
async function crawl(startUrl, opts = {}) {
  const { maxPages = 200, maxDepth = 5, delayMs = 500, onProgress = () => {}, signal } = opts;
  const start = new URL(startUrl);
  const robots = await fetch(new URL('/robots.txt', start), { headers: { 'User-Agent': UA } })
    .then(r => (r.ok ? r.text() : '')).catch(() => '').then(parseRobots);
  const wait = Math.max(delayMs, robots.delay * 1000);

  const seen = new Set([start.href]);
  const queue = [[start.href, 0]];
  const pages = [], files = new Map();

  while (queue.length && pages.length < maxPages && !signal?.aborted) {
    const [url, depth] = queue.shift();
    const u = new URL(url);
    if (!robots.allowed(u.pathname)) { onProgress(`skip (robots.txt): ${url}`); continue; }

    const ext = (u.pathname.match(FILE_EXT) || [])[1]?.toLowerCase();
    if (ext && !HTML_EXT.has(ext)) { // a file: record it, don't download it
      await recordFile(files, url, ext, 'link');
      continue;
    }
    let res;
    try { res = await fetch(url, { headers: { 'User-Agent': UA, Accept: 'text/html,*/*;q=0.5' }, redirect: 'follow', signal }); }
    catch (e) { onProgress(`error: ${url} (${e.message})`); continue; }
    const ctype = (res.headers.get('content-type') || '').split(';')[0].trim().toLowerCase();
    if (new URL(res.url).host !== start.host) { await res.body?.cancel(); continue; }

    if (!/html|xml/.test(ctype)) { // non-HTML without a telling extension
      await res.body?.cancel();
      const e2 = ext || ctype.split('/').pop().split('+')[0];
      if (res.ok) files.set(url, { url, ext: e2, type: ctype, size: Number(res.headers.get('content-length')) || null });
      continue;
    }
    const html = await res.text();
    const title = decode((html.match(/<title[^>]*>([\s\S]*?)<\/title>/i) || [, ''])[1]).replace(/\s+/g, ' ').trim();
    pages.push({ url: res.url, title: title || res.url, text: htmlToText(html), status: res.status });
    onProgress(`[${pages.length}/${maxPages}] ${url}`);

    for (const link of extractLinks(html, res.url)) {
      const lu = new URL(link);
      if (lu.host !== start.host) continue; // never leave the site you started on
      const lext = (lu.pathname.match(FILE_EXT) || [])[1]?.toLowerCase();
      if (lext && !HTML_EXT.has(lext)) { await recordFile(files, link, lext, url); continue; }
      if (!seen.has(link) && depth < maxDepth) { seen.add(link); queue.push([link, depth + 1]); }
    }
    if (queue.length) await sleep(wait);
  }
  return { startUrl: start.href, crawledAt: new Date().toISOString(), pages, files: [...files.values()] };
}

async function recordFile(files, url, ext, foundOn) {
  if (files.has(url)) return;
  let size = null, type = null;
  try { // HEAD only — files themselves are never downloaded
    const r = await fetch(url, { method: 'HEAD', headers: { 'User-Agent': UA } });
    size = Number(r.headers.get('content-length')) || null;
    type = (r.headers.get('content-type') || '').split(';')[0] || null;
  } catch {}
  files.set(url, { url, ext, type, size, foundOn });
}

module.exports = { crawl, htmlToText, extractLinks, UA };
