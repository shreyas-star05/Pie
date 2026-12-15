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

const ME = 'shreyas@gmail.com';

function joined(email = ME, password = '012345') {
  const env = makeEnv();
  const r = env.post({ action: 'register', email, password, appVersion: '1.0' });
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
  assert.deepEqual(env.post({ action: 'ping' }), { ok: true, app: 'pie', version: 3, sheet: 'Pie family money', joining: true });
  assert.equal(JSON.parse(env.ctx.doGet().s).app, 'pie');
  assert.equal(env.post({ action: 'dance' }).code, 'unknown_action');
  assert.equal(JSON.parse(env.ctx.doPost({ postData: { contents: 'not json' } }).s).code, 'bad_request');
});

test('joining turns the empty Sheet1 into People, makes the person tab and the All tab', () => {
  const env = joined(ME, '012345');
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', ME]);
  const people = env.tab('People');
  assert.equal(people.length, 1);
  assert.equal(people[0].Email, ME);
  assert.match(people[0].Password, /^pie1\$[0-9a-f]{32}\$[0-9a-f]{64}$/, 'stored scrambled');
  assert.doesNotMatch(people[0].Password, /012345/, 'never readable');
  assert.ok(people[0].Joined instanceof Date);
  assert.equal(people[0]['App version'], '1.0');
  assert.equal(env.ss.getSheetByName('People').formats['B2:B'], '@');
  const me = env.ss.getSheetByName(ME);
  assert.deepEqual(me.rows()[0], ['Date', 'Time', 'Type', 'Amount', 'Category', 'Paid via', 'Note', 'Person', 'Logged at', 'ID']);
  assert.equal(me.frozen, 1);
  assert.equal(me.formats['B2:B'], '@');
  assert.match(me.formats['D2:D'], /##\\,##\\,##0\.00/, 'amounts in lakh grouping');
  assert.equal(env.ss.getSheetByName('All').formulas['2,1'],
    `=IFERROR(QUERY({'shreyas@gmail.com'!A2:J}, "select * where Col1 is not null order by Col1 desc, Col2 desc", 0), "")`);
});

test('a Sheet that already has other tabs gets People added at the front', () => {
  const env = makeEnv();
  env.ss.sheets[0].setName('My notes');
  env.ss.sheets[0].put(1, 1, 'keep me');
  assert.equal(env.post({ action: 'register', email: 'dilip@gmail.com', password: 'abcdef' }).ok, true);
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', 'My notes', 'dilip@gmail.com']);
  assert.equal(env.ss.getSheetByName('My notes').get(1, 1), 'keep me');
});

test('an email is stored in small letters without spaces, and a second person gets their own tab', () => {
  const env = joined();
  assert.deepEqual(env.post({ action: 'register', email: ' Vandana.Jadhav@Gmail.COM ', password: 'mummy1' }), { ok: true, email: 'vandana.jadhav@gmail.com' });
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', ME, 'vandana.jadhav@gmail.com']);
  assert.equal(env.tab('People')[1].Email, 'vandana.jadhav@gmail.com');
  assert.match(env.ss.getSheetByName('All').formulas['2,1'], /\{'shreyas@gmail\.com'!A2:J;'vandana\.jadhav@gmail\.com'!A2:J\}/);
});

test('joining is refused for bad emails, short passwords, emails already in, and when closed', () => {
  const env = joined();
  for (const bad of ['shreyas', 'a@b', '@gmail.com', 'mom/dad@x.com', "o'brien@x.com", 'a b@x.com'.replace(' ', '[') , 'x'.repeat(80) + '@g.com', '']) {
    assert.equal(env.post({ action: 'register', email: bad, password: 'abcdef' }).code, 'bad_email', bad);
  }
  assert.equal(env.post({ action: 'register', email: 'piyu@gmail.com', password: '123' }).code, 'bad_password');
  const taken = env.post({ action: 'register', email: 'SHREYAS@gmail.com', password: 'abcdef' });
  assert.equal(taken.code, 'email_taken'); assert.match(taken.error, /Log in/);
  env.ctx.ALLOW_NEW_PEOPLE = false;
  assert.equal(env.post({ action: 'register', email: 'priyanka@gmail.com', password: 'abcdef' }).code, 'closed');
  assert.equal(env.post({ action: 'register', email: ME, password: 'abcdef' }).code, 'email_taken', 'people already in are told to log in even when closed');
  assert.equal(env.tab('People').length, 1);
});

test('login checks the email (any case, stray spaces) and the password, and notes the last sync', () => {
  const env = joined(ME, '012345');
  assert.deepEqual(env.post({ action: 'login', email: ' Shreyas@Gmail.com ', password: '012345', appVersion: '1.1' }), { ok: true, email: ME });
  assert.equal(env.tab('People')[0]['App version'], '1.1');
  assert.equal(env.post({ action: 'login', email: ME, password: '123' }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', email: ME }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com', password: '012345' }).code, 'no_user');
  assert.equal(env.post({ action: 'login', password: '012345' }).code, 'no_user');
});

