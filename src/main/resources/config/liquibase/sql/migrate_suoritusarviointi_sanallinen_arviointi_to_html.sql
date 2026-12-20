-- Convert legacy trainer narrative assessments using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261213173000') THEN
        RAISE NOTICE 'Trainer narrative assessment migration skipped: changeset 20261213173000 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE suoritusarviointi IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE suoritusarviointi_sanallinen_arviointi_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2756\27A2\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD])'
                   AS unicode_pattern
    ), reviewed(id, source_md5) AS (
        -- Apply verified exceptions only to the same normalized source text.
        VALUES (1773, 'f0d1fc4af047ac2a3af78a6a8d3223f1'),
               (3109, '01699b147d9e71d6901401a2facca057'),
               (3236, '2e0a7a9ad6c1d5eb5137faafcf347bbd'),
               (3300, '385a3279c9f0128851a43a4ae5c610f4'),
               (3569, '418806b8048d17762dc01a8531806b9d'),
               (4032, '42f95cfb9fb427e7960c9c6e9fe2572c'),
               (4033, '54505d90f6a69dc277e785244c6bfeee'),
               (4791, 'f43c019d483ea523b1e8958fffc98c45'),
               (4792, 'b6cd30973673a2b4a8eac0f7b1264c2c'),
               (5435, '6df44ce1abdff6a62806699a9213163b'),
               (7685, 'ee8e4976b5ffd707c0cad5b804e95ab8'),
               (8317, '0aefb368ac9fcaa35a70ca92bc41a22b'),
               (9102, '2f8dcb97b390e3a9907169cca5888bcd'),
               (11851, 'd03bb5f3206a0f21b706bb5823ff3978'),
               (12076, '68b5742adb4c2702d6d9cc1e134e10fe'),
               (12321, '1674242e655e6b7e9f7377c27a06e723'),
               (12902, '75d49ddf17c911ca6e246a5bd1b60cb8'),
               (13572, 'b0b88baea78655df3de6799d7cb01c54'),
               (13933, '21ab4a41e4e3fc1155738d81d1863895'),
               (15051, '4f05903c7f9d2537ccf7cd6be531ac4b'),
               (15401, 'a1667f40eed0c099cbe23abb9f2e59af'),
               (16100, 'f011ea9e02ba971edb8b08dbee1105ee'),
               (19989, '9ffae36956bad5144e4e18242ebae635'),
               (21323, 'de288a3f4a6b8b61c1d57dd58eb0591b'),
               (21733, '50beaeb646959ac5df9e0ae8ddf691c6'),
               (23682, 'ab57cdda468fa26206be3d102dd96aed'),
               (23996, '5d037b900ca4bcf1d6b528c5654758da'),
               (25239, '5c055c51cf7c74dc3b397bb353fc624a'),
               (28809, 'a40968d17121856d5c09053963a66b0f')
    ), reviewed_table_blocks(id, first_line, last_line) AS (
        -- The copied rubric has number, criterion and score columns.
        VALUES (12321, 3, 20), (15051, 3, 20)
    ), source AS MATERIALIZED (
        SELECT id, sanallinen_arviointi AS original,
               regexp_replace(sanallinen_arviointi, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM suoritusarviointi
    ), prepared AS MATERIALIZED (
        SELECT src.*, review.id IS NOT NULL AS reviewed,
               CASE
                   WHEN review.id = 21733 THEN replace(src.normalized, 'TUR' || chr(2) || 'BT-lastuilla', 'TUR-BT-lastuilla')
                   WHEN review.id = 23996 THEN
                       regexp_replace(src.normalized, U&'^([ \0009]*)\F0B7(?=[ \0009]|$)', E'\\1' || '•', 'gn')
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
                   -- Retain the padding before the right-aligned date.
                   WHEN src.reviewed AND src.id = 3300 AND ln.line_no = 3 THEN
                       repeat(' ', indent.spaces) || expanded.line
                   WHEN src.reviewed THEN repeat(' ', indent.spaces) || regexp_replace(body.text, E'[ \t]*\t[ \t]*', ' ', 'g')
                   ELSE repeat(' ', indent.spaces) || regexp_replace(
                       body.text, E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])', E'\\1 '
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
            -- Preserve the four-column tab stops from the other previews.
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
            WHERE src.reviewed AND src.id = 3300 AND ln.line_no = 3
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
            CASE
                WHEN NOT l.in_table THEN ARRAY[l.line]
                -- A wrapped score keeps its own line and occupies the score column.
                WHEN l.line ~ E'^[ \t]*\t[ \t]*[0-9]+[ ]*$' THEN ARRAY['', '', btrim(l.line, E' \t')]
                ELSE regexp_split_to_array(l.line, E'[ \t]*\t[ \t]*')
            END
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
                            CASE
                                WHEN cell_count = 1 THEN '<td colspan="3">'
                                WHEN cell_count = 2 AND cell_no = 2 THEN '<td colspan="2">'
                                ELSE '<td>'
                            END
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
    UPDATE suoritusarviointi_sanallinen_arviointi_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM suoritusarviointi_sanallinen_arviointi_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of suoritusarviointi_sanallinen_arviointi_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM suoritusarviointi_sanallinen_arviointi_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Trainer narrative assessment migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'suoritusarviointi', 'sanallinen_arviointi', entry.id, migration.status, entry.sanallinen_arviointi, migration.proposed_html
    FROM suoritusarviointi AS entry
    JOIN suoritusarviointi_sanallinen_arviointi_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE suoritusarviointi AS entry
    SET sanallinen_arviointi = migration.proposed_html
    FROM suoritusarviointi_sanallinen_arviointi_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
