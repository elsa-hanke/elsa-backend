-- Convert legacy interim-assessment development actions using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261216121000') THEN
        RAISE NOTICE 'Interim-assessment development actions migration skipped: changeset 20261216121000 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE koejakson_valiarviointi IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE koejakson_valiarviointi_kehittamistoimenpiteet_migration ON COMMIT DROP AS
    WITH settings AS (
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               -- Use one space after ordinary list markers.
               E'^( *([•o-]|[0-9]+[.)])) *\t *(?=[^ \t])' AS list_tab_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2713\2756\27A2\FEFF\FFFD\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD\+01F1E6-\+01F1FF\+01F300-\+01FAFF])'
                   AS unicode_pattern
    ), reviewed(id, source_md5) AS (
        -- The contextual fixes apply only to the normalized values verified in the UI.
        VALUES (2434, '924c62bac89bf240de896b2271725ff7'),
               (3045, '0e6f197f3a5d77f667cbb3c6a87e0b5c')
    ), source AS MATERIALIZED (
        SELECT id, kehittamistoimenpiteet AS original,
               regexp_replace(kehittamistoimenpiteet, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM koejakson_valiarviointi
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT src.id, ln.line_no,
               CASE
                   WHEN review.id = 2434 AND ln.line_no = 1 THEN
                       replace(ln.line, '.' || chr(9), '. ')
                   WHEN review.id = 3045 AND ln.line_no = 17 AND left(ln.line, 3) = ' ' || chr(9) || '-' THEN
                       repeat(' ', 8) || substr(ln.line, 3)
                   ELSE regexp_replace(ln.line, s.list_tab_pattern, E'\\1 ')
               END AS line
        FROM source src
        LEFT JOIN reviewed review ON review.id = src.id AND review.source_md5 = md5(src.normalized)
        CROSS JOIN settings s
        CROSS JOIN LATERAL string_to_table(src.normalized, E'\n') WITH ORDINALITY AS ln(line, line_no)
        WHERE strpos(src.normalized, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS render_text
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.render_text, src.normalized) AS render_text,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN coalesce(t.render_text, src.normalized) ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN strpos(t.render_text, E'\t') > 0 THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM source src LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
    ), ready_lines AS (
        SELECT c.id, ln.line, ln.line_no,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) + 1 AS line_count
        FROM classified c
        CROSS JOIN LATERAL string_to_table(c.render_text, E'\n') WITH ORDINALITY AS ln(line, line_no)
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
        SELECT c.id, c.status, c.render_text, r.proposed_html,
               (length(r.proposed_html) - length(replace(r.proposed_html, '<br />', ''))) / 6 AS proposed_line_breaks,
               length(c.normalized) - length(replace(c.normalized, E'\n', '')) AS original_line_breaks,
               -- Decode only the tags and entities generated by this conversion. A blank
               -- first or last line intentionally contains a placeholder space in HTML.
               replace(replace(replace(replace(replace(
                   substr(r.proposed_html, 4, length(r.proposed_html) - 7),
                   '<br />', E'\n'), '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&') <>
                   CASE WHEN left(c.render_text, 1) = E'\n' THEN ' ' ELSE '' END ||
                   c.render_text || CASE WHEN right(c.render_text, 1) = E'\n' THEN ' ' ELSE '' END AS text_mismatch,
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
    UPDATE koejakson_valiarviointi_kehittamistoimenpiteet_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM koejakson_valiarviointi_kehittamistoimenpiteet_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of koejakson_valiarviointi_kehittamistoimenpiteet_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM koejakson_valiarviointi_kehittamistoimenpiteet_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Interim-assessment development actions migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'koejakson_valiarviointi', 'kehittamistoimenpiteet', entry.id, migration.status, entry.kehittamistoimenpiteet, migration.proposed_html
    FROM koejakson_valiarviointi AS entry
    JOIN koejakson_valiarviointi_kehittamistoimenpiteet_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE koejakson_valiarviointi AS entry
    SET kehittamistoimenpiteet = migration.proposed_html
    FROM koejakson_valiarviointi_kehittamistoimenpiteet_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
