-- psql -f ops/rich-text/drop-backup.sql
-- Removes the copies of the pre-migration values made by changeset 20261218090000. The table holds
-- personal data (diary entries, assessments, training plans): run this once the agreed retention period
-- has passed and restore-plain-text.sql is no longer needed. Review the fallback rows before that:
--   SELECT table_name, column_name, row_id, status FROM rich_text_migration_backup WHERE status LIKE 'fallback:%';
\set ON_ERROR_STOP on
BEGIN;
DROP TABLE IF EXISTS rich_text_migration_backup;
COMMIT;
