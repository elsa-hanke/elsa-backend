-- Convert legacy trial-period learning objectives text using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261213165000') THEN
        RAISE NOTICE 'Trial-period learning objectives migration skipped: changeset 20261213165000 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE koejakson_aloituskeskustelu IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE koejakson_aloituskeskustelu_osaamistavoitteet_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2756\27A2\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD])'
                   AS unicode_pattern
    ), reviewed(id, source_md5) AS (
        VALUES (90, '8c5bb8d8eb5de5ede73bb6231c526440'),
               (252, '2ab9e714d168527c10f22e2a3a71d2bf'),
               (277, '1b91ccbdfa2c034c86941045e4d61b2f'),
               (411, '68505bd24748139df20e03e9fc78cc79'),
               (747, 'ac5fd0c9177c68ac3ea2e2f953edde6d'),
               (1116, '774483401f53ad2244215015cbb7b571'),
               (1295, '500f3ecf72a31596024b9527ba904d41'),
               (1599, 'bc46825a85cc59f027774a681ad6f37a'),
               (1840, '85b033127ffe76ddea8553b3a0bccf66'),
               (2059, '5a88da3e9deaddd66c31035c38bb1fc4'),
               (2168, 'bc0c51f0eb8cc5a2497ee3b5c7b88a36'),
               (2308, 'b7ed7cad26251cbe4de37bc54bac0a68'),
               (2312, '3b497b0890b10f70a940bcf7295fc187'),
               (2631, '051478894f9b703d8fee4e8f765776c1'),
               (2686, 'b85d162d8aad075e64522b0c3a0a53bb'),
               (3080, '490e35cfeed14d87444df3d34c43b8b9'),
               (3175, '829200666262fb492bb6688b171d3ff2'),
               (3634, '6a15d2f1c3abd326ab155a9d44c42c22'),
               (3686, '79814607ca9d541e7401285249a64b9c'),
               (3830, 'ca083a57a11903cd2aed550cb3bef88f'),
               (4152, '24ab0864062d10d6cc739fab0efead7a')
    ), reviewed_table_blocks(id, first_line, last_line) AS (
        -- Preserve the existing columns, including single-cell lines in the middle of a table.
        VALUES (1116, 6, 16), (1295, 1, 4),
               (1840, 21, 34), (1840, 39, 47), (1840, 53, 58),
               (2308, 21, 34), (2308, 39, 47), (2308, 53, 58)
    ), source AS MATERIALIZED (
        SELECT id, koejakson_osaamistavoitteet AS original,
               regexp_replace(koejakson_osaamistavoitteet, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM koejakson_aloituskeskustelu
    ), prepared AS MATERIALIZED (
        SELECT src.*, review.id IS NOT NULL AS reviewed,
               CASE
                   WHEN review.id IN (252, 747) THEN
                       regexp_replace(src.normalized, U&'^([ \0009]*)\F0A7(?=[ \0009])', E'\\1' || '◦', 'gn')
                   WHEN review.id = 3080 THEN regexp_replace(
                       regexp_replace(src.normalized, U&'^([ \0009]*)\F06E(?=[ \0009])', E'\\1' || '▪', 'gn'),
                       U&'^([ \0009]*)\F0E8(?=[ \0009])', E'\\1' || '→', 'gn'
                   )
                   WHEN review.id = 3634 THEN replace(src.normalized, 'TT' || chr(2) || 'perehdytys', 'TT-perehdytys')
                   ELSE src.normalized
               END AS corrected
        FROM source src
        LEFT JOIN reviewed review ON review.id = src.id AND review.source_md5 = md5(src.normalized)
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT src.id, ln.line_no, block.first_line IS NOT NULL AS in_table,
               CASE
                   WHEN strpos(ln.line, E'\t') = 0 THEN ln.line
                   WHEN block.first_line IS NOT NULL THEN clean.line
                   WHEN src.reviewed AND ln.line ~ E'^[ \t]*$' THEN ''
                   WHEN NOT src.reviewed AND ln.line ~ E'^[ \t]*$' THEN ln.line
                   -- Preserve the existing nonbreaking space after this trailing tab.
                   WHEN src.reviewed AND src.id = 3686 AND ln.line_no = 51 THEN replace(ln.line, E'\t', '')
                   WHEN src.reviewed AND ((src.id = 252 AND ln.line_no = 1) OR
                                          (src.id = 1116 AND ln.line_no = 1) OR
                                          (src.id = 3686 AND ln.line_no = 5)) THEN
                       repeat(' ', indent.spaces) || expanded.line
                   ELSE repeat(' ', indent.spaces) || regexp_replace(
                       body.text,
                       CASE
                           WHEN src.reviewed AND src.id IN (1599, 2686, 3830) THEN
                               E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])|([a-f]|[ivx]{1,5})[.]) *\t *(?=[^ \t])'
                           WHEN src.reviewed AND src.id = 277 THEN
                               E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])|[0-9]+[.][0-9]+) *\t *(?=[^ \t])'
                           WHEN src.reviewed AND src.id = 3175 THEN E'^([.]•) *\t *(?=[^ \t])'
                           ELSE E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])'
                       END,
                       E'\\1 '
                   )
               END AS line
        FROM prepared src
        CROSS JOIN LATERAL string_to_table(src.corrected, E'\n') WITH ORDINALITY AS ln(line, line_no)
        LEFT JOIN reviewed_table_blocks block ON src.reviewed AND block.id = src.id
            AND ln.line_no BETWEEN block.first_line AND block.last_line
        CROSS JOIN LATERAL (
            SELECT CASE WHEN src.reviewed THEN regexp_replace(ln.line, E'\t[ \t]*$', '') ELSE ln.line END AS line
        ) AS clean
        CROSS JOIN LATERAL (
            SELECT substring(clean.line FROM E'^[ \t]*') AS prefix, ltrim(clean.line, E' \t') AS text
        ) AS body
        CROSS JOIN LATERAL (
            -- Preserve the four-column tab stops used by the other rich-text previews.
            SELECT length(substring(body.prefix FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(body.prefix, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent
        CROSS JOIN LATERAL (
            SELECT string_agg(coalesce(repeat(' ', 4 - ((length(previous) +
                CASE WHEN part_no = 2 THEN indent.spaces ELSE 0 END) % 4)), '') || part, '' ORDER BY part_no) AS line
            FROM (
                SELECT part, part_no, lag(part) OVER (ORDER BY part_no) AS previous
                FROM string_to_table(body.text, E'\t') WITH ORDINALITY AS parts(part, part_no)
            ) AS chunks
            WHERE src.reviewed AND ((src.id IN (252, 1116) AND ln.line_no = 1)
                                    OR (src.id = 3686 AND ln.line_no = 5))
        ) AS expanded
        WHERE strpos(src.corrected, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS render_text,
               bool_or(in_table) AS has_table,
               bool_or(NOT in_table AND strpos(line, E'\t') > 0) AS has_unresolved_tab
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.render_text, src.corrected) AS render_text, coalesce(t.has_table, false) AS has_table,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN corrected ~ s.unicode_pattern THEN 'review_unicode'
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
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        LEFT JOIN reviewed_table_blocks block ON c.has_table AND block.id = c.id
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
                        '<tr>' || string_agg(
                            CASE WHEN cell_count = 1 THEN '<td colspan="2">' ELSE '<td>' END
                            || coalesce(nullif(html, ''), '&nbsp;') || '</td>', '' ORDER BY cell_no
                        ) || '</tr>'
                    ELSE max(html)
               END AS html
        FROM (
            SELECT *, count(*) OVER (PARTITION BY id, line_no) AS cell_count FROM rendered_cells
        ) AS row_cells GROUP BY id, line_no, in_table, segment_start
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
               ) <> regexp_replace(c.corrected, '[[:space:]]', '', 'g') AS text_mismatch,
                   ROW(length(c.normalized) - length(replace(c.normalized, chr(160), '')),
                       length(c.normalized) - length(replace(c.normalized, chr(8239), ''))) <>
                   ROW(length(r.proposed_html) - length(replace(r.proposed_html, chr(160), '')),
                       length(r.proposed_html) - length(replace(r.proposed_html, chr(8239), ''))) AS nonbreaking_space_mismatch
        FROM classified c LEFT JOIN rendered r USING (id)
    )
    SELECT id, render_text AS fallback_text, proposed_html,
           CASE
               WHEN status <> 'ready' THEN status
               WHEN proposed_html IS NULL THEN 'missing_html'
               WHEN proposed_line_breaks <> original_line_breaks THEN 'line_break_mismatch'
               WHEN text_mismatch THEN 'text_mismatch'
               WHEN nonbreaking_space_mismatch THEN 'nonbreaking_space_mismatch'
               ELSE 'ready'
           END AS status
    FROM checked;

    -- Rows outside the reviewed rules get the generic conversion instead of stopping the release.
    -- It starts from the corrected text, so the reviewed repairs above are kept.
    UPDATE koejakson_aloituskeskustelu_osaamistavoitteet_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM koejakson_aloituskeskustelu_osaamistavoitteet_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of koejakson_aloituskeskustelu_goals_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM koejakson_aloituskeskustelu_osaamistavoitteet_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Trial-period learning objectives migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'koejakson_aloituskeskustelu', 'koejakson_osaamistavoitteet', entry.id, migration.status, entry.koejakson_osaamistavoitteet, migration.proposed_html
    FROM koejakson_aloituskeskustelu AS entry
    JOIN koejakson_aloituskeskustelu_osaamistavoitteet_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE koejakson_aloituskeskustelu AS entry
    SET koejakson_osaamistavoitteet = migration.proposed_html
    FROM koejakson_aloituskeskustelu_osaamistavoitteet_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
