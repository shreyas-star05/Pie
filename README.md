# Pie

A simple family money log. Each person notes every payment in a few taps, and it goes straight into one
Google Sheet: one tab per person, plus an **All** tab with everyone together for analysis later.

## 1. Set up the Sheet (once, on a computer)

1. Make a new Google Sheet, for example "Pie family money".
2. **Extensions > Apps Script**. Delete what is there, paste in everything from `apps-script/Code.gs`
   (each release also has it as `Pie-Sheet-script.gs`), and press **Save**.
3. **Deploy > New deployment**. Click the gear and choose **Web app**.
   - Execute as: **Me**
   - Who has access: **Anyone**
   - Press **Deploy**.
4. Google asks for permission. Press **Authorize access**, pick your account, then **Advanced > Go to … (unsafe) > Allow**.
   The script only asks to edit this one Sheet: no Drive, Gmail or outside websites.
5. Copy the **Web app URL** (it ends in `/exec`) into `pie.properties` as `sheetUrl=...` and push.
   GitHub builds a `Pie.apk` with the link inside, so nobody ever types it.

To check it works, open that link in a browser: it should show `{"ok":true,"app":"pie",...}`.

## 2. On each phone

1. Install `Pie.apk` from the latest release.
2. Type an email and a new password just for Pie, press **Continue**, then **Yes, make it**.

That is all anyone sees. Their tab (named by their email) appears in the Sheet, and their email and
password go into the **People** tab, so you can help if they forget.

Long-press the Pie icon for **Add expense**, **Add income** and **History**. Settings can also put an
"Add expense" icon on the home screen.

## The Sheet

| Tab | What is in it |
| --- | --- |
| People | Email, Password, Joined, Last sync, App version |
| All | Everyone's entries, newest first (a formula: don't type in it) |
| *email* | Date, Time, Type, Amount, Category, Paid via, Note, Person, Logged at, ID |

- You can fix a row right in the Sheet: the phone picks up the change on its next sync.
- A row typed into a person's tab by hand gets an ID and shows up on their phone too.
- Deleting a row in the Sheet removes it from the phone. Deleting in the app removes the row from the Sheet.
- Changing someone's password in **People** makes their phone ask for it again. Nothing on the phone is lost.
- To stop new people joining: change `ALLOW_NEW_PEOPLE = true` to `false` at the top of the script, then redeploy (below).
- Menu **Pie > Refresh the All tab** rebuilds the All formula if you rename or remove a tab.

## Updating the script later

**Deploy > Manage deployments**, the pencil, **Version: New version**, **Deploy**. The link stays the same,
so the phones need nothing. (A brand-new deployment gets a new link, which means a new APK.)

## Getting the numbers right

- The amount shows in words under it ("One thousand two hundred fifty rupees") so an extra zero stands out.
- The Save button reads back exactly what will be saved: `Save ₹1,250 · Groceries · UPI`.
- ₹10,000 or more asks "Is this right?" once. The same amount and category again within 3 minutes asks before saving twice.
- `+` and `−` on the keypad add up a bill: `120 + 45` saves ₹165.
- With no internet, entries wait on the phone (⏳) and go up by themselves later, even if Pie is closed.
- Every entry has its own ID, so a retry never makes a second row.
- An evening reminder (9:30 PM, changeable) rings only on days nothing was logged.

## Building

Every push to `main` runs on GitHub: the Sheet script's tests (`apps-script/test/run.js`, the real script on
in-memory Sheets), the core checks, a signed `Pie.apk` published as a release, and an emulator tap-through of
every flow against the real script. Screenshots and logs land on the `ci-results-ui` branch, build logs on
`ci-results-build`. The signing key `app/pie.jks` stays the same, so each new APK installs over the old one and keeps the data.
