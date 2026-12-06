# 3J & D Construction — Android APK plan

Native Android app for the 3J & D Construction cost portal, built the same way as the
Load and Loan Recorder APK: Kotlin + Jetpack Compose, an offline Room database that syncs with the
website, biometric unlock, and self-updates published to the website.

## Assumptions (edit these lines if any is wrong)

- Same accounts as the website (`users` table). An `admin` sees everything; `staff` sees what the
  website already lets staff see (payroll and loans pages are admin-only on the web, so in the app too).
- Every module on the website comes to the app: Dashboard, Projects (+ project detail), Income,
  Expenses, Materials, Workers, Payroll (regular + OT, payroll report PDF), Cash advances, Loans
  (+ repayments), Clients, Reports, Settings (read-only company profile).
- The phone keeps a full copy of the data (a few thousand rows), so every screen works offline.
  Records added offline upload when the phone is online again.
- If the same record is edited on the phone and on the website, the newest edit wins.
- Money stays in PHP pesos with 2 decimals (server `DECIMAL`, phone stores centavos as `Long`).
- Package `com.jcm.threejd`, app name "3J&D Construction", minSdk 26, same keystore setup as the
  Loan Recorder (`android/keystore.properties`, not committed).
- Updates: new APKs are published to `https://3jdcs.strucexpro.com` with `tools/publish-apk.ps1`
  (SSH to the same Hostinger account as the Loan Recorder); phones are offered the update.

## How sync works with the existing website

The website keeps its integer IDs, session login and every page exactly as they are. Sync is added
beside them:

- Every synced table gets three columns, added by a safe migration (never drops anything):
  - `uuid CHAR(36) NOT NULL DEFAULT (UUID())` — the record's identity on the phone. Rows created
    on the website get one automatically, so no web form changes.
  - `updated_at DATETIME(3) ... ON UPDATE CURRENT_TIMESTAMP(3)` — stamped by the database on every
    edit, so no web endpoint changes.
  - Existing rows are back-filled with UUIDs once.
- Deletes on the website write a row to `sync_tombstones` (entity, uuid, deleted_at) through one
  shared helper called from each DELETE handler, so phones learn about deletions.
- `GET /api/v1/sync/pull?since=<cursor>` returns every row changed after the cursor plus the
  tombstones; the phone stores the new cursor.
- `POST /api/v1/sync/push` applies records made on the phone, keyed by their UUID, so a retry never
  double-posts. Each entity's push handler applies the same rules as the website (for example a
  loan repayment can never exceed the outstanding balance).
- Phone login: `POST /api/v1/auth/login` returns a long-lived device token (only its SHA-256 hash is
  stored in `api_tokens`); biometric unlock protects it on the phone, as in the Loan Recorder.
- `GET /api/v1/app/latest` + `/api/v1/app/download` serve the newest APK from
  `storage/app-updates/` (outside the deployed code, so website updates never touch it).

Migrations live in `migrations/NNN_name.sql` and run with `php bin/migrate.php`, which backs the
database up first and refuses any file containing DROP TABLE, DROP COLUMN or TRUNCATE. `schema.sql`
stays for brand-new installs only.

## Phases

1. **Server sync foundation** — migration runner + backup, sync columns and back-fill,
   `sync_tombstones`, `api_tokens`, tombstone helper in every DELETE, `/api/v1` auth, pull sync,
   app-update endpoints, `bin/publish-apk.php`. Tested on XAMPP, then deployed.
2. **Android skeleton** — Gradle project copied from the Loan Recorder setup, login + biometric lock,
   Room database mirroring the synced tables, background pull sync, self-update, Dashboard and
   read-only Projects / Expenses / Income lists.
3. **Field entry screens** — Add/Edit Expense (with the material-list auto-fill), Materials, Income,
   Projects + project detail, push sync for these.
4. **Labour** — Workers, Payroll (regular + OT, period report PDF saved to the phone), Cash advances,
   Loans + repayments (repayment cap enforced on the phone and the server).
5. **Rest + release** — Clients, Reports, Settings, sync status badge, signed release APK,
   `tools/publish-apk.ps1`, first published version.

## Updating without losing data

- Website: run `php bin/migrate.php` after each update; it only adds tables/columns.
- API: `/api/v1` only ever gains fields; an older app keeps syncing after a website update.
- App: every release is signed with the same keystore and has a higher `versionCode`; Room uses
  explicit migrations with exported schemas, never destructive fallback. Unsent records survive an
  app update and upload after it.
