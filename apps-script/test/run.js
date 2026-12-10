// Tests for apps-script/Code.gs on in-memory Sheets. Run: node --test apps-script/test/run.js
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { makeEnv, ROOT } = require('./fakes.js');

const plain = x => JSON.parse(JSON.stringify(x));
const entry = (id, extra = {}) => Object.assign({ id, date: '2026-12-10', time: '06:40', type: 'Expense', amount: 1250, category: 'Groceries', paidVia: 'UPI', note: '', loggedAt: Date.UTC(2026, 11, 10, 1, 10) }, extra);
const save = e => ({ op: 'save', id: e.id, entry: e });
const del = id => ({ op: 'delete', id });

function joined(name = 'Shreyas', password = '0123') {
  const env = makeEnv();
  const r = env.post({ action: 'register', name, password, appVersion: '1.0' });
  assert.equal(r.ok, true, JSON.stringify(r));
  return env;
}

test('the Sheet columns match the app (core Sheet.kt)', () => {
  const kt = fs.readFileSync(path.join(ROOT, 'core/src/main/kotlin/com/shreyas/pie/core/Sheet.kt'), 'utf8');
  const block = kt.match(/val COLUMNS = listOf\(([\s\S]*?)\)/)[1];
  const cols = [...block.matchAll(/"([^"]+)"/g)].map(m => m[1]);
  const { ctx } = makeEnv();
  assert.deepEqual(Array.from(vm.runInContext('COLUMNS', ctx)), cols);
});

test('ping and the plain link say what is deployed', () => {
  const env = makeEnv();
  assert.deepEqual(env.post({ action: 'ping' }), { ok: true, app: 'pie', version: 1, sheet: 'Pie family money', joining: true });
  assert.equal(JSON.parse(env.ctx.doGet().s).app, 'pie');
  assert.equal(env.post({ action: 'dance' }).code, 'unknown_action');
  assert.equal(JSON.parse(env.ctx.doPost({ postData: { contents: 'not json' } }).s).code, 'bad_request');
});

test('joining turns the empty Sheet1 into People, makes the person tab and the All tab', () => {
  const env = joined('Shreyas', '0123');
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', 'Shreyas']);
  const people = env.tab('People');
  assert.equal(people.length, 1);
  assert.equal(people[0].Name, 'Shreyas');
  assert.equal(people[0].Password, '0123', 'password kept exactly, leading zero too');
  assert.ok(people[0].Joined instanceof Date);
  assert.equal(people[0]['App version'], '1.0');
  assert.equal(env.ss.getSheetByName('People').formats['B2:B'], '@');
  const me = env.ss.getSheetByName('Shreyas');
  assert.deepEqual(me.rows()[0], ['Date', 'Time', 'Type', 'Amount', 'Category', 'Paid via', 'Note', 'Person', 'Logged at', 'ID']);
  assert.equal(me.frozen, 1);
  assert.equal(me.formats['B2:B'], '@');
  assert.match(me.formats['D2:D'], /##\\,##\\,##0\.00/, 'amounts in lakh grouping');
  assert.equal(env.ss.getSheetByName('All').formulas['2,1'],
    `=IFERROR(QUERY({'Shreyas'!A2:J}, "select * where Col1 is not null order by Col1 desc, Col2 desc", 0), "")`);
});

test('a Sheet that already has other tabs gets People added at the front', () => {
  const env = makeEnv();
  env.ss.sheets[0].setName('My notes');
  env.ss.sheets[0].put(1, 1, 'keep me');
  assert.equal(env.post({ action: 'register', name: 'Dilip', password: 'abcd' }).ok, true);
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', 'My notes', 'Dilip']);
  assert.equal(env.ss.getSheetByName('My notes').get(1, 1), 'keep me');
});

test('a second person gets their own tab and the All tab stacks both', () => {
  const env = joined('Shreyas');
  assert.equal(env.post({ action: 'register', name: '  Vandana   Jadhav ', password: 'mummy1' }).name, 'Vandana Jadhav');
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', 'Shreyas', 'Vandana Jadhav']);
  assert.match(env.ss.getSheetByName('All').formulas['2,1'], /\{'Shreyas'!A2:J;'Vandana Jadhav'!A2:J\}/);
});

test('joining is refused for bad names, short passwords, taken names, tab names, and when closed', () => {
  const env = joined('Shreyas');
  assert.equal(env.post({ action: 'register', name: 'S', password: 'abcd' }).code, 'bad_name');
  assert.equal(env.post({ action: 'register', name: 'Mom/Dad', password: 'abcd' }).code, 'bad_name');
  assert.equal(env.post({ action: 'register', name: "Piyu's", password: 'abcd' }).code, 'bad_name');
  assert.equal(env.post({ action: 'register', name: 'x'.repeat(25), password: 'abcd' }).code, 'bad_name');
  assert.equal(env.post({ action: 'register', name: 'Piyu', password: '123' }).code, 'bad_password');
  const taken = env.post({ action: 'register', name: 'shreyas', password: 'abcd' });
  assert.equal(taken.code, 'name_taken'); assert.match(taken.error, /Log in/);
  assert.equal(env.post({ action: 'register', name: 'all', password: 'abcd' }).code, 'bad_name');
  assert.equal(env.post({ action: 'register', name: 'People', password: 'abcd' }).code, 'bad_name');
  env.ctx.ALLOW_NEW_PEOPLE = false;
  assert.equal(env.post({ action: 'register', name: 'Priyanka', password: 'abcd' }).code, 'closed');
  assert.equal(env.post({ action: 'register', name: 'Shreyas', password: 'abcd' }).code, 'name_taken', 'existing people are told to log in even when closed');
  assert.equal(env.tab('People').length, 1);
});

test('login checks the name (any case and spacing) and the password, and notes the last sync', () => {
  const env = joined('Shreyas', '0123');
  assert.deepEqual(env.post({ action: 'login', name: ' shreyas ', password: '0123', appVersion: '1.1' }), { ok: true, name: 'Shreyas' });
  assert.equal(env.tab('People')[0]['App version'], '1.1');
  assert.equal(env.post({ action: 'login', name: 'Shreyas', password: '123' }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', name: 'Shreyas' }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', name: 'Dilip', password: '0123' }).code, 'no_user');
});

