/**
 * Pie: the family money log.
 *
 * This script lives inside your Pie Google Sheet (Extensions > Apps Script) and is the only thing the
 * Pie app talks to. People sign in on their phone with an email and a password and never see this Sheet.
 * It keeps these tabs:
 *   People   one row per person: email, password (scrambled, see below), joined, last sync
 *   All      everyone's entries together, newest first (a formula, so don't type in it)
 *   <email>  one tab per person, one row per payment
 *
 * Deploy once: Deploy > New deployment > Web app, Execute as: Me, Who has access: Anyone.
 * The link that ends in /exec is built into the app, so nobody ever types it.
 *
 * Passwords are never kept readable. The Password column holds a scrambled form (pie1$...) that can be
 * checked but not turned back into the password. To help someone who forgot theirs, type a new
 * temporary password straight into their Password cell and tell them: it works once as typed and is
 * scrambled the moment they log in with it. Five wrong passwords in a row lock that email for 15 minutes.
 *
 * @OnlyCurrentDoc
 */

var VERSION = 3;

// New accounts need at least this many characters (older, shorter passwords keep working).
var MIN_PASSWORD = 6;
var MAX_TRIES = 5;
var LOCK_SECONDS = 15 * 60;
var HASH_ROUNDS = 1000;

// Change to false once everyone has joined. Nobody new can then make an account.
var ALLOW_NEW_PEOPLE = true;

var PEOPLE = 'People';
var ALL = 'All';
// Keep in step with core/src/main/kotlin/com/shreyas/pie/core/Sheet.kt (a test checks this).
var COLUMNS = ['Date', 'Time', 'Type', 'Amount', 'Category', 'Paid via', 'Note', 'Person', 'Logged at', 'ID'];
var PEOPLE_COLUMNS = ['Email', 'Password', 'Joined', 'Last sync', 'App version'];
var MAX_AMOUNT = 999999999.99;
var INDIAN_AMOUNT = '[>=10000000]##\\,##\\,##\\,##0.00;[>=100000]##\\,##\\,##0.00;##,##0.00';

// ------------------------------------------------------------------ web app

function doGet() {
  return json_(ping_());
}

function doPost(e) {
  var req;
  try {
    req = JSON.parse((e && e.postData && e.postData.contents) || '{}');
  } catch (err) {
    return json_({ ok: false, code: 'bad_request', error: 'Pie sent something the server could not read.' });
  }
  try {
    switch (req.action) {
      case 'ping': return json_(ping_());
      case 'register': return json_(locked_(function () { return register_(req); }));
      case 'login': return json_(locked_(function () { return login_(req); }));
      case 'sync': return json_(locked_(function () { return sync_(req); }));
      default: return json_({ ok: false, code: 'unknown_action', error: 'Unknown action: ' + req.action });
    }
  } catch (err) {
    return json_({ ok: false, code: 'error', error: String((err && err.message) || err) });
  }
}

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

function ping_() {
  return { ok: true, app: 'pie', version: VERSION, sheet: SpreadsheetApp.getActive().getName(), joining: ALLOW_NEW_PEOPLE };
}

/** One request at a time, so two phones syncing together never write over each other. */
function locked_(fn) {
  var lock = LockService.getScriptLock();
  if (!lock.tryLock(25000)) return { ok: false, code: 'busy', error: 'Busy for a moment. Pie will try again.' };
  try {
    return fn();
  } finally {
    lock.releaseLock();
  }
}

/** Adds a Pie menu to the Sheet. */
function onOpen() {
  SpreadsheetApp.getUi().createMenu('Pie').addItem('Refresh the All tab', 'refreshAll').addToUi();
}

function refreshAll() {
  rebuildAll_(SpreadsheetApp.getActive());
}

// ------------------------------------------------------------------ people

function register_(req) {
  var email = cleanEmail_(req.email);
  if (!email) return { ok: false, code: 'bad_email', error: 'Type a full email address, like name@gmail.com.' };
  var password = req.password == null ? '' : String(req.password);
  if (password.length < MIN_PASSWORD) return { ok: false, code: 'bad_password', error: 'Make the password at least ' + MIN_PASSWORD + ' characters.' };
  var ss = SpreadsheetApp.getActive();
  var people = peopleSheet_(ss);
  if (findPerson_(people, email)) return { ok: false, code: 'email_taken', error: email + ' already has a Pie account. Log in with its password.' };
  if (!ALLOW_NEW_PEOPLE) return { ok: false, code: 'closed', error: 'New accounts are switched off. Ask the person who gave you Pie.' };

  var now = new Date();
  var row = people.getLastRow() + 1;
  ensureRows_(people, row);
  people.getRange(row, 1, 1, PEOPLE_COLUMNS.length).setValues([[email, hashPassword_(password), now, now, clip_(req.appVersion, 20)]]);
  personSheet_(ss, email);   // an old tab for this email (removed from People earlier) is used again
  rebuildAll_(ss);
  return { ok: true, email: email };
}

