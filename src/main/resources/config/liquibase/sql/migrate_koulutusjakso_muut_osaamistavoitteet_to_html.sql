-- Convert legacy training period goals using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261212163000') THEN
        RAISE NOTICE 'Training period goals migration skipped: changeset 20261212163000 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE koulutusjakso IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE koulutusjakso_muut_osaamistavoitteet_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F\0085\2028\2029\E000-\F8FF])' AS unicode_pattern
    ), reviewed_layouts(id, source_md5, first_line, last_line, columns) AS (
        VALUES (180, 'd12f30a80c4da27f5eb5384f5dde3238', 4, 7, 3),
               (8758, '24178bc8d80b7bf97ae9dda16b1ba4c7', 7, 11, 3),
               (9873, 'f5214cfc63c27b16d03685f85ec4f3e6', 17, 26, 2)
    ), source AS MATERIALIZED (
        SELECT id, muut_osaamistavoitteet AS original,
               regexp_replace(muut_osaamistavoitteet, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM koulutusjakso
    ), repaired AS MATERIALIZED (
        SELECT src.*,
               CASE
                   -- The two records use the private-use glyph between phrases as an arrow.
                   WHEN (id = 6641 AND md5(normalized) = '6772bcb5bb7c3841d746233142c77451')
                     OR (id = 9845 AND md5(normalized) = 'a723a9542769b5c39a70e0f33e2a9fff')
                       THEN replace(normalized, U&'\F0E0', '->')
                   WHEN id = 8480 AND md5(normalized) = 'c1c28cb7f16cec2422944122252df669'
                       THEN regexp_replace(normalized, U&'(^[ \0009]*)\F06F(?=[ \0009])', E'\\1' || '□', 'gn')
                   ELSE normalized
               END AS repaired_text
        FROM source AS src
    ), prepared AS MATERIALIZED (
        SELECT r.*,
               -- The backend PDF sanitizer already uses these two glyph mappings.
               regexp_replace(
                   regexp_replace(r.repaired_text, U&'(^[ \0009]*)\F0A7(?=[ \0009])', E'\\1' || '◦', 'gn'),
                   U&'(^[ \0009]*)\F0B7(?=[ \0009])', E'\\1' || '•', 'gn'
               ) AS corrected
        FROM repaired AS r
    ), normalized_lines AS MATERIALIZED (
        SELECT p.id, ln.line_no, l.first_line, l.last_line, l.columns,
               CASE
                   WHEN l.id IS NOT NULL AND ln.line_no BETWEEN l.first_line AND l.last_line THEN ln.line
                   WHEN strpos(ln.line, E'\t') = 0 THEN ln.line
                   ELSE repeat(' ', indent.spaces) ||
                       CASE
                           WHEN repair.id = 618 AND ln.line_no IN (2, 5)
                               THEN replace(markers.text, E'•\t', '• ')
                           WHEN repair.id = 5764 AND ln.line_no IN (1, 8)
                               THEN regexp_replace(markers.text, E'^(1[ab])\t *(?=[^ \t])', E'\\1 ')
                           ELSE markers.text
                       END
               END AS line
        FROM prepared AS p
        LEFT JOIN reviewed_layouts AS l ON l.id = p.id AND l.source_md5 = md5(p.normalized)
        LEFT JOIN (VALUES (618, '3d905baa105bb91a78b4fe57a1a7458e'),
                          (5764, '997f72795d534a0f600ba3e072f80ec4'))
            AS repair(id, source_md5) ON repair.id = p.id AND repair.source_md5 = md5(p.normalized)
        CROSS JOIN LATERAL string_to_table(p.corrected, E'\n') WITH ORDINALITY AS ln(line, line_no)
        CROSS JOIN LATERAL (
            SELECT CASE WHEN ln.line ~ E'^[ \t]*\t[ \t]*$' THEN ''
                        ELSE regexp_replace(ln.line, E'\t[ \t]*$', '') END AS text
        ) AS clean
        CROSS JOIN LATERAL (
            SELECT substring(clean.text FROM E'^[ \t]*') AS prefix, ltrim(clean.text, E' \t') AS text
        ) AS body
        CROSS JOIN LATERAL (
            -- Preserve the visual indentation with the four-column stops used for diary fields.
            SELECT length(substring(body.prefix FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(body.prefix, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent
        CROSS JOIN LATERAL (
            SELECT regexp_replace(
                body.text, E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])', E'\\1 '
            ) AS text
        ) AS markers
        WHERE strpos(p.corrected, E'\t') > 0
    ), prepared_rows AS MATERIALIZED (
        SELECT id, first_line, last_line, columns,
               string_agg(line, E'\n' ORDER BY line_no) AS render_text,
               bool_or(strpos(line, E'\t') > 0 AND
                   (first_line IS NULL OR line_no NOT BETWEEN first_line AND last_line)) AS has_unresolved_tab
        FROM normalized_lines
        GROUP BY id, first_line, last_line, columns
    ), classified AS MATERIALIZED (
        SELECT p.*, coalesce(r.render_text, p.corrected) AS render_text, r.first_line, r.last_line, r.columns,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(original, E' \t\r\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN corrected ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN r.has_unresolved_tab THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM prepared AS p LEFT JOIN prepared_rows AS r USING (id) CROSS JOIN settings AS s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no,
               CASE
                   WHEN ln.line_no BETWEEN c.first_line AND c.last_line THEN 'table'
                   WHEN ln.line_no > c.last_line THEN 'after'
                   ELSE 'before'
               END AS segment,
               c.columns
        FROM classified AS c
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        WHERE c.status = 'ready'
    ), cells AS (
        SELECT l.*, parts.content, parts.cell_no, cardinality(split.parts) AS cell_count
        FROM ready_lines AS l
        CROSS JOIN LATERAL (
            -- Adjacent tabs in these layouts are padding. A short row spans its remaining columns.
            SELECT CASE WHEN l.segment = 'table' THEN regexp_split_to_array(l.line, E'[ \t]*\t[ \t]*')
                        ELSE ARRAY[l.line] END AS parts
        ) AS split
        CROSS JOIN LATERAL unnest(split.parts) WITH ORDINALITY AS parts(content, cell_no)
    ), rendered_lines AS (
        SELECT l.id, l.line_no, l.segment,
               CASE WHEN l.segment = 'table' THEN '<tr>' || string_agg(
                        '<td' || CASE WHEN l.cell_no = l.cell_count AND l.cell_count < l.columns
                            THEN ' colspan="' || (l.columns - l.cell_count + 1) || '"' ELSE '' END ||
                            '>' || coalesce(nullif(parts.html, ''), '&nbsp;') || '</td>',
                        '' ORDER BY l.cell_no
                    ) || '</tr>'
                    ELSE coalesce(max(parts.html), '')
               END AS html
        FROM cells AS l
        CROSS JOIN LATERAL (
            SELECT string_agg(
                       CASE
                           WHEN left(piece[1], 1) <> ' ' THEN
                               replace(replace(replace(piece[1], '&', '&amp;'), '<', '&lt;'), '>', '&gt;')
                           WHEN piece_no = 1 OR piece_no = piece_count THEN repeat('&nbsp;', length(piece[1]))
                           ELSE repeat('&nbsp;', length(piece[1]) - 1) || ' '
                       END, '' ORDER BY piece_no
                   ) AS html
            FROM (
                SELECT piece, piece_no, count(*) OVER () AS piece_count
                FROM regexp_matches(l.content, '([^ ]+| +)', 'g') WITH ORDINALITY AS found(piece, piece_no)
            ) AS tokens
        ) AS parts
        GROUP BY l.id, l.line_no, l.segment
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
        FROM segment_lines
        GROUP BY id, segment
    ), rendered AS MATERIALIZED (
        SELECT id, string_agg(html, '' ORDER BY segment_start) AS proposed_html,
               sum(
                   CASE WHEN left(html, 7) = '<table>' THEN
                            (length(html) - length(replace(html, '<tr>', ''))) / 4
                        ELSE 1 + (length(html) - length(replace(html, '<br />', ''))) / 6
                   END
               ) - 1 AS proposed_line_breaks
        FROM rendered_segments
        GROUP BY id
    )
    SELECT c.id, c.render_text AS fallback_text, r.proposed_html,
           CASE
               WHEN c.status <> 'ready' THEN c.status
               WHEN r.proposed_html IS NULL THEN 'missing_html'
               WHEN r.proposed_line_breaks <> length(c.normalized) - length(replace(c.normalized, E'\n', ''))
                   THEN 'line_break_mismatch'
               WHEN regexp_replace(
                   replace(replace(replace(replace(
                       regexp_replace(r.proposed_html, '<[^>]+>', '', 'g'),
                       '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&'),
                   '[[:space:]]', '', 'g'
               ) <> regexp_replace(c.corrected, '[[:space:]]', '', 'g') THEN 'text_mismatch'
               ELSE 'ready'
           END AS status
    FROM classified AS c
    LEFT JOIN rendered AS r USING (id);

    -- Rows outside the reviewed rules get the generic conversion instead of stopping the release.
    -- It starts from the corrected text, so the reviewed repairs above are kept.
    UPDATE koulutusjakso_muut_osaamistavoitteet_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM koulutusjakso_muut_osaamistavoitteet_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of koulutusjakso_goals_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM koulutusjakso_muut_osaamistavoitteet_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Training period goals migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'koulutusjakso', 'muut_osaamistavoitteet', entry.id, migration.status, entry.muut_osaamistavoitteet, migration.proposed_html
    FROM koulutusjakso AS entry
    JOIN koulutusjakso_muut_osaamistavoitteet_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE koulutusjakso AS entry
    SET muut_osaamistavoitteet = migration.proposed_html
    FROM koulutusjakso_muut_osaamistavoitteet_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