test('a password the owner retyped in the Sheet as a number still works', () => {
  const env = joined('Dilip', 'abcd');
  env.ss.getSheetByName('People').put(2, 2, 4321);
  assert.equal(env.post({ action: 'login', name: 'Dilip', password: '4321' }).ok, true);
  assert.equal(env.post({ action: 'sync', name: 'Dilip', password: 'abcd', ops: [] }).code, 'bad_password');
});

test('sync writes one row per entry with real dates and numbers', () => {
  const env = joined();
  const r = env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [save(entry('e1')), save(entry('e2', { type: 'Income', amount: 50000.5, category: 'Salary', paidVia: 'Bank', note: 'December', time: '09:05' }))] });
  assert.equal(r.ok, true); assert.equal(r.saved, 2); assert.deepEqual(plain(r.rejected), []);
  const rows = env.tab('Shreyas');
  assert.equal(rows.length, 2);
  const [a, b] = rows;
  assert.ok(a.Date instanceof Date);
  assert.equal(a.Date.toISOString(), '2026-12-09T18:30:00.000Z', 'midnight of 10 Dec in India');
  assert.deepEqual([a.Time, a.Type, a.Amount, a.Category, a['Paid via'], a.Note, a.Person, a.ID], ['06:40', 'Expense', 1250, 'Groceries', 'UPI', '', 'Shreyas', 'e1']);
  assert.equal(a['Logged at'].getTime(), Date.UTC(2026, 11, 10, 1, 10));
  assert.deepEqual([b.Type, b.Amount, b.Category, b.Note, b.Time], ['Income', 50000.5, 'Salary', 'December', '09:05']);
  // and the phone gets the same entries back
  assert.deepEqual(plain(r.entries.map(e => [e.id, e.date, e.time, e.type, e.amount, e.category, e.paidVia])), [
    ['e1', '2026-12-10', '06:40', 'Expense', 1250, 'Groceries', 'UPI'],
    ['e2', '2026-12-10', '09:05', 'Income', 50000.5, 'Salary', 'Bank']
  ]);
  assert.equal(r.entries[0].loggedAt, Date.UTC(2026, 11, 10, 1, 10));
});

