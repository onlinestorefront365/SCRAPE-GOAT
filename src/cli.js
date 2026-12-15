#!/usr/bin/env node
'use strict';
const fs = require('fs');
const path = require('path');
const readline = require('readline');
const DISCLAIMER = require('./disclaimer');
const { crawl } = require('./crawler');
const { buildIndex, search, findFiles } = require('./search');

const DEFAULT_DATA = path.join(process.cwd(), 'data', 'crawl.json');

function parseArgs(argv) {
  const pos = [], flags = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a.startsWith('--')) {
      const [k, v] = a.slice(2).split('=');
      if (v !== undefined) flags[k] = v;
      else if (argv[i + 1] && !argv[i + 1].startsWith('--')) flags[k] = argv[++i];
      else flags[k] = true;
    } else pos.push(a);
  }
  return { pos, flags };
}

const load = f => {
  if (!fs.existsSync(f)) { console.error(`No crawl data at ${f}. Run "crawl" first.`); process.exit(1); }
  return JSON.parse(fs.readFileSync(f, 'utf8'));
};
const save = (f, d) => { fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, JSON.stringify(d)); };

async function confirmOwnership(host, flags) {
  if (flags['i-own-this']) return true;
  if (!process.stdin.isTTY) return false;
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  const ans = await new Promise(r => rl.question(`Do you own ${host} (or have written permission to crawl it)? [y/N] `, r));
  rl.close();
  return /^y(es)?$/i.test(ans.trim());
}

const HELP = `own-site-scraper — crawl YOUR OWN site, then search it.

  crawl <url> [--i-own-this] [--max-pages 200] [--depth 5] [--delay 500] [--out file]
  search "<query>"  [--limit 10] [--data file]     full-text, Google-style
                    "exact phrase"   -exclude   word1 word2
  files  <types>    [--data file]                  e.g.  files pdf,docx,zip
  serve  [--port 8080]                             local web UI (localhost only)
`;

(async () => {
  const { pos, flags } = parseArgs(process.argv.slice(2));
  const [cmd, ...rest] = pos;
  const data = flags.data || flags.out || DEFAULT_DATA;
  console.error(DISCLAIMER);

  if (cmd === 'crawl') {
    if (!rest[0]) return console.error(HELP), process.exit(1);
    let url; try { url = new URL(/^https?:\/\//.test(rest[0]) ? rest[0] : 'https://' + rest[0]); } catch { console.error('Invalid URL'); process.exit(1); }
    if (!(await confirmOwnership(url.host, flags))) {
      console.error('Aborted: you must confirm you own the site (pass --i-own-this).'); process.exit(2);
    }
    const result = await crawl(url.href, {
      maxPages: +flags['max-pages'] || 200, maxDepth: +flags.depth || 5,
      delayMs: flags.delay !== undefined ? +flags.delay : 500, onProgress: m => console.error(m),
    });
    save(data, result);
    console.error(`\nDone: ${result.pages.length} pages, ${result.files.length} files -> ${data}`);
  } else if (cmd === 'search') {
    const q = rest.join(' ');
    if (!q) return console.error(HELP), process.exit(1);
    const hits = search(buildIndex(load(data).pages), q, +flags.limit || 10);
    if (!hits.length) return console.log('No results.');
    for (const h of hits) console.log(`${h.title}\n  ${h.url}  (score ${h.score})\n  ${h.snippet.replace(/<\/?mark>/g, '')}\n`);
  } else if (cmd === 'files') {
    const found = findFiles(load(data).files, rest.join(','));
    if (!found.length) return console.log('No matching files.');
    for (const f of found) console.log(`${f.ext.padEnd(6)} ${f.size ? (f.size / 1024).toFixed(1) + ' KB' : '?'}\t${f.url}`);
  } else if (cmd === 'serve') {
    require('./server').start({ port: +flags.port || 8080, data });
  } else {
    console.log(HELP);
  }
})().catch(e => { console.error(e); process.exit(1); });