test('a password the owner retyped in the Sheet as a number still works', () => {
  const env = joined('dilip@gmail.com', 'abcdef');
  env.ss.getSheetByName('People').put(2, 2, 4321);
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com', password: '4321' }).ok, true);
  assert.equal(env.post({ action: 'sync', email: 'dilip@gmail.com', password: 'abcdef', ops: [] }).code, 'bad_password');
});

test('passwords are never readable in the Sheet, and older readable ones are scrambled on first use', () => {
  const env = joined('dilip@gmail.com', 'abcdef');
  const cell = () => env.tab('People')[0].Password;
  assert.match(cell(), /^pie1\$/);
  const first = cell();
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com', password: 'abcdef' }).ok, true);
  assert.equal(cell(), first, 'a scrambled password stays as it is');
  // the owner helps someone who forgot: types a temporary password straight into the cell
  env.ss.getSheetByName('People').put(2, 2, 'temp99');
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com', password: 'abcdef' }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com', password: 'temp99' }).ok, true);
  assert.match(cell(), /^pie1\$/, 'scrambled the moment it is used');
  assert.notEqual(cell(), first, 'fresh salt');
  assert.equal(env.post({ action: 'sync', email: 'dilip@gmail.com', password: 'temp99', ops: [] }).ok, true);
});

test('an empty Password cell lets nobody in', () => {
  const env = joined('dilip@gmail.com', 'abcdef');
  env.ss.getSheetByName('People').put(2, 2, '');
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com', password: '' }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', email: 'dilip@gmail.com' }).code, 'bad_password');
});

test('five wrong passwords lock that email for a while; the right one clears the count', () => {
  const env = joined();
  for (let i = 0; i < 4; i++) assert.equal(env.post({ action: 'login', email: ME, password: 'nope' + i }).code, 'bad_password');
  assert.equal(env.post({ action: 'login', email: ME, password: '012345' }).ok, true, 'four misses then right: fine');
  for (let i = 0; i < 5; i++) assert.equal(env.post({ action: 'login', email: ME, password: 'nope' + i }).code, 'bad_password');
  const locked = env.post({ action: 'login', email: ME, password: '012345' });
  assert.equal(locked.code, 'locked', 'even the right password waits');
  assert.doesNotMatch(locked.error, /sheet/i);
  assert.equal(env.post({ action: 'sync', email: ME, password: '012345', ops: [] }).code, 'locked');
  env.cache.clear();   // 15 minutes later
  assert.equal(env.post({ action: 'login', email: ME, password: '012345' }).ok, true);
});