function login_(req) {
  var a = auth_(req);
  if (!a.ok) return a;
  touch_(a, req);
  return { ok: true, email: a.email };
}

/** Checks the email and password against the People tab. */
function auth_(req) {
  var ss = SpreadsheetApp.getActive();
  var people = peopleSheet_(ss);
  var email = key_(req.email);
  var p = findPerson_(people, email);
  if (!p) return { ok: false, code: 'no_user', error: 'No Pie account for ' + (email || 'that email') + ' yet.' };
  var cache = CacheService.getScriptCache();
  var triesKey = 'pie-tries:' + p.email;
  var tries = Number(cache.get(triesKey) || 0);
  if (tries >= MAX_TRIES) {
    return { ok: false, code: 'locked', error: 'Too many wrong passwords for ' + p.email + '. Wait 15 minutes, then try again.' };
  }
  var given = req.password == null ? '' : String(req.password);
  if (!passwordMatches_(p.password, given)) {
    cache.put(triesKey, String(tries + 1), LOCK_SECONDS);
    return { ok: false, code: 'bad_password', error: 'Wrong password for ' + p.email + '.' };
  }
  cache.remove(triesKey);
  // A password still readable in the Sheet (an older account, or one the owner typed in to help
  // someone) is scrambled the first time it is used.
  if (!isHashed_(p.password)) people.getRange(p.row, 2).setValue(hashPassword_(given));
  return { ok: true, email: p.email, row: p.row, ss: ss, people: people };
}

// ------------------------------------------------------------------ passwords

var HASH_PREFIX = 'pie1$';

function isHashed_(stored) {
  return String(stored).indexOf(HASH_PREFIX) === 0;
}

/** pie1$<salt>$<hex>: salted SHA-256, repeated. Checkable, never reversible. */
function hashPassword_(password, salt) {
  var s = salt || Utilities.getUuid().replace(/-/g, '');
  var bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, s + ':' + password, Utilities.Charset.UTF_8);
  for (var i = 1; i < HASH_ROUNDS; i++) bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, bytes);
  var hex = bytes.map(function (b) { var v = (b & 0xff).toString(16); return v.length === 1 ? '0' + v : v; }).join('');
  return HASH_PREFIX + s + '$' + hex;
}

/** An empty Password cell never lets anyone in. */
function passwordMatches_(stored, given) {
  if (!stored || !given) return false;
  if (!isHashed_(stored)) return stored === given;
  var parts = String(stored).split('$');
  return parts.length === 3 && hashPassword_(given, parts[1]) === stored;
}

function touch_(a, req) {
  a.people.getRange(a.row, 4, 1, 2).setValues([[new Date(), clip_(req.appVersion, 20)]]);
}

