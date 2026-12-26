-- Convert legacy study and work histories using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261212184700') THEN
        RAISE NOTICE 'Study and work history migration skipped: changeset 20261212184700 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE koulutussuunnitelma IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE koulutussuunnitelma_opiskelu_ja_tyohistoria_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD])'
                   AS unicode_pattern
    ), reviewed_tabs(id, source_md5, preserve_alignment) AS (
        VALUES (41, 'a2a1b39e0945e051e2a035160f7f59ae', false),
               (252, '9490b4aa9489ad28d1d55e58f7a9daae', false),
               (262, 'dd7ffc7408422ee55382f5dfc349a420', false),
               (763, 'e28d8c650fc6874dd695ac4cd9c5a3b4', false),
               (1035, '62ed298070b48d19126111e1b0b8642c', false),
               (1304, '6098f63e19f814c1470b990078448d3f', true),
               (1726, '354d58a18d61f79836d90f77d5d826fd', false),
               (1929, '3e7e02942e02f46688b4ecdaad248104', true),
               (2209, '3de5dfd1bf98f3aa5524009b75e0e6f9', true),
               (2565, '610c2e6b26e59e4fc354bfbf09c03a0a', false),
               (2967, 'c5c72bda8b7e8445b4d7f519fb0080aa', true),
               (3034, 'a3347f9339e4b6294b23a1ae37843ae0', true),
               (3170, '09564aa314a772521e7ce1b10163046d', false),
               (4315, 'c0fd5b7073f439c3d70607e292a82e6a', false),
               (4507, '5b3999b27f8f490df2e09acf6fd3cd9f', false),
               (4578, 'd9a25d2ac1ada348f5b7f2b71ffd5d00', false),
               (4970, 'da3c3f347963957d64194ccb9c9af5f5', true),
               (5395, '629d788726779e0c2dc594d398bb8bda', false),
               (5455, 'c638c6c8c7ffca867be7c8ff512b489b', true),
               (5707, '2e08f019580d355a893f2141c283742d', false),
               (6410, '632b0f5b8285d7638b5fe23224550a6c', false),
               (7380, '4b90daba9681340aded792d41d20d858', false),
               (8329, 'b9badfaccbd59300ea4aab0f9aaed4fb', false)
    ), reviewed_table_blocks(id, first_line, last_line) AS (
        VALUES (41, 6, 8), (41, 11, 20),
               (763, 3, 5), (763, 7, 11),
               (1035, 1, 6), (1035, 20, 23),
               (1726, 1, 2), (1726, 5, 7),
               (4578, 2, 7), (4578, 9, 11),
               (5707, 1, 3),
               (6410, 3, 13), (6410, 17, 23),
               (7380, 1, 17),
               (8329, 3, 5), (8329, 14, 19)
    ), source AS MATERIALIZED (
        SELECT id, opiskelu_ja_tyohistoria AS original,
               regexp_replace(opiskelu_ja_tyohistoria, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM koulutussuunnitelma
    ), prepared AS MATERIALIZED (
        SELECT src.*,
               CASE
                   -- The reviewed copy of record 5345 displays this sequence as an apostrophe.
                   WHEN id = 5345 AND md5(normalized) = 'ec8f0be4b1df53086b8ce626924e9855'
                       THEN replace(normalized, '&#39;', chr(39))
                   ELSE normalized
               END AS render_text
        FROM source src
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT p.id, ln.line_no, block.first_line AS table_start,
               CASE
                   WHEN strpos(ln.line, E'\t') = 0 THEN ln.line
                   WHEN block.first_line IS NOT NULL THEN clean.text
                   WHEN review.preserve_alignment AND strpos(marker.text, E'\t') > 0 THEN
                       repeat(' ', indent.spaces) || expanded.text
                   WHEN review.id IS NOT NULL THEN
                       repeat(' ', indent.spaces) || regexp_replace(marker.text, E'[ \t]*\t[ \t]*', ' ', 'g')
                   ELSE repeat(' ', indent.spaces) || marker.text
               END AS line
        FROM prepared p
        LEFT JOIN reviewed_tabs AS review ON review.id = p.id AND review.source_md5 = md5(p.normalized)
        CROSS JOIN LATERAL string_to_table(p.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        LEFT JOIN reviewed_table_blocks AS block ON block.id = review.id AND ln.line_no BETWEEN block.first_line AND block.last_line
        CROSS JOIN LATERAL (
            SELECT CASE WHEN ln.line ~ E'^[ \t]*\t[ \t]*$' THEN ''
                        ELSE regexp_replace(ln.line, E'\t[ \t]*$', '') END AS text
        ) AS clean
        CROSS JOIN LATERAL (
            SELECT substring(clean.text FROM E'^[ \t]*') AS prefix, ltrim(clean.text, E' \t') AS text
        ) AS body
        CROSS JOIN LATERAL (
            SELECT length(substring(body.prefix FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(body.prefix, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent
        CROSS JOIN LATERAL (
            SELECT regexp_replace(
                body.text, E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])', E'\\1 '
            ) AS text
        ) AS marker
        CROSS JOIN LATERAL (
            -- Each tab advances to the next four-character stop, including consecutive tabs.
            SELECT string_agg(
                coalesce(repeat(' ', 4 - ((length(previous) + CASE WHEN part_no = 2 THEN indent.spaces ELSE 0 END) % 4)), '')
                || chunk, '' ORDER BY part_no
            ) AS text
            FROM (
                SELECT chunk, part_no, lag(chunk) OVER (ORDER BY part_no) AS previous
                FROM string_to_table(marker.text, E'\t') WITH ORDINALITY AS parts(chunk, part_no)
            ) AS chunks
            WHERE review.preserve_alignment AND block.first_line IS NULL AND strpos(marker.text, E'\t') > 0
        ) AS expanded
        WHERE strpos(p.render_text, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS html_source,
               bool_or(table_start IS NOT NULL) AS has_table,
               bool_or(table_start IS NULL AND strpos(line, E'\t') > 0) AS has_unresolved_tab
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.html_source, src.render_text) AS html_source, coalesce(t.has_table, false) AS has_table,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN normalized ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN t.has_unresolved_tab THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM prepared src LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no, block.first_line IS NOT NULL AS in_table,
               coalesce(block.first_line, 1 + (
                   SELECT max(previous.last_line) FROM reviewed_table_blocks previous
                   WHERE c.has_table AND previous.id = c.id AND previous.last_line < ln.line_no
               ), 1) AS segment_start
        FROM classified c
        CROSS JOIN LATERAL string_to_table(c.html_source, E'\n') WITH ORDINALITY AS ln(line, line_no)
        LEFT JOIN reviewed_table_blocks AS block ON c.has_table AND block.id = c.id
            AND ln.line_no BETWEEN block.first_line AND block.last_line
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
        SELECT c.id, c.status, c.original, c.normalized, c.render_text, c.html_source, c.has_table,
               r.proposed_html, r.proposed_line_breaks,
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
    UPDATE koulutussuunnitelma_opiskelu_ja_tyohistoria_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM koulutussuunnitelma_opiskelu_ja_tyohistoria_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of koulutussuunnitelma_history_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM koulutussuunnitelma_opiskelu_ja_tyohistoria_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Study and work history migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'koulutussuunnitelma', 'opiskelu_ja_tyohistoria', entry.id, migration.status, entry.opiskelu_ja_tyohistoria, migration.proposed_html
    FROM koulutussuunnitelma AS entry
    JOIN koulutussuunnitelma_opiskelu_ja_tyohistoria_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE koulutussuunnitelma AS entry
    SET opiskelu_ja_tyohistoria = migration.proposed_html
    FROM koulutussuunnitelma_opiskelu_ja_tyohistoria_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
