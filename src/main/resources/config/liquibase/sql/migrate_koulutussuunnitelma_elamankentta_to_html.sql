-- Convert legacy life situation text using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261213103500') THEN
        RAISE NOTICE 'Training plan life situation migration skipped: changeset 20261213103500 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE koulutussuunnitelma IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE koulutussuunnitelma_elamankentta_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2756\27A2\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD])'
                   AS unicode_pattern
    ), reviewed_table(id, source_md5, first_line, last_line, trailing_tab_line) AS (
        -- Three date-range rows in the reviewed record form two columns.
        VALUES (4578, '4fcedefc3d1570336150f854237220ab', 2, 4, 7)
    ), source AS MATERIALIZED (
        SELECT id, elamankentta AS original,
               regexp_replace(elamankentta, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM koulutussuunnitelma
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT src.id, ln.line_no, ln.line_no BETWEEN review.first_line AND review.last_line AS in_table,
               CASE
                   WHEN ln.line_no BETWEEN review.first_line AND review.last_line THEN ln.line
                   WHEN ln.line_no = review.trailing_tab_line THEN regexp_replace(ln.line, E'\t[ \t]*$', '')
                   WHEN strpos(ln.line, E'\t') = 0 OR ln.line ~ E'^[ \t]*$' THEN ln.line
                   ELSE repeat(' ', indent.spaces) || regexp_replace(
                       body.text, E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])', E'\\1 '
                   )
               END AS line
        FROM source src
        LEFT JOIN reviewed_table review ON review.id = src.id AND review.source_md5 = md5(src.normalized)
        CROSS JOIN LATERAL string_to_table(src.normalized, E'\n') WITH ORDINALITY AS ln(line, line_no)
        CROSS JOIN LATERAL (
            SELECT substring(ln.line FROM E'^[ \t]*') AS prefix, ltrim(ln.line, E' \t') AS text
        ) AS body
        CROSS JOIN LATERAL (
            -- Preserve indentation using the four-column tab stops from the reviewed preview.
            SELECT length(substring(body.prefix FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(body.prefix, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent
        WHERE strpos(src.normalized, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS render_text,
               coalesce(bool_or(in_table), false) AS has_table,
               bool_or(in_table IS NOT TRUE AND strpos(line, E'\t') > 0) AS has_unresolved_tab
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.render_text, src.normalized) AS render_text, coalesce(t.has_table, false) AS has_table,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN normalized ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN t.has_unresolved_tab THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM source src LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no,
               coalesce(ln.line_no BETWEEN review.first_line AND review.last_line, false) AS in_table,
               CASE
                   WHEN ln.line_no BETWEEN review.first_line AND review.last_line THEN review.first_line
                   WHEN ln.line_no > review.last_line THEN review.last_line + 1
                   ELSE 1
               END AS segment_start
        FROM classified c
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        LEFT JOIN reviewed_table review ON c.has_table AND review.id = c.id
        WHERE c.status = 'ready'
    ), cells AS (
        SELECT l.id, l.line_no, l.in_table, l.segment_start, cell.text, cell.cell_no
        FROM ready_lines l
        CROSS JOIN LATERAL unnest(
            CASE WHEN l.in_table THEN regexp_split_to_array(l.line, E'[ \t]*\t[ \t]*')
                 ELSE ARRAY[l.line] END
        ) WITH ORDINALITY AS cell(text, cell_no)
    ), rendered_cells AS (
        SELECT c.id, c.line_no, c.in_table, c.segment_start, c.cell_no,
               CASE
                       WHEN c.text ~ '(^ | $|  )' THEN (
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
                               FROM regexp_matches(c.text, '([^ ]+| +)', 'g') WITH ORDINALITY AS found(piece, piece_no)
                           ) AS tokens
                       )
                       ELSE replace(replace(replace(c.text, '&', '&amp;'), '<', '&lt;'), '>', '&gt;')
               END AS html
        FROM cells c
    ), rendered_lines AS (
        SELECT id, line_no, in_table, segment_start,
               CASE WHEN in_table THEN
                        '<tr>' || string_agg('<td>' || coalesce(nullif(html, ''), '&nbsp;') || '</td>', '' ORDER BY cell_no) || '</tr>'
                    ELSE max(html)
               END AS html
        FROM rendered_cells GROUP BY id, line_no, in_table, segment_start
    ), segment_lines AS (
        SELECT *, max(line_no) OVER (PARTITION BY id, segment_start) AS last_line
        FROM rendered_lines
    ), rendered_segments AS (
        SELECT id, segment_start,
               CASE WHEN in_table THEN
                        '<table><tbody>' || string_agg(html, '' ORDER BY line_no) || '</tbody></table>'
                    ELSE '<p>' || string_agg(
                        CASE WHEN html = '' AND line_no IN (segment_start, last_line) THEN '&nbsp;' ELSE html END,
                        '<br />' ORDER BY line_no
                    ) || '</p>'
               END AS html
        FROM segment_lines GROUP BY id, segment_start, in_table
    ), rendered AS MATERIALIZED (
        SELECT id, string_agg(html, '' ORDER BY segment_start) AS proposed_html,
               sum(
                   CASE WHEN left(html, 7) = '<table>' THEN
                            (length(html) - length(replace(html, '<tr>', ''))) / 4
                        ELSE 1 + (length(html) - length(replace(html, '<br />', ''))) / 6
                   END
               ) - 1 AS proposed_line_breaks
        FROM rendered_segments GROUP BY id
    ), checked AS (
        SELECT c.id, c.status, c.render_text, r.proposed_html, r.proposed_line_breaks,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) AS original_line_breaks,
               regexp_replace(
                   replace(replace(replace(replace(
                       regexp_replace(r.proposed_html, '<[^>]+>', '', 'g'),
                       '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&'),
                   '[[:space:]]', '', 'g'
               ) <> regexp_replace(c.normalized, '[[:space:]]', '', 'g') AS text_mismatch
        FROM classified c LEFT JOIN rendered r USING (id)
    )
    SELECT id, render_text AS fallback_text, proposed_html,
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
    UPDATE koulutussuunnitelma_elamankentta_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM koulutussuunnitelma_elamankentta_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of koulutussuunnitelma_elamankentta_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM koulutussuunnitelma_elamankentta_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Training plan life situation migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'koulutussuunnitelma', 'elamankentta', entry.id, migration.status, entry.elamankentta, migration.proposed_html
    FROM koulutussuunnitelma AS entry
    JOIN koulutussuunnitelma_elamankentta_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE koulutussuunnitelma AS entry
    SET elamankentta = migration.proposed_html
    FROM koulutussuunnitelma_elamankentta_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
