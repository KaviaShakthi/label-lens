# Moving Label Lens data from H2 to MySQL

The backend now uses **MySQL 8** with **Flyway** (schema in
`label-lens-backend/src/main/resources/db/migration/V1__baseline_schema.sql`; Hibernate only validates).
Your existing H2 file (`label-lens-backend/data/labellens.mv.db`) is **not deleted or modified**: the
migrator opens it read-only and copies the rows once into an empty MySQL database.

## What is copied

| H2 table | MySQL | Notes |
|---|---|---|
| `app_users` | same ids | BCrypt hashes are copied, so users keep their passwords |
| `user_profiles` | same ids | all preference lists |
| `auth_tokens` | same ids | hashed sessions; add `--skip-sessions` to make everyone sign in again |
| `scan_history` | same ids | includes the 7 pre-upgrade scans that have no owner (`user_id` NULL); they are kept but not shown in the app |
| (new) `label_extractions` | empty | OCR/vision upload results, created by Flyway |

Timestamps stored by H2 without a zone are interpreted in `--source-zone` (default: this computer's zone)
and written as UTC. Row counts are verified per table at the end. The copy runs in one transaction:
if anything fails, nothing is committed.

## 1. Prepare MySQL (once)

```sql
CREATE DATABASE labellens CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'labellens'@'localhost' IDENTIFIED BY '<choose a strong password>';
GRANT ALL PRIVILEGES ON labellens.* TO 'labellens'@'localhost';
```

Flyway needs to create tables, indexes and foreign keys in this schema; `ALL` on this one schema is the simplest grant.

## 2. Stop the old backend and back up

The H2 file must not be open in another process. Copy `label-lens-backend\data\` somewhere safe first.

## 3. Dry run, then copy

Run from `label-lens-backend`. Put the connection in environment variables so the password does not end up in
your shell history (the migrator reads `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`):

```powershell
cd label-lens-backend
$env:DB_URL = "jdbc:mysql://localhost:3306/labellens?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&characterEncoding=UTF-8"
$env:DB_USERNAME = "labellens"
$env:DB_PASSWORD = Read-Host "MySQL password"

# Dry run: prints the source row counts, writes nothing
.\mvnw.cmd -q test-compile exec:java "-Dexec.mainClass=com.labellens.label_lens_backend.migration.H2ToMySqlMigrator" "-Dexec.args=--h2-file=./data/labellens --dry-run"

# Copy (applies the Flyway schema first, refuses to run if the target tables already contain data)
.\mvnw.cmd -q test-compile exec:java "-Dexec.mainClass=com.labellens.label_lens_backend.migration.H2ToMySqlMigrator" "-Dexec.args=--h2-file=./data/labellens --source-zone=Asia/Kolkata"
```

Options: `--h2-file=<path without .mv.db>`, `--mysql-url/--mysql-user/--mysql-password` (instead of the
environment variables), `--source-zone=<IANA zone>`, `--skip-sessions`, `--dry-run`.

Expected end of the output:

```
Verification:
  app_users      source=7      copied=7      target=7      OK
  user_profiles  source=6      copied=6      target=6      OK
  auth_tokens    source=9      copied=9      target=9      OK
  scan_history   source=12     copied=12     target=12     OK
Migration completed successfully. The H2 file was not modified.
```

(The counts are the ones from your current H2 file, measured on a copy of it during testing.)

## 4. Check

```sql
SELECT version, description, success FROM flyway_schema_history;
SELECT COUNT(*) FROM app_users;
SELECT COUNT(*) FROM scan_history WHERE user_id IS NOT NULL;
```

Then start the backend (`.\mvnw.cmd spring-boot:run`) and sign in with an existing account: your profile
and history should be there.

## Re-running and rolling back

* The migrator never writes into non-empty tables, so it cannot create duplicates. To start over, drop and
  recreate the `labellens` database and run step 3 again.
* The H2 file is unchanged. Going back means running the previous version of the application against it.

## Optional clean-up

Six of the seven H2 accounts are test accounts created while testing the first upgrade (all `@example.com`).
After migrating you can remove them and everything they own (profiles, sessions, scans and uploads are
deleted by `ON DELETE CASCADE`):

```sql
SELECT id, email, created_at FROM app_users WHERE email LIKE '%@example.com';
DELETE FROM app_users WHERE email LIKE '%@example.com';
```

## Production databases

Use TLS and do not allow public key retrieval, for example
`jdbc:mysql://<host>:3306/labellens?sslMode=VERIFY_IDENTITY&connectionTimeZone=UTC&characterEncoding=UTF-8`.
Give the application user rights on its own schema only. Flyway runs automatically at startup;
`spring.flyway.clean-disabled=true` is set in the `prod` profile.
