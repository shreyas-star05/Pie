// In-memory stand-ins for the Apps Script services Code.gs uses. They behave like the real ones where it
// matters: rows past the sheet's size are refused, the last non-frozen row cannot be deleted, dates are
// real Date objects shown in the Sheet's time zone (Asia/Kolkata).
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const crypto = require('node:crypto');

const ROOT = path.join(__dirname, '..', '..');
const CODE = fs.readFileSync(path.join(ROOT, 'apps-script', 'Code.gs'), 'utf8');
const OFFSETS = { 'Asia/Kolkata': 330, UTC: 0 };

function colNum(letters) { let n = 0; for (const ch of letters) n = n * 26 + (ch.charCodeAt(0) - 64); return n; }

class FakeSheet {
  constructor(name, maxRows = 1000) {
    this.name = name; this.cells = []; this.maxRows = maxRows; this.formulas = {}; this.formats = {};
    this.bold = {}; this.frozen = 0;
  }
  getName() { return this.name; }
  setName(n) { this.name = n; return this; }
  getLastRow() { for (let r = this.cells.length; r > 0; r--) if ((this.cells[r - 1] || []).some(v => v !== '' && v !== undefined && v !== null)) return r; return 0; }
  getMaxRows() { return this.maxRows; }
  insertRowsAfter(after, n) { this.cells.splice(after, 0, ...Array.from({ length: n }, () => [])); this.maxRows += n; }
  setFrozenRows(n) { this.frozen = n; }
  deleteRow(r) {
    if (this.maxRows - this.frozen <= 1) throw new Error('Sorry, it is not possible to delete all non-frozen rows.');
    this.cells.splice(r - 1, 1); this.maxRows -= 1;
  }
  get(r, c) { return ((this.cells[r - 1] || [])[c - 1]) ?? ''; }
  put(r, c, v) {
    if (r > this.maxRows) throw new Error('The coordinates of the range are outside the dimensions of the sheet.');
    while (this.cells.length < r) this.cells.push([]);
    const row = this.cells[r - 1]; while (row.length < c) row.push(''); row[c - 1] = v;
  }
  getRange(a, b, c, d) {
    if (typeof a === 'string') {
      const m = a.match(/^([A-Z]+)(\d+)?(?::([A-Z]+)(\d+)?)?$/);
      if (!m) throw new Error('bad A1 range ' + a);
      const r1 = +(m[2] || 1), c1 = colNum(m[1]);
      const c2 = m[3] ? colNum(m[3]) : c1, r2 = m[3] ? (m[4] ? +m[4] : this.maxRows) : r1;
      return new FakeRange(this, r1, c1, r2 - r1 + 1, c2 - c1 + 1, a);
    }
    if (a < 1 || b < 1) throw new Error('Range starts before row/column 1');
    return new FakeRange(this, a, b, c || 1, d || 1);
  }
  /** rows 1..lastRow as arrays (for tests) */
  rows() { return this.cells.slice(0, this.getLastRow()).map(r => r.slice()); }
}

class FakeRange {
  constructor(sh, r, c, nr, nc, a1) { Object.assign(this, { sh, r, c, nr, nc, a1 }); }
  getValues() {
    const out = [];
    for (let i = 0; i < this.nr; i++) { const row = []; for (let j = 0; j < this.nc; j++) row.push(this.sh.get(this.r + i, this.c + j)); out.push(row); }
    return out;
  }
  setValues(v) {
    if (v.length !== this.nr) throw new Error(`setValues: ${v.length} rows for a range of ${this.nr}`);
    v.forEach(row => { if (row.length !== this.nc) throw new Error(`setValues: ${row.length} columns for a range of ${this.nc}`); });
    v.forEach((row, i) => row.forEach((x, j) => this.sh.put(this.r + i, this.c + j, x)));
    return this;
  }
  setValue(v) { this.sh.put(this.r, this.c, v); return this; }
  setFormula(f) { this.sh.formulas[`${this.r},${this.c}`] = f; this.sh.put(this.r, this.c, '(formula)'); return this; }
  setNumberFormat(f) {
    if (this.sh.badFormats && this.sh.badFormats.includes(f)) throw new Error('Invalid number format: ' + f);
    this.sh.formats[this.a1 || `${this.r},${this.c}`] = f; return this;
  }
  setFontWeight(w) { this.sh.bold[this.a1 || `${this.r},${this.c}`] = w; return this; }
  clearContent() { for (let i = 0; i < this.nr; i++) for (let j = 0; j < this.nc; j++) this.sh.put(this.r + i, this.c + j, ''); return this; }
}