test('sending the same entry again never makes a second row; a changed entry is replaced in place', () => {
  const env = joined();
  const auth = { action: 'sync', name: 'Shreyas', password: '0123' };
  env.post(Object.assign({ ops: [save(entry('e1')), save(entry('e2'))] }, auth));
  env.post(Object.assign({ ops: [save(entry('e1'))] }, auth));   // a retry after a lost answer
  assert.equal(env.tab('Shreyas').length, 2);
  const r = env.post(Object.assign({ ops: [save(entry('e1', { amount: 1300, note: 'fixed' }))] }, auth));
  assert.equal(r.saved, 1);
  const rows = env.tab('Shreyas');
  assert.deepEqual(rows.map(x => [x.ID, x.Amount, x.Note]), [['e1', 1300, 'fixed'], ['e2', 1250, '']]);
});

test('delete removes the row; the last change for an id wins; unknown ids are ignored', () => {
  const env = joined();
  const auth = { action: 'sync', name: 'Shreyas', password: '0123' };
  env.post(Object.assign({ ops: [save(entry('a')), save(entry('b')), save(entry('c'))] }, auth));
  const r = env.post(Object.assign({ ops: [del('b'), del('nope'), save(entry('d')), del('d'), del('c'), save(entry('c', { amount: 7 }))] }, auth));
  assert.deepEqual([r.saved, r.deleted], [1, 1]);
  assert.deepEqual(env.tab('Shreyas').map(x => [x.ID, x.Amount]), [['a', 1250], ['c', 7]]);
  assert.deepEqual(plain(r.entries.map(e => e.id)), ['a', 'c']);
});

test('deleting the only row left on a trimmed sheet blanks it instead of failing', () => {
  const env = joined();
  const auth = { action: 'sync', name: 'Shreyas', password: '0123' };
  env.post(Object.assign({ ops: [save(entry('a'))] }, auth));
  env.ss.getSheetByName('Shreyas').maxRows = 2;
  const r = env.post(Object.assign({ ops: [del('a')] }, auth));
  assert.equal(r.ok, true);
  assert.equal(env.tab('Shreyas').length, 0);
  assert.deepEqual(plain(r.entries), []);
});

test('a full sheet grows instead of refusing new rows', () => {
  const env = joined();
  env.ss.getSheetByName('Shreyas').maxRows = 3;
  const ops = ['a', 'b', 'c', 'd', 'e'].map(id => save(entry(id)));
  const r = env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops });
  assert.equal(r.ok, true, JSON.stringify(r));
  assert.equal(env.tab('Shreyas').length, 5);
});

test('impossible entries are refused one by one; the rest still land', () => {
  const env = joined();
  const r = env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [save(entry('ok')), save(entry('zero', { amount: 0 })), save(entry('date', { date: '10/12/2026' })), save(entry('huge', { amount: 1e10 }))] });
  assert.deepEqual(plain(r.rejected.map(x => x.id)), ['zero', 'date', 'huge']);
  assert.deepEqual(env.tab('Shreyas').map(x => x.ID), ['ok']);
});

test('text that looks like a formula is stored as text, and long text is cut', () => {
  const env = joined();
  env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [save(entry('f', { note: '=HYPERLINK("x")', category: '+Fun', paidVia: 'x'.repeat(50) }))] });
  const [row] = env.tab('Shreyas');
  assert.equal(row.Note, `'=HYPERLINK("x")`);
  assert.equal(row.Category, "'+Fun");
  assert.equal(row['Paid via'].length, 30);
  assert.equal(row.Time, '06:40');
});

test('sync only sends back entries from the date asked for', () => {
  const env = joined();
  const r = env.post({ action: 'sync', name: 'Shreyas', password: '0123', from: '2026-12-01', ops: [save(entry('old', { date: '2026-11-30' })), save(entry('new', { date: '2026-12-01' }))] });
  assert.deepEqual(plain(r.entries.map(e => e.id)), ['new']);
  assert.equal(r.from, '2026-12-01');
  assert.equal(env.tab('Shreyas').length, 2);
});