test('new accounts need 6 characters; an older shorter password still logs in', () => {
  const env = makeEnv();
  const short = env.post({ action: 'register', email: 'aai@gmail.com', password: 'abcde' });
  assert.equal(short.code, 'bad_password');
  assert.match(short.error, /6 characters/);
  assert.equal(env.post({ action: 'register', email: 'aai@gmail.com', password: 'abcdef' }).ok, true);
  env.ss.getSheetByName('People').put(2, 2, '0123');   // an account made before this rule
  assert.equal(env.post({ action: 'login', email: 'aai@gmail.com', password: '0123' }).ok, true);
});

test('someone removed from People and joining again gets their old tab back', () => {
  const env = joined();
  env.post({ action: 'sync', email: ME, password: '012345', ops: [{ op: 'save', id: 'k', entry: { id: 'k', date: '2026-12-10', time: '06:40', type: 'Expense', amount: 10, category: 'Milk', paidVia: 'Cash', note: '', loggedAt: 1 } }] });
  env.ss.getSheetByName('People').getRange(2, 1, 1, 5).clearContent();
  assert.equal(env.post({ action: 'register', email: ME, password: 'newpw1' }).ok, true);
  assert.deepEqual(env.ss.getSheets().map(s => s.getName()), ['People', 'All', ME]);
  assert.equal(env.tab(ME).length, 1, 'old entries still there');
});

test('nothing a person can see talks about the Sheet', () => {
  const env = joined();
  const errors = [
    JSON.parse(env.ctx.doPost({ postData: { contents: '{' } }).s).error,
    env.post({ action: 'login', email: 'nobody@gmail.com', password: 'abcdef' }).error,
    env.post({ action: 'login', email: ME, password: 'nope' }).error,
    env.post({ action: 'register', email: 'bad', password: 'abcdef' }).error,
    env.post({ action: 'register', email: 'ok@gmail.com', password: '1' }).error,
    env.post({ action: 'register', email: ME, password: 'abcdef' }).error,
  ];
  env.ctx.ALLOW_NEW_PEOPLE = false;
  errors.push(env.post({ action: 'register', email: 'new@gmail.com', password: 'abcdef' }).error);
  env.lock.free = false;
  errors.push(env.post({ action: 'sync', email: ME, password: '012345', ops: [] }).error);
  for (const e of errors) { assert.ok(e, 'has a message'); assert.doesNotMatch(e, /sheet/i, e); }
});

test('sync writes one row per entry with real dates and numbers', () => {
  const env = joined();
  const r = env.post({ action: 'sync', email: ME, password: '012345', ops: [save(entry('e1')), save(entry('e2', { type: 'Income', amount: 50000.5, category: 'Salary', paidVia: 'Bank', note: 'December', time: '09:05' }))] });
  assert.equal(r.ok, true); assert.equal(r.saved, 2); assert.deepEqual(plain(r.rejected), []);
  const rows = env.tab(ME);
  assert.equal(rows.length, 2);
  const [a, b] = rows;
  assert.ok(a.Date instanceof Date);
  assert.equal(a.Date.toISOString(), '2026-12-09T18:30:00.000Z', 'midnight of 10 Dec in India');
  assert.deepEqual([a.Time, a.Type, a.Amount, a.Category, a['Paid via'], a.Note, a.Person, a.ID], ['06:40', 'Expense', 1250, 'Groceries', 'UPI', '', ME, 'e1']);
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
  const auth = { action: 'sync', email: ME, password: '012345' };
  env.post(Object.assign({ ops: [save(entry('e1')), save(entry('e2'))] }, auth));
  env.post(Object.assign({ ops: [save(entry('e1'))] }, auth));   // a retry after a lost answer
  assert.equal(env.tab(ME).length, 2);
  const r = env.post(Object.assign({ ops: [save(entry('e1', { amount: 1300, note: 'fixed' }))] }, auth));
  assert.equal(r.saved, 1);
  const rows = env.tab(ME);
  assert.deepEqual(rows.map(x => [x.ID, x.Amount, x.Note]), [['e1', 1300, 'fixed'], ['e2', 1250, '']]);
});