class FakeSpreadsheet {
  constructor(name = 'Pie family money', tz = 'Asia/Kolkata') { this.name = name; this.tz = tz; this.sheets = [new FakeSheet('Sheet1')]; }
  getName() { return this.name; }
  getSpreadsheetTimeZone() { return this.tz; }
  getSheets() { return this.sheets.slice(); }
  getSheetByName(n) { return this.sheets.find(s => s.name === n) || null; }
  insertSheet(n, index) {
    if (this.sheets.some(s => s.name.toLowerCase() === String(n).toLowerCase())) throw new Error(`A sheet with the name "${n}" already exists.`);
    const s = new FakeSheet(n);
    if (index === undefined) this.sheets.push(s); else this.sheets.splice(index, 0, s);
    return s;
  }
}

function pad(n) { return String(n).padStart(2, '0'); }

function makeEnv() {
  const ss = new FakeSpreadsheet();
  const lock = { free: true, released: 0 };
  const cache = new Map();   // CacheService: tests clear it to play "15 minutes later"
  const ctx = {
    SpreadsheetApp: { getActive: () => ss, getUi: () => ({ createMenu: () => ({ addItem() { return this; }, addToUi() {} }) }) },
    CacheService: { getScriptCache: () => ({ get: k => (cache.has(k) ? cache.get(k) : null), put: (k, v) => { cache.set(k, String(v)); }, remove: k => { cache.delete(k); } }) },
    LockService: { getScriptLock: () => ({ tryLock: () => lock.free, waitLock: () => {}, releaseLock: () => { lock.released++; } }) },
    Utilities: {
      getUuid: () => crypto.randomUUID(),
      DigestAlgorithm: { SHA_256: 'SHA_256' },
      Charset: { UTF_8: 'UTF_8' },
      // Like Apps Script: takes a string (with a charset) or a byte array, returns signed bytes.
      computeDigest: (alg, value) => {
        if (alg !== 'SHA_256') throw new Error('fake computeDigest: unsupported ' + alg);
        const buf = typeof value === 'string' ? Buffer.from(value, 'utf8') : Buffer.from(value.map(b => b & 0xff));
        return [...crypto.createHash('sha256').update(buf).digest()].map(b => (b > 127 ? b - 256 : b));
      },
      formatDate: (d, tz, fmt) => {
        const t = new Date(d.getTime() + (OFFSETS[tz] ?? 0) * 60000);
        if (fmt === 'yyyy-MM-dd') return t.toISOString().slice(0, 10);
        if (fmt === 'HH:mm') return `${pad(t.getUTCHours())}:${pad(t.getUTCMinutes())}`;
        throw new Error('fake formatDate: unsupported format ' + fmt);
      },
      parseDate: (s, tz, fmt) => {
        if (fmt !== 'yyyy-MM-dd') throw new Error('fake parseDate: unsupported format ' + fmt);
        const [y, m, d] = s.split('-').map(Number);
        return new Date(Date.UTC(y, m - 1, d) - (OFFSETS[tz] ?? 0) * 60000);
      }
    },
    ContentService: { createTextOutput: s => ({ s, setMimeType() { return this; } }), MimeType: { JSON: 'json' } },
    JSON, Math, Date, String, Object, Array, Error, Number, isNaN
  };
  vm.createContext(ctx);
  vm.runInContext(CODE, ctx);
  const post = body => JSON.parse(ctx.doPost({ postData: { contents: JSON.stringify(body) } }).s);
  /** a tab's rows below the header as objects keyed by column name */
  const tab = name => {
    const s = ss.getSheetByName(name); if (!s) return null;
    const rows = s.rows(); const h = rows[0] || [];
    return rows.slice(1).map(r => Object.fromEntries(h.map((k, i) => [k, r[i] === undefined ? '' : r[i]])));
  };
  return { ctx, ss, lock, cache, post, tab };
}

module.exports = { makeEnv, FakeSheet, FakeRange, FakeSpreadsheet, ROOT, CODE };
