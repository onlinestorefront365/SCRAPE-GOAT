'use strict';
// Google-style full-text search over crawled pages: BM25 ranking,
// "exact phrases", -excluded words, highlighted snippets.

const tok = s => (s.toLowerCase().match(/[\p{L}\p{N}]+/gu) || []);

function parseQuery(q) {
  const phrases = [], exclude = [], terms = [];
  q = q.replace(/"([^"]+)"/g, (_, p) => { phrases.push(p.toLowerCase().trim()); return ' '; });
  for (const w of q.split(/\s+/).filter(Boolean)) {
    if (w.startsWith('-') && w.length > 1) exclude.push(...tok(w.slice(1)));
    else terms.push(...tok(w));
  }
  for (const p of phrases) terms.push(...tok(p));
  return { phrases, exclude, terms };
}

function buildIndex(pages) {
  const docs = pages.map(p => {
    const words = tok(p.title + ' ' + p.text), tf = new Map();
    for (const w of words) tf.set(w, (tf.get(w) || 0) + 1);
    return { ...p, len: words.length, tf, titleSet: new Set(tok(p.title)) };
  });
  const df = new Map();
  for (const d of docs) for (const w of d.tf.keys()) df.set(w, (df.get(w) || 0) + 1);
  const avg = docs.reduce((a, d) => a + d.len, 0) / (docs.length || 1);
  return { docs, df, avg };
}

function snippet(text, terms, n = 200) {
  const lower = text.toLowerCase();
  let at = -1;
  for (const t of terms) { const i = lower.indexOf(t); if (i >= 0 && (at < 0 || i < at)) at = i; }
  const s = Math.max(0, (at < 0 ? 0 : at) - 60);
  let out = text.slice(s, s + n);
  // mark with control chars first, then escape, so a term like "amp" can't corrupt "&amp;"
  for (const t of new Set(terms)) out = out.replace(new RegExp('(' + t.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + ')', 'gi'), '\u0001$1\u0002');
  out = out.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/\u0001/g, '<mark>').replace(/\u0002/g, '</mark>');
  return (s > 0 ? '…' : '') + out + (s + n < text.length ? '…' : '');
}

function search(index, query, limit = 10) {
  const { phrases, exclude, terms } = parseQuery(query);
  if (!terms.length) return [];
  const N = index.docs.length, k1 = 1.5, b = 0.75, hits = [];
  for (const d of index.docs) {
    if (exclude.some(w => d.tf.has(w))) continue;
    const hay = (d.title + ' ' + d.text).toLowerCase();
    if (phrases.some(p => !hay.includes(p))) continue;
    let score = 0, matched = 0;
    for (const t of new Set(terms)) {
      const f = d.tf.get(t); if (!f) continue;
      matched++;
      const idf = Math.log(1 + (N - index.df.get(t) + 0.5) / (index.df.get(t) + 0.5));
      score += idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * d.len / index.avg));
      if (d.titleSet.has(t)) score += idf; // title boost
    }
    if (!matched) continue;
    hits.push({ url: d.url, title: d.title, score: +score.toFixed(3), snippet: snippet(d.text, terms) });
  }
  return hits.sort((a, b) => b.score - a.score).slice(0, limit);
}

function findFiles(files, types) {
  const want = new Set(String(types).toLowerCase().split(/[,\s]+/).map(s => s.replace(/^\./, '')).filter(Boolean));
  return files.filter(f => !want.size || want.has(f.ext));
}

module.exports = { buildIndex, search, findFiles };