test('delete removes the row; the last change for an id wins; unknown ids are ignored', () => {
  const env = joined();
  const auth = { action: 'sync', email: ME, password: '012345' };
  env.post(Object.assign({ ops: [save(entry('a')), save(entry('b')), save(entry('c'))] }, auth));
  const r = env.post(Object.assign({ ops: [del('b'), del('nope'), save(entry('d')), del('d'), del('c'), save(entry('c', { amount: 7 }))] }, auth));
  assert.deepEqual([r.saved, r.deleted], [1, 1]);
  assert.deepEqual(env.tab(ME).map(x => [x.ID, x.Amount]), [['a', 1250], ['c', 7]]);
  assert.deepEqual(plain(r.entries.map(e => e.id)), ['a', 'c']);
});

test('deleting the only row left on a trimmed sheet blanks it instead of failing', () => {
  const env = joined();
  const auth = { action: 'sync', email: ME, password: '012345' };
  env.post(Object.assign({ ops: [save(entry('a'))] }, auth));
  env.ss.getSheetByName(ME).maxRows = 2;
  const r = env.post(Object.assign({ ops: [del('a')] }, auth));
  assert.equal(r.ok, true);
  assert.equal(env.tab(ME).length, 0);
  assert.deepEqual(plain(r.entries), []);
});

test('a full sheet grows instead of refusing new rows', () => {
  const env = joined();
  env.ss.getSheetByName(ME).maxRows = 3;
  const ops = ['a', 'b', 'c', 'd', 'e'].map(id => save(entry(id)));
  const r = env.post({ action: 'sync', email: ME, password: '012345', ops });
  assert.equal(r.ok, true, JSON.stringify(r));
  assert.equal(env.tab(ME).length, 5);
});

test('impossible entries are refused one by one; the rest still land', () => {
  const env = joined();
  const r = env.post({ action: 'sync', email: ME, password: '012345', ops: [save(entry('ok')), save(entry('zero', { amount: 0 })), save(entry('date', { date: '10/12/2026' })), save(entry('huge', { amount: 1e10 }))] });
  assert.deepEqual(plain(r.rejected.map(x => x.id)), ['zero', 'date', 'huge']);
  assert.deepEqual(env.tab(ME).map(x => x.ID), ['ok']);
});

test('text that looks like a formula is stored as text, and long text is cut', () => {
  const env = joined();
  env.post({ action: 'sync', email: ME, password: '012345', ops: [save(entry('f', { note: '=HYPERLINK("x")', category: '+Fun', paidVia: 'x'.repeat(50) }))] });
  const [row] = env.tab(ME);
  assert.equal(row.Note, `'=HYPERLINK("x")`);
  assert.equal(row.Category, "'+Fun");
  assert.equal(row['Paid via'].length, 30);
  assert.equal(row.Time, '06:40');
});

test('sync only sends back entries from the date asked for', () => {
  const env = joined();
  const r = env.post({ action: 'sync', email: ME, password: '012345', from: '2026-12-01', ops: [save(entry('old', { date: '2026-11-30' })), save(entry('new', { date: '2026-12-01' }))] });
  assert.deepEqual(plain(r.entries.map(e => e.id)), ['new']);
  assert.equal(r.from, '2026-12-01');
  assert.equal(env.tab(ME).length, 2);
});

