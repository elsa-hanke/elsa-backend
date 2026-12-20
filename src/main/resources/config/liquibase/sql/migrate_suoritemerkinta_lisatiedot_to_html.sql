-- Convert legacy performance entry details using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261212170000') THEN
        RAISE NOTICE 'Performance entry details migration skipped: changeset 20261212170000 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE suoritemerkinta IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE suoritemerkinta_lisatiedot_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD])'
                   AS unicode_pattern
    ), reviewed_inline_tabs(id, source_md5) AS (
        VALUES (12498, '82d4005e30eed153a221f3218030ff5c'),
               (12499, 'b1e1aee545f7a9fa278758ddefec49da'),
               (12500, '680ff371aca630a3f9990a20f42d1afc'),
               (12501, 'cef38cb440124568b2d766d80ba2f355'),
               (12502, '71aef62acee21923ec7253c880780c60'),
               (12503, 'e1c1f42908ce11fb99b454f6c98a341e'),
               (12505, '8189ef74680b5b62eae92875ca625914'),
               (12506, '5b846a803f169093bb6da3ac1298272b'),
               (12507, 'ff34a93d307931b54f902d1c95b7706d'),
               (12508, '90bbf68e91d82e4839517e0a75db5230'),
               (13877, '6a911a522054d6cb9a9186d3f63c51de'),
               (119205, '9de0f7e9cdee8dc8737f4224a288421f'),
               (119206, 'ffd06e181bdea9fde65da18f37db5afb')
    ), reviewed_layouts(id, source_md5, first_line, last_line) AS (
        VALUES (185806, '09004f5ff20ced9c0fe04078315cb073', 17, 22)
    ), source AS MATERIALIZED (
        SELECT id, lisatiedot AS original,
               regexp_replace(lisatiedot, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM suoritemerkinta
    ), line_breaks_normalized AS MATERIALIZED (
        SELECT src.*,
               CASE
                   -- Treat each vertical tab as its own line break, including next to LF.
                   WHEN strpos(normalized, chr(11)) > 0
                        AND btrim(normalized, E' \t\n' || chr(11) || chr(160) || chr(8239)) <> ''
                       THEN replace(normalized, chr(11), E'\n')
                   ELSE normalized
               END AS with_line_breaks
        FROM source src
    ), repaired AS MATERIALIZED (
        SELECT src.*,
               CASE
                   -- Remove the reviewed control between two parts of one word.
                   WHEN id = 8351 AND md5(normalized) = '19a656c6c234c6bbc92582c7c4dfa528'
                       THEN replace(with_line_breaks, chr(2), '')
                   -- Remove the isolated control character while keeping the blank line and its spaces.
                   WHEN strpos(with_line_breaks, chr(4)) > 0
                        AND btrim(with_line_breaks, E' \t\n' || chr(4) || chr(160) || chr(8239)) <> ''
                       THEN regexp_replace(with_line_breaks, U&'^([ \0009]*)\0004([ \0009]*)$', E'\\1\\2', 'gn')
                   ELSE with_line_breaks
               END AS corrected
        FROM line_breaks_normalized src
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT r.id, ln.line_no, layout.first_line, layout.last_line,
               CASE
                   WHEN ln.line_no BETWEEN layout.first_line AND layout.last_line THEN ln.line
                   WHEN strpos(ln.line, E'\t') = 0 THEN ln.line
                   WHEN inline_review.id IS NOT NULL THEN
                       repeat(' ', indent.spaces) || regexp_replace(marker.text, E'[ \t]*\t[ \t]*', ' ', 'g')
                   ELSE repeat(' ', indent.spaces) || marker.text
               END AS line
        FROM repaired r
        LEFT JOIN reviewed_inline_tabs AS inline_review ON inline_review.id = r.id AND inline_review.source_md5 = md5(r.normalized)
        LEFT JOIN reviewed_layouts AS layout ON layout.id = r.id AND layout.source_md5 = md5(r.normalized)
        CROSS JOIN LATERAL string_to_table(r.corrected, E'\n') WITH ORDINALITY AS ln(line, line_no)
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
        WHERE strpos(r.corrected, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, first_line, last_line, string_agg(line, E'\n' ORDER BY line_no) AS render_text,
               bool_or(strpos(line, E'\t') > 0 AND
                   (first_line IS NULL OR line_no NOT BETWEEN first_line AND last_line)) AS has_unresolved_tab
        FROM tab_lines_normalized GROUP BY id, first_line, last_line
    ), classified AS MATERIALIZED (
        SELECT r.*, coalesce(t.render_text, r.corrected) AS render_text, t.first_line, t.last_line,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN corrected ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN t.has_unresolved_tab THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM repaired r LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no,
               CASE
                   WHEN ln.line_no BETWEEN c.first_line AND c.last_line THEN 'table'
                   WHEN ln.line_no > c.last_line THEN 'after'
                   ELSE 'before'
               END AS segment
        FROM classified c
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        WHERE c.status = 'ready'
    ), cells AS (
        SELECT l.id, l.line_no, l.segment, cell.text, cell.cell_no
        FROM ready_lines l
        CROSS JOIN LATERAL unnest(
            CASE WHEN l.segment = 'table' THEN regexp_split_to_array(l.line, E'[ \t]*\t[ \t]*')
                 ELSE ARRAY[l.line] END
        ) WITH ORDINALITY AS cell(text, cell_no)
    ), rendered_cells AS (
        SELECT c.id, c.line_no, c.segment, c.cell_no,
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
        SELECT id, line_no, segment,
               CASE WHEN segment = 'table' THEN
                        '<tr>' || string_agg('<td>' || coalesce(nullif(html, ''), '&nbsp;') || '</td>', '' ORDER BY cell_no) || '</tr>'
                    ELSE max(html)
               END AS html
        FROM rendered_cells
        GROUP BY id, line_no, segment
    ), segment_lines AS (
        SELECT *, min(line_no) OVER (PARTITION BY id, segment) AS first_line,
               max(line_no) OVER (PARTITION BY id, segment) AS last_line
        FROM rendered_lines
    ), rendered_segments AS (
        SELECT id, min(first_line) AS segment_start,
               CASE WHEN segment = 'table' THEN
                        '<table><tbody>' || string_agg(html, '' ORDER BY line_no) || '</tbody></table>'
                    ELSE '<p>' || string_agg(
                        CASE WHEN html = '' AND line_no IN (first_line, last_line) THEN '&nbsp;' ELSE html END,
                        '<br />' ORDER BY line_no
                    ) || '</p>'
               END AS html
        FROM segment_lines GROUP BY id, segment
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
        SELECT c.id, c.status, c.normalized, c.corrected, c.render_text, c.first_line IS NOT NULL AS has_table,
               r.proposed_html, r.proposed_line_breaks,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) AS original_line_breaks,
               length(c.corrected) - length(replace(c.corrected, E'\n', '')) AS expected_line_breaks,
               regexp_replace(
                   replace(replace(replace(replace(
                       regexp_replace(r.proposed_html, '<[^>]+>', '', 'g'),
                       '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&'),
                   '[[:space:]]', '', 'g'
               ) <> regexp_replace(c.corrected, '[[:space:]]', '', 'g') AS text_mismatch
        FROM classified c LEFT JOIN rendered r USING (id)
    )
    SELECT id, render_text AS fallback_text, proposed_html,
           CASE
               WHEN status <> 'ready' THEN status
               WHEN proposed_html IS NULL THEN 'missing_html'
               WHEN proposed_line_breaks <> expected_line_breaks THEN 'line_break_mismatch'
               WHEN text_mismatch THEN 'text_mismatch'
               ELSE 'ready'
           END AS status
    FROM checked;

    -- Rows outside the reviewed rules get the generic conversion instead of stopping the release.
    -- It starts from the corrected text, so the reviewed repairs above are kept.
    UPDATE suoritemerkinta_lisatiedot_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM suoritemerkinta_lisatiedot_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of suoritemerkinta_lisatiedot_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM suoritemerkinta_lisatiedot_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Performance entry details migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'suoritemerkinta', 'lisatiedot', entry.id, migration.status, entry.lisatiedot, migration.proposed_html
    FROM suoritemerkinta AS entry
    JOIN suoritemerkinta_lisatiedot_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE suoritemerkinta AS entry
    SET lisatiedot = migration.proposed_html
    FROM suoritemerkinta_lisatiedot_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
