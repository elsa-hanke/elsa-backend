-- Convert legacy diary reflections using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261212090000') THEN
        RAISE NOTICE 'Diary reflection migration skipped: changeset 20261212090000 already converted it';
        RETURN;
    END IF;

    -- Keep concurrent diary writes out until the validated conversion has committed.
    LOCK TABLE paivakirjamerkinta IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE diary_reflektio_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT
               ARRAY[6212, 8282, 9660, 13112, 33306, 47189, 50184, 57756, 60161, 62128] AS pilot_html_ids,
               '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_review_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F\0085\2028\2029\E000-\F8FF])' AS unicode_review_pattern
    ), reviewed_arrows(entry_id, occurrence_count) AS (
        VALUES (30452, 9), (31499, 7), (31801, 9), (35550, 24), (35614, 4), (38815, 5), (39658, 1)
    ), reviewed_bullets(entry_id, occurrence_count) AS (
        VALUES (31138, 4), (31499, 16), (35550, 9), (35614, 16), (39573, 22), (39914, 5), (42119, 2)
    ), reviewed_symbols(entry_id, symbol, replacement, occurrence_count) AS (
        VALUES (470, U&'\F02D', '-', 5), (18247, U&'\F0DF', U&'\2190', 2), (47320, U&'\F0D8', U&'\27A2', 7),
               (48544, U&'\F04A', U&'\263A', 1), (55724, U&'\F0B7', U&'\2022', 9)
    ), reviewed_alignment(entry_id, source_md5) AS (
        -- Apply a layout only to the exact normalized text checked in the editor.
        VALUES
            (2799, 'e4a32ac38960c3a06b7284585932bf91'),
            (2897, 'd9cc01cf7fc57e9d71df60f84e960273'),
            (3763, '8a09d760495bc08ca96f13b484303cb0'),
            (9212, 'a6df72034099f632921a45d367d6ddbb'),
            (21049, 'ebbeb0e6acf7915b87c17b2ce252e1da'),
            (22045, '2e32e7e53354219cef18658e743e70ca'),
            (22525, '668023118651c7eee4c28b4c20c1b752'),
            (22977, 'b3a518e5ea1747a0f1612ba9be1bf3b8'),
            (23336, '50b7c486083eb2c49368bafc2838ff98'),
            (25017, '614b021ea2806c63005801f802860549'),
            (25023, 'c6ecab6dbf3404fad0510a68324a46f1'),
            (25031, 'd6c930168c99e06924a0b9cecf58f60b'),
            (25035, '4b22e08b1cc7bbcef1958fb90319d2ef'),
            (25040, '40c341e4cbf2ad86c571fff5a5a33e6e'),
            (25046, 'b0b371733b7c22e6fffd4e6bba28c8db'),
            (25489, '923ec6e6a1373fe63d10594608282ad7'),
            (25493, 'd511c1758b286f84ad62505868e956c5'),
            (25496, 'd511c1758b286f84ad62505868e956c5'),
            (25498, 'e9a92e31a76792fcdc334405a0194d6a'),
            (31587, '69ae3908c229558f6e4fb4385f9adbe2'),
            (33265, '4541adf4f2944ff5fc67e59a5022af4b'),
            (33266, 'fe17b810db93dd8750acfe0ffe206f57'),
            (34758, 'c85fb74b26502b6a78b78f17c13a7da9'),
            (36191, 'b997e283ef2a96150ede94a2602b254f'),
            (36351, '3f3b19de0e94df8a90ac72a42194d88f'),
            (36432, '2503ab7cb9cd9d52d0ae1a9a88b9ba51'),
            (37908, '00ad47642d4272ee414c5ccfce26df19'),
            (39908, 'ae612451ec8b9c21bb321d59cd91828d'),
            (43719, 'b9406df289eab9778d057ef4bcbee8f4'),
            (48244, '7da262007951b9593a994d714c159f62'),
            (49573, '0575360a6d09849dbde164eb063eaa58'),
            (50978, 'b87a6382e11fe8475d681133a5bf2ae0'),
            (57766, '47a91f286b02664e6bd930c5ffc9612d'),
            (61437, '44307253ff7a63b0ebbc098ce2757459'),
            (61438, '84bb0bc828450653cd90dd0778bd03b5'),
            (61439, '98ef5d3e6e88631d0de3a3e6d771b310'),
            (61444, '083b96b7124917bd9046903804d62a20'),
            (61507, '1cc5c601b95ec83d93f5f38093b52d50'),
            (62514, '15424e448635a30e7afd811057cd28d0')
    ), reviewed_table_blocks(entry_id, first_line, last_line, column_count) AS (
        VALUES
            (3763, 1, 8, 3),
            (21049, 1, 4, 3),
            (22525, 1, 7, 2),
            (22977, 3, 55, 2),
            (25017, 1, 1, 4),
            (25023, 1, 1, 4),
            (25031, 1, 1, 4),
            (25035, 1, 1, 4),
            (25040, 1, 1, 4),
            (25046, 1, 1, 4),
            (25489, 1, 1, 4),
            (25493, 1, 1, 3),
            (25496, 1, 1, 3),
            (25498, 1, 1, 3),
            (31587, 1, 7, 3),
            (33265, 4, 13, 2),
            (33266, 4, 12, 2),
            (36191, 6, 13, 2),
            (36351, 23, 28, 4),
            (36432, 4, 9, 3),
            (37908, 46, 51, 2),
            (39908, 21, 37, 2),
            (48244, 29, 33, 2),
            (50978, 29, 29, 4),
            (57766, 30, 37, 3),
            (57766, 148, 152, 2),
            (62514, 13, 22, 2)
    ), specific_repairs AS (
        SELECT id, reflektio AS original,
               CASE id
                   WHEN 3178 THEN replace(
                       reflektio, E'\n\n' || U&'\F0E0' || ' Töitä lyhyillä', E'\n\n-> Töitä lyhyillä'
                   )
                   WHEN 16669 THEN replace(
                       reflektio, 'Työterveyslaitoksella.  ' || U&'\2028' || ' Ohjeet',
                       E'Työterveyslaitoksella.  \n Ohjeet'
                   )
                   WHEN 18132 THEN replace(reflektio, U&'\F0A7', U&'\25E6')
                   WHEN 18207 THEN replace(reflektio, 'on' || U&'\F0E0' || 'spirometria', 'on->spirometria')
                   WHEN 18277 THEN replace(
                       reflektio,
                       'lista(kohdat 3 ja 4)' || U&'\F0E0' || 'siellä',
                       'lista(kohdat 3 ja 4)->siellä'
                   )
                   WHEN 26256 THEN replace(reflektio, 'hengi' || chr(2) || 'tystieinfektiot', 'hengitystieinfektiot')
                   WHEN 26257 THEN replace(reflektio, 'terveys' || chr(2) || 'dimensio', 'terveysdimensio')
                   WHEN 26259 THEN replace(reflektio, 'syn' || chr(2) || 'droo', 'syndroo')
                   WHEN 45318 THEN replace(reflektio, 'yliaktiivis' || chr(2) || 'impulsiivinen', 'yliaktiivis-impulsiivinen')
                   WHEN 49688 THEN replace(reflektio, '(7 ' || U&'\F0E0' || ' 4)', '(7 -> 4)')
                   WHEN 58485 THEN coalesce((
                       -- Match the reviewed name fragment without embedding the original or repaired name.
                       SELECT replace(reflektio, fragment[1], replace(
                           replace(fragment[1], chr(1) || 'D', U&'\0144'), chr(1) || chr(25), U&'\0119'
                       ))
                       FROM regexp_matches(reflektio, '..' || chr(1) || 'D.{11}' || chr(1) || chr(25) || '.{5}', 'g')
                           AS found(fragment)
                       WHERE md5(fragment[1]) = 'e26b410cd522279260a3bc374078ea08'
                       LIMIT 1
                   ), reflektio)
                   WHEN 62128 THEN replace(reflektio, E'\n' || chr(8232), E'\n\n')
                   ELSE CASE
                       -- Leave entries with a different number of arrows for review.
                       WHEN occurrence_count = length(reflektio) - length(replace(reflektio, U&'\F0E0', ''))
                           THEN replace(reflektio, U&'\F0E0', '->')
                       ELSE reflektio
                   END
               END AS corrected
        FROM paivakirjamerkinta
        LEFT JOIN reviewed_arrows ON entry_id = id
    ), prepared AS (
        SELECT id, original,
               CASE
                   WHEN bullets.occurrence_count = length(corrected) - length(replace(corrected, U&'\F0A7', ''))
                       THEN regexp_replace(corrected, U&'((^|[\000D\000A])[ \0009]*)\F0A7', E'\\1' || U&'\25E6', 'g')
                   WHEN symbols.occurrence_count = length(corrected) - length(replace(corrected, symbols.symbol, ''))
                       THEN replace(corrected, symbols.symbol, symbols.replacement)
                   ELSE corrected
               END AS corrected
        FROM specific_repairs
        LEFT JOIN reviewed_bullets AS bullets ON bullets.entry_id = id
        LEFT JOIN reviewed_symbols AS symbols ON symbols.entry_id = id
    ), normalized AS (
        SELECT p.*, regexp_replace(corrected, E'\r\n|\r', E'\n', 'g') AS normalized,
               -- Ignore this verified literal fragment only during markup detection.
               CASE id
                   WHEN 47189 THEN replace(
                       original, E'<infektoitunut parodontium\n-->', E'&lt;infektoitunut parodontium\n-->'
                   )
                   ELSE original
               END AS markup_review_text
        FROM prepared AS p
    ), tab_lines AS (
        SELECT n.id, string_agg(
                   repeat(' ', indent_width.spaces) ||
                       regexp_replace(
                           regexp_replace(numbered.text, E'^•\t ?([^ \t])', E'• \\1'),
                           E'^-\t([[:alnum:]”])', E'- \\1'
                       ),
                   E'\n' ORDER BY ln.ordinality
               ) AS normalized,
               bool_or(numbered.text <> content.text) AS had_numbered_marker_tab
        FROM normalized AS n
        CROSS JOIN LATERAL string_to_table(n.normalized, E'\n') WITH ORDINALITY AS ln(line_text, ordinality)
        CROSS JOIN LATERAL (
            SELECT CASE
                       WHEN ln.line_text ~ E'^[ \t]*\t[ \t]*$' THEN ''
                       ELSE regexp_replace(ln.line_text, E'\t[ \t]*$', '')
                   END AS line_text
        ) AS clean
        CROSS JOIN LATERAL (SELECT substring(clean.line_text FROM E'^[ \t]*') AS indent) AS prefix
        CROSS JOIN LATERAL (SELECT substr(clean.line_text, length(prefix.indent) + 1) AS text) AS content
        CROSS JOIN LATERAL (
            SELECT regexp_replace(content.text, E'^([(]?[0-9]+[.)])\t ?([[:alpha:]])', E'\\1 \\2') AS text
        ) AS numbered
        -- Each leading tab advances to the next four-column stop. Keep spaces after the last tab.
        CROSS JOIN LATERAL (
            SELECT length(substring(prefix.indent FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(prefix.indent, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent_width
        WHERE strpos(n.normalized, E'\t') > 0
        GROUP BY n.id
    ), tab_converted AS (
        SELECT t.id, CASE
                       -- Keep the marker and indentation, and normalize only its separator.
                       WHEN id IN (3178, 10872, 20752, 50835)
                           THEN regexp_replace(normalized, E'(^|\n)( *[(]?[0-9]+[.)]) *\t *(?=[^ \t\n])', E'\\1\\2 ', 'g')
                       WHEN id IN (18132, 20473, 20860, 21120, 27346, 31070, 31138, 33093, 38604, 41505, 47320, 60653, 64398)
                           THEN regexp_replace(normalized, E'(^|\n)( *[o◦•⦁–*▪→➢-]) *\t *(?=[^ \t\n])', E'\\1\\2 ', 'g')
                       WHEN id IN (11934, 53120)
                           THEN regexp_replace(normalized, E'(^|\n)( *o)\t *(?=[^ \t\n])', E'\\1\\2 ', 'g')
                       WHEN id IN (31499, 35550, 35614, 39573, 39914, 42119)
                           THEN regexp_replace(normalized, E'(^|\n)( *[o◦])\t *(?=[^ \t\n])', E'\\1\\2 ', 'g')
                       -- Keep mixed numbered-list and inline tabs for manual review.
                       WHEN NOT had_numbered_marker_tab
                           AND remaining.tabs = 1
                           AND normalized ~ E'[[:alnum:].)-]\t[[:alpha:]]|[.]\t ?[[:digit:]]'
                           THEN regexp_replace(normalized, E'\t ?', ' ')
                       -- The two separators on lines 7 and 9 of this entry were checked in the editor.
                       WHEN id = 25880 AND NOT had_numbered_marker_tab
                           AND remaining.tabs = 2
                           AND split_part(normalized, E'\n', 7) ~ E'o\tk'
                           AND split_part(normalized, E'\n', 9) ~ E'o\ta'
                           THEN replace(normalized, E'\t', ' ')
                       ELSE normalized
                   END AS normalized
        FROM tab_lines AS t
        CROSS JOIN LATERAL (SELECT length(normalized) - length(replace(normalized, E'\t', '')) AS tabs) AS remaining
    ), classified AS MATERIALIZED (
        SELECT n.*, coalesce(t.normalized, n.normalized) AS render_text,
               a.entry_id IS NOT NULL AS render_alignment,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(original, E' \t\r\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN id = ANY(s.pilot_html_ids) AND original ~* '^[[:space:]]*<p([[:space:]]|>)'
                       AND (id <> 47189 OR strpos(original, '&lt;infektoitunut parodontium<br />--&gt;') > 0)
                       THEN 'pilot_html'
                   WHEN markup_review_text ~* s.markup_review_pattern THEN 'review_markup'
                   WHEN corrected ~ s.unicode_review_pattern THEN 'review_unicode'
                   WHEN strpos(t.normalized, E'\t') > 0 AND a.entry_id IS NULL THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM normalized AS n
        LEFT JOIN tab_converted AS t USING (id)
        LEFT JOIN reviewed_alignment AS a ON a.entry_id = n.id AND a.source_md5 = md5(t.normalized)
        CROSS JOIN settings AS s
    ), standard_rendered AS (
        SELECT c.id, '<p>' || string_agg(
                   CASE
                       WHEN ln.line_text = '' AND (ln.ordinality = 1 OR ln.ordinality = counts.line_count)
                           THEN '&nbsp;'
                       -- Keep leading, trailing and repeated spaces that HTML would collapse.
                       WHEN ln.line_text ~ '(^ | $|  )' THEN (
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
                               FROM regexp_matches(ln.line_text, '([^ ]+| +)', 'g') WITH ORDINALITY AS found(piece, piece_no)
                           ) AS tokens
                       )
                       ELSE replace(replace(replace(ln.line_text, '&', '&amp;'), '<', '&lt;'), '>', '&gt;')
                   END,
                   '<br />' ORDER BY ln.ordinality
               ) || '</p>' AS proposed_html
        FROM classified AS c
        CROSS JOIN LATERAL (
            SELECT length(c.render_text) - length(replace(c.render_text, E'\n', '')) + 1 AS line_count
        ) AS counts
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line_text, ordinality)
        WHERE c.status = 'ready' AND NOT c.render_alignment
        GROUP BY c.id
    ), alignment_lines AS (
        SELECT c.id, ln.ordinality,
               CASE WHEN c.id IN (23336, 43719)
                        THEN regexp_replace(ln.line_text, E'^( *[o◦•⦁–*▪→➢-]) *\t *(?=[^ \t])', E'\\1 ')
                    ELSE ln.line_text
               END AS line_text,
               b.column_count,
               coalesce(b.first_line, 1 + (
                   SELECT max(previous.last_line) FROM reviewed_table_blocks AS previous
                   WHERE previous.entry_id = c.id AND previous.last_line < ln.ordinality
               ), 1) AS segment_start
        FROM classified AS c
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line_text, ordinality)
        LEFT JOIN reviewed_table_blocks AS b ON b.entry_id = c.id AND ln.ordinality BETWEEN b.first_line AND b.last_line
        WHERE c.status = 'ready' AND c.render_alignment
    ), alignment_cells AS (
        SELECT l.*, cells.cell_count, piece.cell_no, piece.text,
               lag(length(piece.text)) OVER (PARTITION BY l.id, l.ordinality ORDER BY piece.cell_no) AS previous_length
        FROM alignment_lines AS l
        CROSS JOIN LATERAL (
            SELECT CASE WHEN l.line_text = '' THEN ARRAY[''] ELSE string_to_array(l.line_text, E'\t') END AS parts
        ) AS split
        CROSS JOIN LATERAL (SELECT cardinality(split.parts) AS cell_count) AS cells
        CROSS JOIN LATERAL unnest(split.parts) WITH ORDINALITY AS piece(text, cell_no)
    ), alignment_rows AS (
        SELECT cell.id, cell.ordinality, cell.segment_start, cell.column_count,
               CASE WHEN cell.column_count IS NOT NULL THEN '<tr>' END AS row_start,
               string_agg(
                   CASE
                       WHEN cell.column_count IS NOT NULL THEN
                           '<td' || CASE WHEN cell.cell_no = cell.cell_count AND cell.column_count > cell.cell_count
                               THEN ' colspan="' || (cell.column_count - cell.cell_count + 1) || '"' ELSE '' END || '>' ||
                           coalesce(nullif(content.indented_html, ''), '&nbsp;') || '</td>'
                       WHEN cell.cell_no = 1 THEN content.indented_html
                       -- Keep the four-column tab gap and allow a break at its trailing space.
                       ELSE repeat('&nbsp;', 3 - cell.previous_length % 4) || ' ' || content.escaped_html
                   END, '' ORDER BY cell.cell_no
               ) AS row_html
        FROM alignment_cells AS cell
        CROSS JOIN LATERAL (
            SELECT replace(replace(replace(cell.text, '&', '&amp;'), '<', '&lt;'), '>', '&gt;') AS escaped_html
        ) AS escaped
        CROSS JOIN LATERAL (
            SELECT escaped.escaped_html,
                   repeat('&nbsp;', length(cell.text) - length(ltrim(cell.text, ' '))) || ltrim(escaped.escaped_html, ' ')
                       AS indented_html
        ) AS content
        GROUP BY cell.id, cell.ordinality, cell.segment_start, cell.column_count
    ), alignment_segments AS (
        SELECT id, segment_start,
               CASE WHEN column_count IS NULL THEN
                   '<p>' || string_agg(coalesce(nullif(row_html, ''), '&nbsp;'), '<br />' ORDER BY ordinality) || '</p>'
               ELSE '<table><tbody>' || string_agg(row_start || row_html || '</tr>', '' ORDER BY ordinality) || '</tbody></table>'
               END AS segment_html
        FROM alignment_rows
        GROUP BY id, segment_start, column_count
    ), rendered AS MATERIALIZED (
        SELECT id, proposed_html FROM standard_rendered
        UNION ALL
        SELECT id, string_agg(segment_html, '' ORDER BY segment_start)
        FROM alignment_segments
        GROUP BY id
    )
    SELECT c.id, c.render_text AS fallback_text, r.proposed_html,
           CASE
               -- Standard rows must decode back to the same lines and text.
               WHEN c.status = 'ready' AND NOT c.render_alignment AND r.proposed_html IS NOT NULL AND (
                   (length(r.proposed_html) - length(replace(r.proposed_html, '<br />', ''))) / 6
                       <> length(c.render_text) - length(replace(c.render_text, E'\n', ''))
                   OR replace(replace(replace(replace(replace(
                          substr(r.proposed_html, 4, length(r.proposed_html) - 7),
                          '<br />', E'\n'), '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&') <>
                      CASE WHEN left(c.render_text, 1) = E'\n' THEN ' ' ELSE '' END ||
                      c.render_text || CASE WHEN right(c.render_text, 1) = E'\n' THEN ' ' ELSE '' END
               ) THEN 'review_round_trip'
               ELSE c.status
           END AS status
    FROM classified AS c
    LEFT JOIN rendered AS r USING (id);

    -- Rows outside the reviewed rules get the generic conversion instead of stopping the release.
    -- It starts from the corrected text, so the reviewed repairs above are kept.
    UPDATE diary_reflektio_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status LIKE 'review_%' OR (status = 'ready' AND proposed_html IS NULL);

    IF EXISTS (SELECT 1 FROM diary_reflektio_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of diary_reflektio_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM diary_reflektio_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Diary reflection migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'paivakirjamerkinta', 'reflektio', entry.id, migration.status, entry.reflektio, migration.proposed_html
    FROM paivakirjamerkinta AS entry
    JOIN diary_reflektio_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE paivakirjamerkinta AS entry
    SET reflektio = migration.proposed_html
    FROM diary_reflektio_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
