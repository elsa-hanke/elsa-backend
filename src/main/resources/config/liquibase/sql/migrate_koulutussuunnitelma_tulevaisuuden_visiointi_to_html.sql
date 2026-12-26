-- Convert legacy future visions using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261212195300') THEN
        RAISE NOTICE 'Training plan future vision migration skipped: changeset 20261212195300 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE koulutussuunnitelma IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE koulutussuunnitelma_tulevaisuuden_visiointi_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2756\27A2\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD])'
                   AS unicode_pattern
    ), source AS MATERIALIZED (
        SELECT id, tulevaisuuden_visiointi AS original,
               regexp_replace(tulevaisuuden_visiointi, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM koulutussuunnitelma
    ), prepared AS MATERIALIZED (
        SELECT src.*,
               CASE
                   -- Preserve distinct line-start markers using glyphs supported in PDF output.
                   WHEN id = 8489 AND md5(normalized) = '0779f7eea356773691e50ddc64200874'
                       THEN regexp_replace(
                           regexp_replace(normalized, U&'^([ \0009]*)\2756(?=[ \0009])', E'\\1' || '♦', 'gn'),
                           U&'^([ \0009]*)\27A2(?=[ \0009])', E'\\1' || '→', 'gn'
                       )
                   ELSE normalized
               END AS render_text
        FROM source src
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT src.id, ln.line_no,
               CASE
                   WHEN strpos(ln.line, E'\t') = 0 THEN ln.line
                   -- This reviewed list uses a) through d) and a. as its item markers.
                   WHEN src.id = 8640 AND md5(src.normalized) = '38c1afe5e02b81bdb177e2ff37225e48' THEN
                       repeat(' ', indent.spaces) || regexp_replace(
                           body.text, E'^([a-d][)]|a[.]) *\t *(?=[^ \t])', E'\\1 '
                       )
                   ELSE repeat(' ', indent.spaces) || regexp_replace(
                       body.text, E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])', E'\\1 '
                   )
               END AS line
        FROM prepared src
        CROSS JOIN LATERAL string_to_table(src.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        CROSS JOIN LATERAL (
            SELECT CASE WHEN ln.line ~ E'^[ \t]*\t[ \t]*$' THEN ''
                        ELSE regexp_replace(ln.line, E'\t[ \t]*$', '') END AS text
        ) AS clean
        CROSS JOIN LATERAL (
            SELECT substring(clean.text FROM E'^[ \t]*') AS prefix, ltrim(clean.text, E' \t') AS text
        ) AS body
        CROSS JOIN LATERAL (
            -- Preserve the visual indentation with the verified four-column tab stops.
            SELECT length(substring(body.prefix FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(body.prefix, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent
        WHERE strpos(src.render_text, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS html_source
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.html_source, src.render_text) AS html_source,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN render_text ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN strpos(t.html_source, E'\t') > 0 THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM prepared src LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) + 1 AS line_count
        FROM classified c
        CROSS JOIN LATERAL string_to_table(c.html_source, E'\n') WITH ORDINALITY AS ln(line, line_no)
        WHERE c.status = 'ready'
    ), rendered AS MATERIALIZED (
        SELECT l.id, '<p>' || string_agg(
                   CASE
                       WHEN l.line = '' AND l.line_no IN (1, l.line_count) THEN '&nbsp;'
                       WHEN l.line ~ '(^ | $|  )' THEN (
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
                               FROM regexp_matches(l.line, '([^ ]+| +)', 'g') WITH ORDINALITY AS found(piece, piece_no)
                           ) AS tokens
                       )
                       ELSE replace(replace(replace(l.line, '&', '&amp;'), '<', '&lt;'), '>', '&gt;')
                   END, '<br />' ORDER BY l.line_no
               ) || '</p>' AS proposed_html
        FROM ready_lines l GROUP BY l.id
    ), checked AS (
        SELECT c.id, c.status, c.original, c.normalized, c.render_text, c.html_source, r.proposed_html,
               (length(r.proposed_html) - length(replace(r.proposed_html, '<br />', ''))) / 6 AS proposed_line_breaks,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) AS original_line_breaks,
               regexp_replace(
                   replace(replace(replace(replace(
                       regexp_replace(r.proposed_html, '<[^>]+>', '', 'g'),
                       '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&'),
                   '[[:space:]]', '', 'g'
               ) <> regexp_replace(c.render_text, '[[:space:]]', '', 'g') AS text_mismatch
        FROM classified c LEFT JOIN rendered r USING (id)
    )
    SELECT id, html_source AS fallback_text, proposed_html,
           CASE
               WHEN status <> 'ready' THEN status
               WHEN proposed_html IS NULL THEN 'missing_html'
               WHEN proposed_line_breaks <> original_line_breaks THEN 'line_break_mismatch'
               WHEN text_mismatch THEN 'text_mismatch'
               ELSE 'ready'
           END AS status
    FROM checked;

    -- Rows outside the reviewed rules get the generic conversion instead of stopping the release.
    -- It starts from the corrected text, so the reviewed repairs above are kept.
    UPDATE koulutussuunnitelma_tulevaisuuden_visiointi_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM koulutussuunnitelma_tulevaisuuden_visiointi_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of koulutussuunnitelma_future_vision_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM koulutussuunnitelma_tulevaisuuden_visiointi_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Training plan future vision migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'koulutussuunnitelma', 'tulevaisuuden_visiointi', entry.id, migration.status, entry.tulevaisuuden_visiointi, migration.proposed_html
    FROM koulutussuunnitelma AS entry
    JOIN koulutussuunnitelma_tulevaisuuden_visiointi_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE koulutussuunnitelma AS entry
    SET tulevaisuuden_visiointi = migration.proposed_html
    FROM koulutussuunnitelma_tulevaisuuden_visiointi_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
