-- Convert legacy trainer assessments for follow-up discussions using the reviewed PostgreSQL preview rules.
DO $migration$
DECLARE
    unresolved text;
BEGIN
    IF pg_temp.rich_text_field_already_migrated('20261214091500') THEN
        RAISE NOTICE 'Follow-up trainer assessment migration skipped: changeset 20261214091500 already converted it';
        RETURN;
    END IF;

    -- Block concurrent writes until validation and the conversion commit together.
    LOCK TABLE seurantajakso IN SHARE ROW EXCLUSIVE MODE;

    CREATE TEMP TABLE seurantajakso_kouluttajan_arvio_migration ON COMMIT DROP AS
    WITH settings AS (
        -- U+1F642 requires review because the PDF fonts do not support it.
        SELECT '(</?([a-z][a-z0-9:-]*)([[:space:]][^<>]*)?/?>|<!--|<!doctype)' AS markup_pattern,
               U&'([\0001-\0008\000B\000C\000E-\001F\007F-\009F\200E\200F\2028-\202E\2060\2066-\2069\2756\27A2\FEFF\E000-\F8FF\+0F0000-\+0FFFFD\+100000-\+10FFFD\+01F642])'
                   AS unicode_pattern
    ), reviewed(id, source_md5) AS (
        -- Restrict reviewed formatting rules to the original normalized text.
        VALUES (956, 'ac9592cdec4891d9e65fba9b7039f9b8'),
               (2861, '5b9c70c77a11fb1853a105f645012f2c'),
               (2912, 'f70dc1216cf3dc2af62b6d2070f47cc8'),
               (2916, 'bc52b00a7421d138a6cacceab5a88d51'),
               (2919, 'e06a808910eda9b338698532db2534b5'),
               (4805, '7844975fc396758c3dde29946350218e')
    ), source AS MATERIALIZED (
        SELECT id, kouluttajan_arvio AS original,
               regexp_replace(kouluttajan_arvio, E'\r\n|\r', E'\n', 'g') AS normalized
        FROM seurantajakso
    ), prepared AS MATERIALIZED (
        SELECT src.*, review.id IS NOT NULL AS reviewed,
               CASE WHEN review.id = 4805 THEN
                   replace(src.normalized, '. ' || chr(128578) || E'\n', E'. :)\n')
                   ELSE src.normalized END AS corrected
        FROM source src
        LEFT JOIN reviewed review ON review.id = src.id AND review.source_md5 = md5(src.normalized)
    ), tab_lines_normalized AS MATERIALIZED (
        SELECT src.id, ln.line_no,
               CASE
                   WHEN strpos(ln.line, E'\t') = 0 OR ln.line ~ E'^[ \t]*$' THEN ln.line
                   WHEN src.reviewed AND src.id = 956 AND ln.line_no IN (1, 2) THEN
                       regexp_replace(ln.line, E'^([[:alpha:]][.]) *\t *(?=[^ \t])', E'\\1 ')
                   WHEN src.reviewed AND (src.id, ln.line_no) IN ((2861, 7), (2912, 6), (2916, 10), (2919, 10)) THEN
                       regexp_replace(ln.line, E'\t[ \t]*$', '')
                   ELSE repeat(' ', indent.spaces) || regexp_replace(
                       body.text, E'^([o◦•⦁–*▪→➢-]|[(]?[0-9]+([.)]|[.][)])) *\t *(?=[^ \t])', E'\\1 '
                   )
               END AS line
        FROM prepared src
        CROSS JOIN LATERAL string_to_table(src.corrected, E'\n') WITH ORDINALITY AS ln(line, line_no)
        CROSS JOIN LATERAL (
            SELECT substring(ln.line FROM E'^[ \t]*') AS prefix, ltrim(ln.line, E' \t') AS text
        ) AS body
        CROSS JOIN LATERAL (
            -- Preserve leading indents using the common four-column tab rule.
            SELECT length(substring(body.prefix FROM ' *$')) + coalesce((
                       SELECT sum(((length(part.whitespace[1]) - 1) / 4 + 1) * 4)::integer
                       FROM regexp_matches(body.prefix, E'( *\t)', 'g') AS part(whitespace)
                   ), 0) AS spaces
        ) AS indent
        WHERE strpos(src.corrected, E'\t') > 0
    ), tab_converted AS MATERIALIZED (
        SELECT id, string_agg(line, E'\n' ORDER BY line_no) AS render_text
        FROM tab_lines_normalized GROUP BY id
    ), classified AS MATERIALIZED (
        SELECT src.*, coalesce(t.render_text, src.corrected) AS render_text,
               CASE
                   WHEN original IS NULL THEN 'null'
                   WHEN btrim(normalized, E' \t\n' || chr(160) || chr(8239)) = '' THEN 'blank'
                   WHEN original ~* s.markup_pattern THEN 'review_markup'
                   WHEN corrected ~ s.unicode_pattern THEN 'review_unicode'
                   WHEN strpos(t.render_text, E'\t') > 0 THEN 'review_tabs'
                   ELSE 'ready'
               END AS status
        FROM prepared src LEFT JOIN tab_converted t USING (id) CROSS JOIN settings s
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
    UPDATE seurantajakso_kouluttajan_arvio_migration AS migration
    SET proposed_html = pg_temp.rich_text_plain_to_html(migration.fallback_text),
        status = 'fallback:' || migration.status
    WHERE status NOT IN ('ready', 'null', 'blank');

    IF EXISTS (SELECT 1 FROM seurantajakso_kouluttajan_arvio_migration WHERE status LIKE 'fallback:%' AND proposed_html IS NULL) THEN
        RAISE EXCEPTION 'Rich-text migration of seurantajakso_kouluttajan_arvio_migration produced no HTML for a non-empty value';
    END IF;

    SELECT string_agg(format('%s=%s (first id %s)', status, entries, first_id), ', ' ORDER BY status)
    INTO unresolved
    FROM (
        SELECT status, count(*) AS entries, min(id) AS first_id
        FROM seurantajakso_kouluttajan_arvio_migration
        WHERE status LIKE 'fallback:%'
        GROUP BY status
    ) AS fallback;

    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'Follow-up trainer assessment migration used the generic conversion: %', unresolved;
    END IF;

    INSERT INTO rich_text_migration_backup (table_name, column_name, row_id, status, original_value, migrated_value)
    SELECT 'seurantajakso', 'kouluttajan_arvio', entry.id, migration.status, entry.kouluttajan_arvio, migration.proposed_html
    FROM seurantajakso AS entry
    JOIN seurantajakso_kouluttajan_arvio_migration AS migration ON migration.id = entry.id
    WHERE migration.status = 'ready' OR migration.status LIKE 'fallback:%'
    ON CONFLICT DO NOTHING;

    UPDATE seurantajakso AS entry
    SET kouluttajan_arvio = migration.proposed_html
    FROM seurantajakso_kouluttajan_arvio_migration AS migration
    WHERE entry.id = migration.id AND (migration.status = 'ready' OR migration.status LIKE 'fallback:%');
END;
$migration$;
