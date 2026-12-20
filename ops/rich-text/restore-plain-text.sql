-- psql -f ops/rich-text/restore-plain-text.sql
-- Undoes changeset 20261218090000 (rich-text conversion of 21 columns) before rolling back to an
-- application version without the rich-text editor. Run it while the application is stopped.
-- It restores only a database in which nothing was written to these columns after the migration:
-- any new, edited or newly filled value aborts the script without changes. After that, restore the
-- database snapshot taken before the release or fix forward; mixed data cannot be undone here.
-- On success the conversion is fully undone: the changelog row and the backup table are removed, so
-- the next deployment of the rich-text version converts the restored plain text again.
\set ON_ERROR_STOP on
BEGIN;

DO $$
DECLARE
    target record;
    written bigint;
    first_id bigint;
    problems text := '';
    restored bigint;
BEGIN
    IF to_regclass('rich_text_migration_backup') IS NULL THEN
        RAISE EXCEPTION 'Rich-text restore: rich_text_migration_backup is missing';
    END IF;

    FOR target IN
        SELECT * FROM (VALUES
            ('koejakson_aloituskeskustelu', 'koejakson_osaamistavoitteet'),
            ('koejakson_valiarviointi', 'kehittamistoimenpiteet'),
            ('koejakson_valiarviointi', 'vahvuudet'),
            ('koulutusjakso', 'muut_osaamistavoitteet'),
            ('koulutussuunnitelma', 'elamankentta'),
            ('koulutussuunnitelma', 'motivaatiokirje'),
            ('koulutussuunnitelma', 'opiskelu_ja_tyohistoria'),
            ('koulutussuunnitelma', 'osaamisen_kartuttaminen'),
            ('koulutussuunnitelma', 'tulevaisuuden_visiointi'),
            ('koulutussuunnitelma', 'vahvuudet'),
            ('paivakirjamerkinta', 'reflektio'),
            ('seurantajakso', 'erikoisalan_tyoskentelyvalmiudet'),
            ('seurantajakso', 'jatkotoimet_ja_raportointi'),
            ('seurantajakso', 'kouluttajan_arvio'),
            ('seurantajakso', 'lisahuomioita'),
            ('seurantajakso', 'oma_arviointi'),
            ('seurantajakso', 'seuraavan_jakson_tavoitteet'),
            ('suoritemerkinta', 'lisatiedot'),
            ('suoritusarviointi', 'sanallinen_arviointi'),
            ('suoritusarviointi', 'sanallinen_itsearviointi'),
            ('valmistumispyynto', 'selvitys_vanhentuneista_suorituksista')
        ) AS columns(table_name, column_name)
        ORDER BY table_name, column_name
    LOOP
        EXECUTE format('LOCK TABLE %I IN SHARE ROW EXCLUSIVE MODE', target.table_name);
        -- A converted row must still hold its converted value. A row without a backup must still be
        -- empty or blank: the migration left those unchanged, so any text in them was written later.
        EXECUTE format(
            'SELECT count(*), min(entry.id)
             FROM %1$I AS entry
             LEFT JOIN rich_text_migration_backup AS backup
                 ON backup.table_name = $1 AND backup.column_name = $2 AND backup.row_id = entry.id
             WHERE CASE WHEN backup.row_id IS NOT NULL
                            THEN entry.%2$I IS DISTINCT FROM backup.migrated_value
                        ELSE btrim(coalesce(entry.%2$I, ''''), E'' \t\r\n'' || chr(160) || chr(8239)) <> ''''
                   END',
            target.table_name, target.column_name
        ) INTO written, first_id USING target.table_name, target.column_name;
        IF written > 0 THEN
            problems := problems || format(' %s.%s=%s (first id %s)', target.table_name, target.column_name, written, first_id);
        END IF;
    END LOOP;

    IF problems <> '' THEN
        RAISE EXCEPTION 'Rich-text restore aborted, values were written after the migration:%', problems;
    END IF;

    FOR target IN
        SELECT DISTINCT table_name, column_name FROM rich_text_migration_backup ORDER BY table_name, column_name
    LOOP
        EXECUTE format(
            'UPDATE %1$I AS entry SET %2$I = backup.original_value
             FROM rich_text_migration_backup AS backup
             WHERE backup.table_name = $1 AND backup.column_name = $2 AND backup.row_id = entry.id',
            target.table_name, target.column_name
        ) USING target.table_name, target.column_name;
        GET DIAGNOSTICS restored = ROW_COUNT;
        RAISE NOTICE 'Rich-text restore %.%: restored=%', target.table_name, target.column_name, restored;
    END LOOP;

    DELETE FROM databasechangelog
    WHERE id = '20261218090000' AND filename LIKE '%20261218090000\_migrate\_rich\_text\_fields\_to\_html.xml';
    DROP TABLE rich_text_migration_backup;
END;
$$;

COMMIT;
