// BBOT GUI - Node.js version. No dependencies.
// Run: node server.js   then open http://127.0.0.1:8787
// BBOT must be installed on THIS machine (pip install bbot).
// Binds to localhost only: anyone who can reach this port can run scans.
const http = require('http');
const { spawn, spawnSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const PORT = 8787;
// Default localhost only. Set HOST=0.0.0.0 only on a network you trust,
// e.g. BBOT on a computer and the native app on your phone reaching it —
// anyone who can reach this port can run scans.
const HOST = process.env.HOST || '127.0.0.1';
// Required whenever HOST isn't localhost: anyone who can reach this port
// without it could run scans from your machine. Generate one yourself,
// e.g.: node -e "console.log(require('crypto').randomBytes(24).toString('hex'))"
const TOKEN = process.env.BBOT_TOKEN || '';
if (HOST !== '127.0.0.1' && HOST !== 'localhost' && !TOKEN) {
  console.error('Refusing to bind to ' + HOST + ' without BBOT_TOKEN set. See README.md.');
  process.exit(1);
}
const csv = s => String(s || '').split(',').map(x => x.trim()).filter(Boolean);
const safe = s => /^[A-Za-z0-9._:\/-]+$/.test(s);
let current = null;

const pageFile = ['bbot_gui.html', 'index.html'].map(f => path.join(__dirname, f)).find(f => fs.existsSync(f));
const page = fs.readFileSync(pageFile, 'utf8')
  .replace('<button onclick="build()">Build command</button>',
           '<button onclick="build()">Build command</button><button onclick="run()">Start scan</button><button onclick="stop()">Stop</button>')
  .replace('</script>', `
async function run(){
  build();
  const body={targets:csv($('targets').value),modules:csv($('modules').value),presets:csv($('presets').value),scan:$('scan').value.trim()};
  const r=await fetch('/scan',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
  const reader=r.body.getReader(),dec=new TextDecoder();$('out').textContent='';
  while(true){const{done,value}=await reader.read();if(done)break;$('out').textContent+=dec.decode(value);window.scrollTo(0,document.body.scrollHeight)}
}
async function stop(){await fetch('/stop',{method:'POST'})}
</script>`);

http.createServer((req, res) => {
  // The native app page loads from file://android_asset, so its fetch to this
  // server is cross-origin; without CORS the WebView blocks Start/Stop.
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
  if (req.method === 'OPTIONS') { res.writeHead(204); return res.end(); }
  if (TOKEN && req.url !== '/' && req.headers['x-bbot-token'] !== TOKEN) {
    res.writeHead(401); return res.end('missing or wrong token');
  }
  if (req.method === 'GET' && req.url === '/') {
    res.writeHead(200, {'Content-Type': 'text/html'}); return res.end(page);
  }
  if (req.method === 'POST' && req.url === '/stop') {
    if (current) current.kill('SIGTERM');
    res.writeHead(200); return res.end('stopping');
  }
  if (req.method === 'POST' && req.url === '/scan') {
    let data = '';
    req.on('data', c => data += c);
    req.on('end', () => {
      let b; try { b = JSON.parse(data); } catch { res.writeHead(400); return res.end('bad json'); }
      const targets = b.targets || [], modules = b.modules || [], presets = b.presets || [], scan = String(b.scan || '');
      res.writeHead(200, {'Content-Type': 'text/plain'});
      const bad = [...targets, ...modules, ...presets, scan].filter(x => x && !safe(x));
      if (!targets.length) return res.end('Enter at least one target.\n');
      if (bad.length) return res.end('Rejected unsafe input: ' + bad.join(', ') + '\n');
      if (modules.includes('httpx')) return res.end('httpx is not a BBOT 3.1 module — use http.\n');
      if (modules.includes('subdomain-enum')) return res.end('subdomain-enum is a preset, not a module.\n');
      if (current) return res.end('A scan is already running.\n');

      const ver = spawnSync('bbot', ['--version'], {encoding: 'utf8', timeout: 30000});
      if (ver.error) return res.end('bbot not found on this machine. Install it: pip install bbot\n');
      const version = (ver.stdout || ver.stderr || '').trim();
      res.write('BBOT version: ' + version + '\n');
      if (!version.includes('3.1')) res.write('Warning: defaults target BBOT 3.1; installed version differs.\n');
      const list = spawnSync('bbot', ['-l'], {encoding: 'utf8', timeout: 60000});
      const available = (list.stdout || '') + (list.stderr || '');
      const missing = modules.filter(m => !available.includes(m));
      if (missing.length) return res.end('Modules not found: ' + missing.join(', ') + '\n');
      res.write('Module check passed: ' + (modules.join(', ') || '(none)') + '\n');

      const args = ['-t', ...targets];
      if (presets.length) args.push('-p', ...presets);
      if (modules.length) args.push('-m', ...modules);
      if (scan) args.push('-n', scan, '-om', 'json');
      res.write('$ bbot ' + args.join(' ') + '\n');
      current = spawn('bbot', args); // no shell: args cannot inject commands
      current.stdout.on('data', d => res.write(d));
      current.stderr.on('data', d => res.write(d));
      current.on('close', code => {
        current = null;
        res.end('\nExit code: ' + code + (scan ? '\nResults: ~/.bbot/scans/' + scan + '/' : '') + '\n');
      });
    });
    return;
  }
  res.writeHead(404); res.end('not found');
}).listen(PORT, HOST, () => console.log('BBOT GUI: http://' + HOST + ':' + PORT));
