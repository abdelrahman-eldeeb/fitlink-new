#!/usr/bin/env bash
#
# Runs backfill_late_cancellation_compensation.sql against the FitLink dev DB.
#
#   ./backfill_late_cancellation_compensation.sh            # dry run, always rolls back
#   ./backfill_late_cancellation_compensation.sh --commit   # applies it for real
#
# Dry run prints the same before/after preview the real run does, then throws
# the transaction away — use it to confirm the numbers before committing.
#
# RUN THE --commit FORM EXACTLY ONCE. The backfill is not idempotent.
#
# Password: psql prompts for it. To skip the prompt, export PGPASSWORD yourself
# before running. It is deliberately not stored in this file.

set -euo pipefail

DB_HOST="${PGHOST:-localhost}"
DB_PORT="${PGPORT:-5434}"
DB_NAME="${PGDATABASE:-deeebb}"
DB_USER="${PGUSER:-postgres}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SQL_FILE="$SCRIPT_DIR/backfill_late_cancellation_compensation.sql"

# Postgres.app does not put psql on PATH.
PSQL="$(command -v psql || true)"
if [[ -z "$PSQL" ]]; then
  for candidate in /Applications/Postgres.app/Contents/Versions/latest/bin/psql \
                   /opt/homebrew/opt/libpq/bin/psql \
                   /usr/local/bin/psql; do
    [[ -x "$candidate" ]] && PSQL="$candidate" && break
  done
fi
if [[ -z "$PSQL" ]]; then
  echo "error: psql not found. Install it, or add Postgres.app's bin directory to PATH." >&2
  exit 1
fi

[[ -f "$SQL_FILE" ]] || { echo "error: $SQL_FILE not found" >&2; exit 1; }

if [[ "${1:-}" == "--commit" ]]; then
  FINAL="COMMIT"
  echo ">> APPLYING the backfill to $DB_NAME@$DB_HOST:$DB_PORT — run this once only."
else
  FINAL="ROLLBACK"
  echo ">> DRY RUN against $DB_NAME@$DB_HOST:$DB_PORT — nothing will be saved."
  echo ">> Re-run with --commit to apply."
fi
echo

# ON_ERROR_STOP makes any failure abort before the COMMIT is reached.
{
  echo "BEGIN;"
  cat "$SQL_FILE"
  echo "$FINAL;"
} | "$PSQL" -v ON_ERROR_STOP=1 \
            -h "$DB_HOST" -p "$DB_PORT" -d "$DB_NAME" -U "$DB_USER"

echo
if [[ "$FINAL" == "COMMIT" ]]; then
  echo ">> Done. Restart the backend so it reads the updated balances."
else
  echo ">> Rolled back. No changes were made."
fi
