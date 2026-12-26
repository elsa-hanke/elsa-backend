-- Convert legacy follow-up self-assessments using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261214191000') THEN
        RAISE NOTICE 'Follow-up self-assessment migration skipped: changeset 20261214191000 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE seurantajakso IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE seurantajakso_oma_arviointi_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               -- List markers verified in the follow-up fields.
               E'^( *([•o-]|[0-9]+[.)])) *\t *(?=[^ \t])' AS list_tab_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2713\2756\27A2\FEFF\FFFD\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD\+01F300-\+01FAFF])'
                   AS unicode_pattern
    ), reviewed(id, source_md5) AS (
        -- Apply row-specific formatting only to the reviewed normalized value.
        VALUES (154, 'db628f6f9e31bb3dfa62208abb94dcf0'),
               (2607, '23b9eb547373ecc9969ff09913012d14'),
               (4547, '1f6c793a625624558bfeeb4b421f6ebd'),
               (5365, '5b08d75d94a0d9ddefc7b7e3a8dffdde'),
               (5398, '18ffae4e06e8d50166fdbf8a4608d41d'),
               (5755, 'bc371fd69f2b95ce6b742c6d4cd1aaf7')
    ), source AS MATERIALIZED (
        SELECT id, oma_arviointi AS original,
               regexp_replace(oma_arviointi, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM seurantajakso
    ), prepared AS MATERIALIZED (
        SELECT src.*, review.id IS NOT NULL AS reviewed,
               CASE review.id
                   WHEN 5365 THEN replace(src.normalized, chr(128522), ':)')
                   WHEN 5398 THEN replace(src.normalized, chr(61664), '->')
                   ELSE src.normalized
               END AS corrected
        FROM source src
        LEFT JOIN reviewed review ON review.id = src.id AND review.source_md5 = md5(src.normalized)
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT src.id, ln.line_no,
               CASE
                   WHEN src.reviewed AND (src.id, ln.line_no) IN ((154,4),(154,14),(2607,8),(2607,9),(2607,10)) THEN
                       regexp_replace(ln.line, E'^([[:upper:]]{1,2}[.]) *\t *(?=[^ \t])', E'\\1 ')
                   WHEN src.reviewed AND src.id = 5755 AND ln.line_no = 65 THEN
                       regexp_replace(ln.line, E' +\t *(?=[^ \t])', ' ')
                   ELSE regexp_replace(ln.line, s.list_tab_pattern, E'\\1 ')
               END AS line,
               src.reviewed AND src.id = 4547 AND ln.line_no IN (3,4,7,8) AS table_line
        FROM prepared src
        CROSS JOIN settings s
        CROSS JOIN LATERAL string_to_table(src.corrected, E'\n') WITH ORDINALITY AS ln(line, line_no)
        WHERE strpos(src.corrected, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS render_text,
               bool_or(NOT table_line AND strpos(line, E'\t') > 0) AS has_unresolved_tab
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.render_text, src.corrected) AS render_text,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN coalesce(t.render_text, src.corrected) ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN t.has_unresolved_tab THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM prepared src LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) + 1 AS line_count,
               coalesce(t.table_line, false) AS table_line,
               -- Keep the blank line before the first table on the editor round trip.
               c.reviewed AND c.id = 4547 AND ln.line_no = 2 AND ln.line = '' AS empty_before_table,
               CASE WHEN c.reviewed AND c.id = 4547 THEN
                   CASE WHEN ln.line_no < 3 THEN 0
                        WHEN ln.line_no < 5 THEN 1
                        WHEN ln.line_no < 7 THEN 2
                        WHEN ln.line_no < 9 THEN 3
                        ELSE 4 END
                   ELSE 0 END AS block_no
        FROM classified c
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
        LEFT JOIN tab_lines_normalized t ON t.id = c.id AND t.line_no = ln.line_no
        WHERE c.status = 'ready'
    ), rendered_lines AS (
        SELECT l.id, l.line_no, l.block_no, l.table_line,
               string_agg(
                   CASE
                       WHEN cells.text = '' AND (l.line_no IN (1, l.line_count) OR l.empty_before_table) THEN '&nbsp;'
                       WHEN cells.text ~ '(^ | $|  )' THEN (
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
                               FROM regexp_matches(cells.text, '([^ ]+| +)', 'g') WITH ORDINALITY AS found(piece, piece_no)
                           ) AS tokens
                       )
                       ELSE replace(replace(replace(cells.text, '&', '&amp;'), '<', '&lt;'), '>', '&gt;')
                   END, '</td><td>' ORDER BY cells.cell_no
               ) AS html
        FROM ready_lines l
        CROSS JOIN LATERAL unnest(string_to_array(l.line, E'\t') || CASE WHEN l.line = '' THEN ARRAY[''] ELSE ARRAY[]::text[] END)
            WITH ORDINALITY AS cells(text, cell_no)
        GROUP BY l.id, l.line_no, l.block_no, l.table_line
    ), rendered_blocks AS (
        SELECT id, block_no,
               CASE WHEN table_line THEN '<table><tbody><tr><td>' ||
                   string_agg(html, '</td></tr><tr><td>' ORDER BY line_no) || '</td></tr></tbody></table>'
                   ELSE '<p>' || string_agg(html, '<br />' ORDER BY line_no) || '</p>' END AS html
        FROM rendered_lines GROUP BY id, block_no, table_line
    ), rendered AS MATERIALIZED (
        SELECT id, string_agg(html, '' ORDER BY block_no) AS proposed_html
        FROM rendered_blocks GROUP BY id
    ), checked AS (
        SELECT c.id, c.status, c.render_text, r.proposed_html,
               (length(flat.html) - length(replace(flat.html, '<br />', ''))) / 6 AS proposed_line_breaks,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) AS original_line_breaks,
               -- Recover logical line breaks and column separators before decoding literal text.
               replace(replace(replace(replace(replace(replace(
                   substr(flat.html, 4, length(flat.html) - 7),
                   '</td><td>', E'\t'), '<br />', E'\n'), '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&') <>
                   CASE WHEN left(c.render_text, 1) = E'\n' THEN ' ' ELSE '' END ||
                   c.render_text || CASE WHEN right(c.render_text, 1) = E'\n' THEN ' ' ELSE '' END AS text_mismatch,
               ROW(length(c.normalized) - length(replace(c.normalized, chr(160), '')),
                   length(c.normalized) - length(replace(c.normalized, chr(8194), '')),
                   length(c.normalized) - length(replace(c.normalized, chr(8239), ''))) <>
               ROW(length(r.proposed_html) - length(replace(r.proposed_html, chr(160), '')),
                   length(r.proposed_html) - length(replace(r.proposed_html, chr(8194), '')),
                   length(r.proposed_html) - length(replace(r.proposed_html, chr(8239), ''))) AS space_codepoint_mismatch
        FROM classified c LEFT JOIN rendered r USING (id)
        CROSS JOIN LATERAL (
            SELECT regexp_replace(
                CASE WHEN c.reviewed AND c.id = 4547 THEN
                    replace(r.proposed_html, '<br />&nbsp;</p><table>', '<br /></p><table>')
                    ELSE r.proposed_html END,
                '</p><table><tbody><tr><td>|</td></tr><tr><td>|</td></tr></tbody></table><p>', '<br />', 'g') AS html
        ) AS flat
    )
    SELECT id, render_text AS fallback_text, proposed_html,
           CASE
               WHEN status <> 'ready' THEN status
               WHEN proposed_html IS NULL THEN 'missing_html'
               WHEN proposed_line_breaks <> original_line_breaks THEN 'line_break_mismatch'
               WHEN text_mismatch THEN 'text_mismatch'
               WHEN space_codepoint_mismatch THEN 'space_codepoint_mismatch'
               ELSE 'ready'
           END AS status
    FROM checked;

    -- Rows outside the reviewed rules get the generic conversion instead of stopping the release.
    -- It starts from the corrected text, so the reviewed repairs above are kept.
    UPDATE seurantajakso_oma_arviointi_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM seurantajakso_oma_arviointi_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of seurantajakso_oma_arviointi_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM seurantajakso_oma_arviointi_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Follow-up self-assessment migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'seurantajakso', 'oma_arviointi', entry.id, migration.status, entry.oma_arviointi, migration.proposed_html
    FROM seurantajakso AS entry
    JOIN seurantajakso_oma_arviointi_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE seurantajakso AS entry
    SET oma_arviointi = migration.proposed_html
    FROM seurantajakso_oma_arviointi_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
