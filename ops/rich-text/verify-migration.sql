-- psql -X -f ops/rich-text/verify-migration.sql
-- Run before migration to capture per-field counts and again immediately after it, before edits.
-- Uses one read-only snapshot and reports counts and identifiers without printing content.
\set ON_ERROR_STOP on
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

SELECT EXISTS (
           SELECT 1 FROM databasechangelog
           WHERE id = '20261218090000'
             AND filename LIKE '%20261218090000\_migrate\_rich\_text\_fields\_to\_html.xml'
       ) AS changeset_applied,
       to_regclass('rich_text_migration_backup') IS NOT NULL AS backup_exists
\gset

\echo Changeset 20261218090000 applied: :changeset_applied
\echo Backup table exists: :backup_exists

SELECT :'changeset_applied'::boolean <> :'backup_exists'::boolean AS inconsistent_state
\gset
\if :inconsistent_state
DO $$
BEGIN
    RAISE EXCEPTION 'Expected both changeset 20261218090000 and rich_text_migration_backup, or neither';
END;
$$;
\endif

WITH targets(table_name, column_name, legacy_id) AS (
    VALUES
        ('koejakson_aloituskeskustelu', 'koejakson_osaamistavoitteet', '20261213165000'),
        ('koejakson_valiarviointi', 'kehittamistoimenpiteet', '20261216121000'),
        ('koejakson_valiarviointi', 'vahvuudet', '20261216115200'),
        ('koulutusjakso', 'muut_osaamistavoitteet', '20261212163000'),
        ('koulutussuunnitelma', 'elamankentta', '20261213103500'),
        ('koulutussuunnitelma', 'motivaatiokirje', '20261213110000'),
        ('koulutussuunnitelma', 'opiskelu_ja_tyohistoria', '20261212184700'),
        ('koulutussuunnitelma', 'osaamisen_kartuttaminen', '20261213090400'),
        ('koulutussuunnitelma', 'tulevaisuuden_visiointi', '20261212195300'),
        ('koulutussuunnitelma', 'vahvuudet', '20261212193400'),
        ('paivakirjamerkinta', 'reflektio', '20261212090000'),
        ('seurantajakso', 'erikoisalan_tyoskentelyvalmiudet', '20261214135500'),
        ('seurantajakso', 'jatkotoimet_ja_raportointi', '20261214142900'),
        ('seurantajakso', 'kouluttajan_arvio', '20261214091500'),
        ('seurantajakso', 'lisahuomioita', '20261216105000'),
        ('seurantajakso', 'oma_arviointi', '20261214191000'),
        ('seurantajakso', 'seuraavan_jakson_tavoitteet', '20261216112600'),
        ('suoritemerkinta', 'lisatiedot', '20261212170000'),
        ('suoritusarviointi', 'sanallinen_arviointi', '20261213173000'),
        ('suoritusarviointi', 'sanallinen_itsearviointi', '20261213183000'),
        ('valmistumispyynto', 'selvitys_vanhentuneista_suorituksista', '20261217141600')
), fields AS (
    SELECT targets.*,
           EXISTS (
               SELECT 1 FROM databasechangelog
               WHERE id = legacy_id
                 AND filename LIKE '%config/liquibase/changelog/' || legacy_id || '\_migrate\_%'
           ) AS legacy_applied,
           format(
               'btrim(coalesce(entry.%I, ''''), E'' \t\r\n'' || chr(160) || chr(8239)) <> ''''',
               column_name
           ) AS has_text
    FROM targets
)
SELECT string_agg(
    format(
        $query$
        SELECT %1$L AS table_name,
               %2$L AS column_name,
               %3$L::boolean AS legacy_changeset_applied,
               count(*) FILTER (WHERE %4$s) AS nonblank_current%5$s
        FROM %1$I AS entry%6$s
        $query$,
        table_name, column_name, legacy_applied, has_text,
        CASE WHEN :'changeset_applied'::boolean THEN format(
            $counts$,
               count(backup.row_id) AS backed_up,
               count(*) FILTER (
                   WHERE entry.id IS NOT NULL AND backup.row_id IS NOT NULL
                     AND entry.%1$I IS DISTINCT FROM backup.migrated_value
               ) AS mismatched,
               count(*) FILTER (WHERE entry.id IS NULL AND backup.row_id IS NOT NULL) AS missing_rows,
               count(*) FILTER (WHERE backup.row_id IS NULL AND %2$s) AS nonblank_without_backup
            $counts$, column_name, has_text
        ) ELSE '' END,
        CASE WHEN :'changeset_applied'::boolean THEN format(
            $join$
            FULL JOIN (
                SELECT row_id, migrated_value
                FROM rich_text_migration_backup
                WHERE table_name = %1$L AND column_name = %2$L
            ) AS backup ON backup.row_id = entry.id
            $join$, table_name, column_name
        ) ELSE '' END
    ),
    E'\nUNION ALL\n' ORDER BY table_name, column_name
) || ' ORDER BY table_name, column_name' AS report_sql
FROM fields
\gexec

\if :changeset_applied
SELECT table_name, column_name, row_id, status
FROM rich_text_migration_backup
WHERE status LIKE 'fallback:%'
ORDER BY table_name, column_name, row_id;
\endif

COMMIT;
