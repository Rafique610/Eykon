# Security Invariants

Rules for credentials, database access, and secrets management.

## Credentials

- **Never** hardcode credentials anywhere — not in code, config files, Docker, or scripts.
- All secrets sourced from `.env` / `.env.local` via Pydantic `Settings`.
- Docker Compose references `${VAR}` syntax, never inline values.

## Environment Variables

- Never use `os.getenv()` directly. Always route through `Settings` class in `src/config.py`.
- Env prefix: `MEMORY_`.
- `.env.example` documents all available variables with safe defaults.

## Database Security

- Parameterized queries only (`?` placeholders). Never string-interpolate SQL.
- SQLite file at `data/memories.db` — not committed to git.
- Never use destructive migration (`fallbackToDestructiveMigration` in Room, or dropping tables on upgrade). Every database version bump ships a migration; a missing one must fail loudly on open, never erase user data (EYKO-183, 3 Dec 2026).
- User data stays on the device: no cloud backup or device transfer of app data (`allowBackup="false"`, every domain excluded in the backup and data extraction rules; EYKO-181, 3 Dec 2026).

## Error Handling

- Never leak sensitive info in error messages or logs.
- Fail secure — if authentication/authorization fails, deny by default.

## Secrets in Output

- Never expose credentials in terminal output, UI, or API responses, even for local/test credentials.
