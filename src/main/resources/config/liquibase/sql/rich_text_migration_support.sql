-- Shared objects for the migrate_*_to_html.sql scripts. Run in the same session before them.

-- Values before and after the conversion. ops/rich-text/restore-plain-text.sql restores from it.
-- The copies contain personal data; ops/rich-text/drop-backup.sql removes them after the retention period.
CREATE TABLE IF NOT EXISTS rich_text_migration_backup (
    table_name varchar(63) NOT NULL,
    column_name varchar(63) NOT NULL,
    row_id bigint NOT NULL,
    status varchar(64) NOT NULL,
    original_value text,
    migrated_value text,
    migrated_at timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (table_name, column_name, row_id)
);

-- Generic conversion for rows outside the reviewed rules. It keeps the text as the old application
-- showed it: markup stays literal, line breaks, blank lines and spaces are kept. Other characters,
-- including control characters and symbols the PDF fonts lack, are kept unchanged; the PDF text
-- validation reports them as it did before the migration.
CREATE OR REPLACE FUNCTION pg_temp.rich_text_plain_to_html(source text) RETURNS text
    LANGUAGE sql IMMUTABLE AS
$function$
    WITH normalized AS (
        -- Four spaces per tab keep indentation. Column alignment is not guaranteed.
        SELECT replace(regexp_replace(source, U&'\000D\000A|[\000D\0085\2028\2029]', E'\n', 'g'), E'\t', '    ') AS text
    ), lines AS (
        SELECT ln.line, ln.line_no, count(*) OVER () AS line_count
        FROM normalized
        CROSS JOIN LATERAL string_to_table(normalized.text, E'\n') WITH ORDINALITY AS ln(line, line_no)
    )
    -- string_to_table returns no rows for an empty value; keep it empty instead of NULL.
    SELECT coalesce('<p>' || string_agg(
               CASE
                   WHEN line = '' AND line_no IN (1, line_count) THEN '&nbsp;'
                   ELSE coalesce((
                       SELECT string_agg(
                           CASE
                               WHEN left(piece[1], 1) <> ' ' THEN
                                   replace(replace(replace(piece[1], '&', '&amp;'), '<', '&lt;'), '>', '&gt;')
                               WHEN piece_no IN (1, piece_count) THEN repeat('&nbsp;', length(piece[1]))
                               ELSE repeat('&nbsp;', length(piece[1]) - 1) || ' '
                           END, '' ORDER BY piece_no
                       )
                       FROM (
                           SELECT piece, piece_no, count(*) OVER () AS piece_count
                           FROM regexp_matches(line, '([^ ]+| +)', 'g') WITH ORDINALITY AS found(piece, piece_no)
                       ) AS tokens
                   ), '')
               END, '<br />' ORDER BY line_no
           ) || '</p>', CASE WHEN source IS NOT NULL THEN '' END)
    FROM lines
$function$;

-- The field conversions first shipped as separate changesets. Skip a field that one of them
-- already converted, otherwise its HTML would be escaped a second time.
CREATE OR REPLACE FUNCTION pg_temp.rich_text_field_already_migrated(changeset_id text) RETURNS boolean
    LANGUAGE plpgsql AS
$function$
DECLARE
    applied boolean;
BEGIN
    IF to_regclass('databasechangelog') IS NULL THEN
        RETURN false;
    END IF;
    EXECUTE 'SELECT EXISTS (SELECT 1 FROM databasechangelog WHERE id = $1 AND filename LIKE $2)'
        INTO applied
        USING changeset_id, '%config/liquibase/changelog/' || changeset_id || '\_migrate\_%';
    RETURN applied;
END;
$function$;