test('rows the owner typed by hand get an id and come to the phone; unreadable rows stay but are not sent', () => {
  const env = joined();
  const me = env.ss.getSheetByName(ME);
  const ist = (y, m, d) => new Date(Date.UTC(y, m - 1, d) - 330 * 60000);
  me.getRange(2, 1, 1, 7).setValues([[ist(2026, 12, 8), '8:05', 'income', '₹2,500', 'Gift', 'Cash', 'from mama']]);
  me.getRange(3, 1, 1, 6).setValues([['07/12/2026', '', 'Expense', 300, 'Milk', 'Cash']]);
  me.getRange(4, 1, 1, 6).setValues([['soon', '', 'Expense', 100, 'Milk', 'Cash']]);
  me.getRange(5, 1, 1, 10).setValues([[ist(2026, 12, 9), '', 'Expense', 40, 'Tea', 'Cash', '', ME, '', 'dup']]);
  me.getRange(6, 1, 1, 10).setValues([[ist(2026, 12, 9), '', 'Expense', 60, 'Tea', 'Cash', '', ME, '', 'dup']]);
  const r = env.post({ action: 'sync', email: ME, password: '012345', ops: [] });
  const byNote = Object.fromEntries(r.entries.map(e => [e.category + ':' + e.amount, e]));
  assert.equal(r.entries.length, 4, JSON.stringify(r.entries));
  assert.deepEqual(plain([byNote['Gift:2500'].date, byNote['Gift:2500'].time, byNote['Gift:2500'].type, byNote['Gift:2500'].note]), ['2026-12-08', '08:05', 'Income', 'from mama']);
  assert.equal(byNote['Milk:300'].date, '2026-12-07', 'day-first dates read the Indian way');
  const ids = me.rows().slice(1).map(row => row[9]);
  assert.ok(ids[0] && ids[1] && ids[2], 'ids written into the hand-typed rows');
  assert.equal(ids[3], 'dup'); assert.notEqual(ids[4], 'dup', 'a copied id gets replaced');
  assert.equal(new Set(r.entries.map(e => e.id)).size, 4);
  // the next sync sees the same ids (they were written into the Sheet)
  const again = env.post({ action: 'sync', email: ME, password: '012345', ops: [] });
  assert.deepEqual(plain(again.entries.map(e => e.id).sort()), plain(r.entries.map(e => e.id).sort()));
});

test('a wrong password or unknown email never touches the entries', () => {
  const env = joined();
  assert.equal(env.post({ action: 'sync', email: ME, password: 'nope', ops: [save(entry('x'))] }).code, 'bad_password');
  assert.equal(env.post({ action: 'sync', email: 'ghost@gmail.com', password: '012345', ops: [save(entry('x'))] }).code, 'no_user');
  assert.equal(env.tab(ME).length, 0);
});

test('a busy Sheet answers busy instead of waiting forever', () => {
  const env = joined();
  env.lock.free = false;
  assert.equal(env.post({ action: 'sync', email: ME, password: '012345', ops: [] }).code, 'busy');
  env.lock.free = true;
  assert.equal(env.post({ action: 'sync', email: ME, password: '012345', ops: [] }).ok, true);
});

test('if the person tab was deleted, the next sync makes a fresh one', () => {
  const env = joined();
  env.ss.sheets = env.ss.sheets.filter(s => s.getName() !== ME);
  const r = env.post({ action: 'sync', email: ME, password: '012345', ops: [save(entry('a'))] });
  assert.equal(r.ok, true);
  assert.equal(env.tab(ME).length, 1);
});

test('a Sheet that refuses the lakh number format falls back to the plain one', () => {
  const env = makeEnv();
  const orig = env.ss.insertSheet.bind(env.ss);
  env.ss.insertSheet = (n, i) => { const s = orig(n, i); s.badFormats = [vm.runInContext('INDIAN_AMOUNT', env.ctx)]; return s; };
  assert.equal(env.post({ action: 'register', email: 'dilip@gmail.com', password: 'abcdef' }).ok, true);
  assert.equal(env.ss.getSheetByName('dilip@gmail.com').formats['D2:D'], '#,##0.00');
});

test('the script asks only for this one Sheet (no Drive, Gmail or outside requests)', () => {
  const code = fs.readFileSync(path.join(ROOT, 'apps-script', 'Code.gs'), 'utf8');
  assert.match(code, /@OnlyCurrentDoc/);
  assert.doesNotMatch(code, /UrlFetchApp|DriveApp|MailApp|GmailApp|openById|openByUrl/);
});
