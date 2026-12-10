// A local stand-in for the Sheet, for the emulator test (the emulator reaches this computer at 10.0.2.2):
// the REAL apps-script/Code.gs running on in-memory Sheets, answering the way Apps Script does
// (POST -> 302 redirect -> GET the result), so the app's redirect handling is exercised too.
// Debug: GET /debug/sheet (every tab as JSON), POST /debug/reset, POST /debug/password {email, password},
// POST /debug/cell {tab, id, column, value}, POST /debug/row {tab, values}.
// Run: node apps-script/test/server.js [port]
'use strict';
const http = require('node:http');
const crypto = require('node:crypto');
const { makeEnv } = require('./fakes.js');

const PORT = +(process.argv[2] || 8080);
let env = makeEnv();
const results = new Map();
const calls = [];

function send(res, code, obj) {
  const body = typeof obj === 'string' ? obj : JSON.stringify(obj);
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(body);
}

function readBody(req) {
  return new Promise(resolve => { let b = ''; req.on('data', c => (b += c)); req.on('end', () => resolve(b)); });
}

const plain = v => (v instanceof Date ? v.toISOString() : v);

function dump() {
  const out = { tabs: {}, order: env.ss.getSheets().map(s => s.getName()), formulas: {} };
  for (const s of env.ss.getSheets()) {
    const rows = s.rows();
    const h = rows[0] || [];
    out.tabs[s.getName()] = rows.slice(1).map(r => Object.fromEntries(h.map((k, i) => [k, plain(r[i] === undefined ? '' : r[i])])));
    if (Object.keys(s.formulas).length) out.formulas[s.getName()] = s.formulas;
  }
  out.calls = calls.slice(-200);
  return out;
}

const ist = s => { const [y, m, d] = s.split('-').map(Number); return new Date(Date.UTC(y, m - 1, d) - 330 * 60000); };

const server = http.createServer(async (req, res) => {
  const body = await readBody(req);
  const url = new URL(req.url, `http://${req.headers.host}`);
  try {
    if (url.pathname === '/exec' && req.method === 'POST') {
      const parsed = JSON.parse(body || '{}');
      calls.push({ action: parsed.action, email: parsed.email, ops: (parsed.ops || []).length });
      const out = env.post(parsed);
      const id = crypto.randomUUID();
      results.set(id, out);
      res.writeHead(302, { Location: `http://${req.headers.host}/echo/${id}` });
      return res.end();
    }
    if (url.pathname === '/exec' && req.method === 'GET') return send(res, 200, env.ctx.doGet().s);
    const em = url.pathname.match(/^\/echo\/(.+)$/);
    if (em && results.has(em[1])) { const r = results.get(em[1]); results.delete(em[1]); return send(res, 200, r); }
    if (url.pathname === '/debug/sheet') return send(res, 200, dump());
    if (url.pathname === '/debug/reset' && req.method === 'POST') { env = makeEnv(); results.clear(); calls.length = 0; return send(res, 200, { ok: true }); }
    const b = body ? JSON.parse(body) : {};
    if (url.pathname === '/debug/password' && req.method === 'POST') {
      const people = env.ss.getSheetByName('People');
      const rows = people.rows();
      const i = rows.findIndex((r, k) => k > 0 && String(r[0]).toLowerCase() === String(b.email).toLowerCase());
      if (i < 1) return send(res, 404, { ok: false, error: 'no such person' });
      people.put(i + 1, 2, b.password);
      return send(res, 200, { ok: true });
    }
    if (url.pathname === '/debug/cell' && req.method === 'POST') {
      const s = env.ss.getSheetByName(b.tab);
      const rows = s.rows();
      const col = rows[0].indexOf(b.column);
      const r = rows.findIndex((row, k) => k > 0 && row[9] === b.id);
      if (col < 0 || r < 1) return send(res, 404, { ok: false, error: 'no such cell' });
      s.put(r + 1, col + 1, b.column === 'Date' ? ist(b.value) : b.value);
      return send(res, 200, { ok: true });
    }
    if (url.pathname === '/debug/row' && req.method === 'POST') {
      const s = env.ss.getSheetByName(b.tab);
      const v = b.values.slice();
      if (typeof v[0] === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v[0])) v[0] = ist(v[0]);
      s.getRange(s.getLastRow() + 1, 1, 1, v.length).setValues([v]);
      return send(res, 200, { ok: true });
    }
    send(res, 404, { error: 'not found: ' + url.pathname });
  } catch (e) {
    send(res, 500, { error: String((e && e.stack) || e) });
  }
});

server.listen(PORT, '0.0.0.0', () => console.log(`Pie test Sheet on :${PORT}`));