/** A usable email, lower case, or '' (it also becomes the person's tab name, so no / : ? * [ ] ' ). */
function cleanEmail_(s) {
  var e = key_(s);
  if (e.length < 6 || e.length > 80) return '';
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(e)) return '';
  if (/[\[\]\*\?\/\\:'"!,;<>()]/.test(e)) return '';
  return e;
}

function key_(s) {
  return String(s == null ? '' : s).replace(/\s+/g, '').toLowerCase();
}

function people_(sh) {
  var last = sh.getLastRow();
  if (last < 2) return [];
  return sh.getRange(2, 1, last - 1, 2).getValues().map(function (r, i) {
    return { row: i + 2, email: key_(r[0]), password: passwordText_(r[1]) };
  }).filter(function (p) { return p.email; });
}

/** A password typed into the Sheet by hand may come back as a number. */
function passwordText_(v) {
  if (v === null || v === undefined) return '';
  return String(v);
}

function findPerson_(sh, email) {
  var k = key_(email);
  if (!k) return null;
  var list = people_(sh);
  for (var i = 0; i < list.length; i++) if (list[i].email === k) return list[i];
  return null;
}

function peopleSheet_(ss) {
  var sh = ss.getSheetByName(PEOPLE);
  if (sh) return sh;
  var first = ss.getSheets();
  if (first.length === 1 && first[0].getName() === 'Sheet1' && first[0].getLastRow() === 0) {
    sh = first[0];
    sh.setName(PEOPLE);
  } else {
    sh = ss.insertSheet(PEOPLE, 0);
  }
  sh.getRange(1, 1, 1, PEOPLE_COLUMNS.length).setValues([PEOPLE_COLUMNS]).setFontWeight('bold');
  sh.setFrozenRows(1);
  // passwords stay exactly as typed: 0123 stays 0123
  sh.getRange('B2:B').setNumberFormat('@');
  sh.getRange('C2:D').setNumberFormat('dd mmm yyyy, h:mm am/pm');
  return sh;
}

function personSheet_(ss, name) {
  var sh = ss.getSheetByName(name);
  if (sh) return sh;
  sh = ss.insertSheet(name);
  sh.getRange(1, 1, 1, COLUMNS.length).setValues([COLUMNS]).setFontWeight('bold');
  sh.setFrozenRows(1);
  formatColumns_(sh);
  return sh;
}

function formatColumns_(sh) {
  sh.getRange('A2:A').setNumberFormat('dd mmm yyyy');
  sh.getRange('B2:B').setNumberFormat('@');
  try {
    sh.getRange('D2:D').setNumberFormat(INDIAN_AMOUNT);
  } catch (err) {
    sh.getRange('D2:D').setNumberFormat('#,##0.00');
  }
  sh.getRange('I2:I').setNumberFormat('dd mmm yyyy, h:mm am/pm');
  sh.getRange('J2:J').setNumberFormat('@');
}

/** The All tab: one formula that stacks every person's tab, newest first. */
function rebuildAll_(ss) {
  var names = people_(peopleSheet_(ss)).map(function (p) { return p.email; }).filter(function (n) { return !!ss.getSheetByName(n); });
  var all = ss.getSheetByName(ALL);
  if (!all) {
    all = ss.insertSheet(ALL, 1);
    all.getRange(1, 1, 1, COLUMNS.length).setValues([COLUMNS]).setFontWeight('bold');
    all.setFrozenRows(1);
    formatColumns_(all);
  }
  if (!names.length) return;
  var parts = names.map(function (n) { return "'" + n + "'!A2:J"; });
  all.getRange('A2').setFormula('=IFERROR(QUERY({' + parts.join(';') + '}, "select * where Col1 is not null order by Col1 desc, Col2 desc", 0), "")');
}

// ------------------------------------------------------------------ entries

/**
 * Applies the phone's queued changes (save = add or replace by id, delete = remove by id), then
 * sends back the person's entries from `from` on, so the phone matches the Sheet.
 * Every change carries its own id, so sending the same change twice never makes a second row.
 */
function sync_(req) {
  var a = auth_(req);
  if (!a.ok) return a;
  var ss = a.ss;
  var tz = ss.getSpreadsheetTimeZone();
  var sh = personSheet_(ss, a.email);
  var rows = readRows_(sh);
  var byId = {};
  rows.forEach(function (r) { byId[r.id] = r; });

  // the last change for each id wins
  var last = {};
  var order = [];
  (req.ops || []).forEach(function (op) {
    if (!op) return;
    var id = String(op.id || (op.entry && op.entry.id) || '').trim();
    if (!id) return;
    if (!(id in last)) order.push(id);
    if (op.op === 'delete') {
      last[id] = { del: true };
    } else if (op.op === 'save') {
      try {
        last[id] = { values: rowFor_(op.entry, id, a.email, tz) };
      } catch (err) {
        last[id] = { bad: String((err && err.message) || err) };
      }
    }
  });

  var appends = [];
  var deletes = [];
  var rejected = [];
  var saved = 0;
  var deleted = 0;
  order.forEach(function (id) {
    var f = last[id];
    var r = byId[id];
    if (!f) return;
    if (f.bad) { rejected.push({ id: id, error: f.bad }); return; }
    if (f.del) {
      if (r) { deletes.push(r.row); deleted++; }
      return;
    }
    if (r) sh.getRange(r.row, 1, 1, COLUMNS.length).setValues([f.values]);
    else appends.push(f.values);
    saved++;
  });
  if (appends.length) {
    var start = sh.getLastRow() + 1;
    ensureRows_(sh, start + appends.length - 1);
    sh.getRange(start, 1, appends.length, COLUMNS.length).setValues(appends);
  }
  deletes.sort(function (x, y) { return y - x; }).forEach(function (rowNum) {
    try {
      sh.deleteRow(rowNum);
    } catch (err) {
      // Sheets refuses to delete its last non-frozen row: blank it instead
      sh.getRange(rowNum, 1, 1, COLUMNS.length).clearContent();
    }
  });

  touch_(a, req);
  var from = /^\d{4}-\d{2}-\d{2}$/.test(String(req.from || '')) ? String(req.from) : '';
  var entries = readRows_(sh)
    .map(function (r) { return toEntry_(r, tz); })
    .filter(function (e) { return e && (!from || e.date >= from); });
  return { ok: true, email: a.email, saved: saved, deleted: deleted, rejected: rejected, from: from, entries: entries };
}

/** The person's rows. Rows typed by hand without an id (or with a copied id) get a fresh id written in. */
function readRows_(sh) {
  var last = sh.getLastRow();
  if (last < 2) return [];
  var values = sh.getRange(2, 1, last - 1, COLUMNS.length).getValues();
  var out = [];
  var seen = {};
  var fixes = [];
  for (var i = 0; i < values.length; i++) {
    var v = values[i];
    var blank = true;
    for (var c = 0; c < 9; c++) if (v[c] !== '' && v[c] !== null && v[c] !== undefined) { blank = false; break; }
    if (blank) continue;
    var id = String(v[9] == null ? '' : v[9]).trim();
    if (!id || seen[id]) {
      id = Utilities.getUuid();
      fixes.push({ row: i + 2, id: id });
    }
    seen[id] = true;
    out.push({ row: i + 2, id: id, values: v });
  }
  fixes.forEach(function (f) { sh.getRange(f.row, 10).setValue(f.id); });
  return out;
}

/** A Sheet row as the app sees it, or null when the date or amount cannot be read (the row stays in the Sheet). */
function toEntry_(r, tz) {
  var v = r.values;
  var date = dateText_(v[0], tz);
  var amount = toNumber_(v[3]);
  if (!date || !(amount > 0)) return null;
  return {
    id: r.id,
    date: date,
    time: timeText_(v[1], tz),
    type: String(v[2]).trim().toLowerCase() === 'income' ? 'Income' : 'Expense',
    amount: round2_(amount),
    category: String(v[4] == null ? '' : v[4]).trim() || 'Other',
    paidVia: String(v[5] == null ? '' : v[5]).trim(),
    note: String(v[6] == null ? '' : v[6]).trim(),
    loggedAt: v[8] instanceof Date ? v[8].getTime() : 0
  };
}

/** The row to write for one entry from the phone. Throws when the date or amount is impossible. */
function rowFor_(e, id, person, tz) {
  if (!e) throw new Error('missing entry');
  var date = String(e.date || '');
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('bad date: ' + date);
  var amount = Number(e.amount);
  if (!(amount > 0) || amount > MAX_AMOUNT) throw new Error('bad amount: ' + e.amount);
  var time = /^\d{2}:\d{2}$/.test(String(e.time || '')) ? String(e.time) : '';
  var loggedAt = Number(e.loggedAt);
  return [
    Utilities.parseDate(date, tz, 'yyyy-MM-dd'),
    time,
    e.type === 'Income' ? 'Income' : 'Expense',
    round2_(amount),
    text_(clip_(e.category, 40) || 'Other'),
    text_(clip_(e.paidVia, 30)),
    text_(clip_(e.note, 200)),
    person,
    new Date(loggedAt > 0 ? loggedAt : Date.now()),
    id
  ];
}

function ensureRows_(sh, lastRowNeeded) {
  var max = sh.getMaxRows();
  if (lastRowNeeded > max) sh.insertRowsAfter(max, lastRowNeeded - max);
}

function clip_(s, n) {
  return String(s == null ? '' : s).replace(/\s+/g, ' ').trim().slice(0, n);
}

/** Text that starts like a formula is stored as plain text. */
function text_(s) {
  return /^[=+\-@]/.test(s) ? "'" + s : s;
}

function round2_(x) {
  return Math.round(x * 100) / 100;
}

function toNumber_(v) {
  if (typeof v === 'number') return v;
  var s = String(v == null ? '' : v).replace(/[^0-9.]/g, '');
  return s ? Number(s) : NaN;
}

function dateText_(v, tz) {
  if (v instanceof Date) return isNaN(v.getTime()) ? '' : Utilities.formatDate(v, tz, 'yyyy-MM-dd');
  if (typeof v === 'number' && v > 20000 && v < 80000) {
    // a date the Sheet shows as a plain number (days since 30 Dec 1899)
    return new Date(Math.round((v - 25569) * 86400000)).toISOString().slice(0, 10);
  }
  var s = String(v == null ? '' : v).trim();
  var m = s.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/);
  if (m) return m[1] + '-' + pad2_(m[2]) + '-' + pad2_(m[3]);
  m = s.match(/^(\d{1,2})[\/\-.](\d{1,2})[\/\-.](\d{4})$/);   // typed the Indian way: day first
  if (m) return m[3] + '-' + pad2_(m[2]) + '-' + pad2_(m[1]);
  return '';
}

function timeText_(v, tz) {
  if (v instanceof Date) return isNaN(v.getTime()) ? '' : Utilities.formatDate(v, tz, 'HH:mm');
  var m = String(v == null ? '' : v).match(/(\d{1,2}):(\d{2})/);
  return m ? pad2_(m[1]) + ':' + m[2] : '';
}

function pad2_(x) {
  var s = String(x);
  return s.length < 2 ? '0' + s : s;
}