test('rows the owner typed by hand get an id and come to the phone; unreadable rows stay but are not sent', () => {
  const env = joined();
  const me = env.ss.getSheetByName('Shreyas');
  const ist = (y, m, d) => new Date(Date.UTC(y, m - 1, d) - 330 * 60000);
  me.getRange(2, 1, 1, 7).setValues([[ist(2026, 12, 8), '8:05', 'income', '₹2,500', 'Gift', 'Cash', 'from mama']]);
  me.getRange(3, 1, 1, 6).setValues([['07/12/2026', '', 'Expense', 300, 'Milk', 'Cash']]);
  me.getRange(4, 1, 1, 6).setValues([['soon', '', 'Expense', 100, 'Milk', 'Cash']]);
  me.getRange(5, 1, 1, 10).setValues([[ist(2026, 12, 9), '', 'Expense', 40, 'Tea', 'Cash', '', 'Shreyas', '', 'dup']]);
  me.getRange(6, 1, 1, 10).setValues([[ist(2026, 12, 9), '', 'Expense', 60, 'Tea', 'Cash', '', 'Shreyas', '', 'dup']]);
  const r = env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [] });
  const byNote = Object.fromEntries(r.entries.map(e => [e.category + ':' + e.amount, e]));
  assert.equal(r.entries.length, 4, JSON.stringify(r.entries));
  assert.deepEqual(plain([byNote['Gift:2500'].date, byNote['Gift:2500'].time, byNote['Gift:2500'].type, byNote['Gift:2500'].note]), ['2026-12-08', '08:05', 'Income', 'from mama']);
  assert.equal(byNote['Milk:300'].date, '2026-12-07', 'day-first dates read the Indian way');
  const ids = me.rows().slice(1).map(row => row[9]);
  assert.ok(ids[0] && ids[1] && ids[2], 'ids written into the hand-typed rows');
  assert.equal(ids[3], 'dup'); assert.notEqual(ids[4], 'dup', 'a copied id gets replaced');
  assert.equal(new Set(r.entries.map(e => e.id)).size, 4);
  // the next sync sees the same ids (they were written into the Sheet)
  const again = env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [] });
  assert.deepEqual(plain(again.entries.map(e => e.id).sort()), plain(r.entries.map(e => e.id).sort()));
});

test('a wrong password or unknown name never touches the entries', () => {
  const env = joined();
  assert.equal(env.post({ action: 'sync', name: 'Shreyas', password: 'nope', ops: [save(entry('x'))] }).code, 'bad_password');
  assert.equal(env.post({ action: 'sync', name: 'Ghost', password: '0123', ops: [save(entry('x'))] }).code, 'no_user');
  assert.equal(env.tab('Shreyas').length, 0);
});

test('a busy Sheet answers busy instead of waiting forever', () => {
  const env = joined();
  env.lock.free = false;
  assert.equal(env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [] }).code, 'busy');
  env.lock.free = true;
  assert.equal(env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [] }).ok, true);
});

test('if the person tab was deleted, the next sync makes a fresh one', () => {
  const env = joined();
  env.ss.sheets = env.ss.sheets.filter(s => s.getName() !== 'Shreyas');
  const r = env.post({ action: 'sync', name: 'Shreyas', password: '0123', ops: [save(entry('a'))] });
  assert.equal(r.ok, true);
  assert.equal(env.tab('Shreyas').length, 1);
});

test('a Sheet that refuses the lakh number format falls back to the plain one', () => {
  const env = makeEnv();
  const orig = env.ss.insertSheet.bind(env.ss);
  env.ss.insertSheet = (n, i) => { const s = orig(n, i); s.badFormats = [vm.runInContext('INDIAN_AMOUNT', env.ctx)]; return s; };
  assert.equal(env.post({ action: 'register', name: 'Dilip', password: 'abcd' }).ok, true);
  assert.equal(env.ss.getSheetByName('Dilip').formats['D2:D'], '#,##0.00');
});

test('the script asks only for this one Sheet (no Drive, Gmail or outside requests)', () => {
  const code = fs.readFileSync(path.join(ROOT, 'apps-script', 'Code.gs'), 'utf8');
  assert.match(code, /@OnlyCurrentDoc/);
  assert.doesNotMatch(code, /UrlFetchApp|DriveApp|MailApp|GmailApp|openById|openByUrl/);
});
