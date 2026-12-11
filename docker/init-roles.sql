-- Bootstrap of 3 least-privilege roles on fresh PostgreSQL 17 cluster initialization
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'querylandia_owner') THEN
        CREATE ROLE querylandia_owner LOGIN PASSWORD 'ql_owner_dev' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'querylandia_ro') THEN
        CREATE ROLE querylandia_ro LOGIN PASSWORD 'ql_ro_dev' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'querylandia_sandbox') THEN
        CREATE ROLE querylandia_sandbox LOGIN PASSWORD 'ql_sandbox_dev' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION;
    END IF;
END
$$;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
REVOKE TEMP ON DATABASE querylandia FROM PUBLIC;
GRANT CREATE ON DATABASE querylandia TO querylandia_owner;

-- Read-only role hardening (PG 17 defense-in-depth)
ALTER ROLE querylandia_ro SET default_transaction_read_only = on;
ALTER ROLE querylandia_ro SET search_path = 'ql_sandbox';
ALTER ROLE querylandia_ro SET statement_timeout = '5000ms';
ALTER ROLE querylandia_ro SET transaction_timeout = '8000ms';
ALTER ROLE querylandia_ro SET lock_timeout = '1000ms';
ALTER ROLE querylandia_ro SET idle_in_transaction_session_timeout = '3000ms';
ALTER ROLE querylandia_ro SET work_mem = '16MB';
ALTER ROLE querylandia_ro SET temp_file_limit = '64MB';
ALTER ROLE querylandia_ro SET max_parallel_workers_per_gather = 0;

-- Sandbox DDL-via-SECURITY-DEFINER role hardening
ALTER ROLE querylandia_sandbox SET search_path = 'sandbox_admin, ql_sandbox';
ALTER ROLE querylandia_sandbox SET statement_timeout = '15000ms';
ALTER ROLE querylandia_sandbox SET transaction_timeout = '20000ms';
ALTER ROLE querylandia_sandbox SET lock_timeout = '2000ms';
ALTER ROLE querylandia_sandbox SET maintenance_work_mem = '64MB';
ALTER ROLE querylandia_sandbox SET temp_file_limit = '128MB';

-- Safe physical B+Tree inspection encapsulated via SECURITY DEFINER (no superuser needed for querylandia_ro)
CREATE EXTENSION IF NOT EXISTS pageinspect;
CREATE SCHEMA IF NOT EXISTS btree_inspect;

CREATE OR REPLACE FUNCTION btree_inspect.read_btree_pages(p_schema text, p_index text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $fn$
DECLARE
    v_idx_oid oid;
    v_idx_name text;
    v_tbl_schema text;
    v_tbl_name text;
    v_lead_col text;
    v_total_pages int;
    v_meta record;
    v_root_blk bigint;
    v_level bigint;
    v_root_stats record;
    v_child_blks bigint[];
    v_branch_blks bigint[];
    v_leaf_blks bigint[];
    v_branches jsonb := '[]'::jsonb;
    v_leaves jsonb := '[]'::jsonb;
    v_leaf_item jsonb;
    v_root_keys jsonb := '[]'::jsonb;
    v_b_stats record;
    v_b_children bigint[];
    v_l_blk bigint;
    v_pick_idx int;
    v_i int;
    v_cnt int;
    v_max_picks int;

    -- Leaf helper variables
    v_l_stats record;
    v_first_tid text;
    v_last_tid text;
    v_first_val text;
    v_last_val text;
    v_l_keys jsonb;
    v_branch_first_keys text[];
    v_b_key text;
BEGIN
    SELECT c.oid, quote_ident(n.nspname) || '.' || quote_ident(c.relname), tn.nspname, tc.relname, c.relpages, a.attname
    INTO v_idx_oid, v_idx_name, v_tbl_schema, v_tbl_name, v_total_pages, v_lead_col
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    JOIN pg_index ix ON ix.indexrelid = c.oid
    JOIN pg_am am ON am.oid = c.relam
    JOIN pg_class tc ON tc.oid = ix.indrelid
    JOIN pg_namespace tn ON tn.oid = tc.relnamespace
    LEFT JOIN pg_attribute a ON a.attrelid = tc.oid AND a.attnum = (string_to_array(ix.indkey::text, ' '))[1]::smallint AND a.attnum > 0
    WHERE n.nspname = p_schema
      AND c.relname = p_index
      AND c.relkind = 'i'
      AND am.amname = 'btree'
    LIMIT 1;

    IF v_idx_oid IS NULL THEN
        RETURN NULL;
    END IF;

    SELECT root, level, fastroot, fastlevel
    INTO v_meta
    FROM bt_metap(v_idx_name);

    v_root_blk := COALESCE(NULLIF(v_meta.fastroot, 0::bigint), v_meta.root, 0::bigint);
    v_level := COALESCE(NULLIF(v_meta.fastlevel, 0::bigint), v_meta.level, 0::bigint);

    IF v_root_blk = 0 OR v_total_pages = 0 THEN
        RETURN jsonb_build_object(
            'source', 'PAGEINSPECT',
            'rootBlock', 0,
            'treeHeight', 1,
            'totalIndexPages', v_total_pages,
            'root', NULL,
            'branches', '[]'::jsonb,
            'leaves', '[]'::jsonb
        );
    END IF;

    SELECT blkno, live_items, dead_items, free_size, btpo_next
    INTO v_root_stats
    FROM bt_page_stats(v_idx_name, v_root_blk);

    -- Build sampled leaf blocks list (either level=0 leaf, level=1 root->leaves, or level>=2 root->branches->leaves)
    IF v_level = 0 THEN
        v_leaf_blks := ARRAY[v_root_blk];
    ELSIF v_level = 1 THEN
        SELECT COALESCE(array_agg((regexp_match(ctid::text, '^\((\d+),'))[1]::bigint ORDER BY itemoffset), ARRAY[]::bigint[])
        INTO v_child_blks
        FROM bt_page_items(v_idx_name, v_root_blk)
        WHERE itemoffset > CASE WHEN COALESCE(v_root_stats.btpo_next, 0) <> 0 THEN 1 ELSE 0 END
          AND COALESCE(dead, false) = false;

        v_cnt := COALESCE(array_length(v_child_blks, 1), 0);
        v_leaf_blks := ARRAY[]::bigint[];
        IF v_cnt > 0 THEN
            v_max_picks := LEAST(6, v_cnt);
            FOR v_i IN 0..(v_max_picks - 1) LOOP
                IF v_max_picks = 1 THEN
                    v_pick_idx := 1;
                ELSE
                    v_pick_idx := 1 + ((v_i * (v_cnt - 1)) / (v_max_picks - 1));
                END IF;
                v_leaf_blks := array_append(v_leaf_blks, v_child_blks[v_pick_idx]);
            END LOOP;
        END IF;
    ELSE
        SELECT COALESCE(array_agg((regexp_match(ctid::text, '^\((\d+),'))[1]::bigint ORDER BY itemoffset), ARRAY[]::bigint[])
        INTO v_child_blks
        FROM bt_page_items(v_idx_name, v_root_blk)
        WHERE itemoffset > CASE WHEN COALESCE(v_root_stats.btpo_next, 0) <> 0 THEN 1 ELSE 0 END
          AND COALESCE(dead, false) = false;

        v_cnt := COALESCE(array_length(v_child_blks, 1), 0);
        v_branch_blks := ARRAY[]::bigint[];
        v_leaf_blks := ARRAY[]::bigint[];
        IF v_cnt > 0 THEN
            v_max_picks := LEAST(3, v_cnt);
            FOR v_i IN 0..(v_max_picks - 1) LOOP
                IF v_max_picks = 1 THEN
                    v_pick_idx := 1;
                ELSE
                    v_pick_idx := 1 + ((v_i * (v_cnt - 1)) / (v_max_picks - 1));
                END IF;
                v_branch_blks := array_append(v_branch_blks, v_child_blks[v_pick_idx]);
            END LOOP;
        END IF;
    END IF;

    -- Inspect each branch (if level >= 2) to pick up to 2 real leaf blocks per branch
    IF v_level >= 2 AND COALESCE(array_length(v_branch_blks, 1), 0) > 0 THEN
        FOR v_i IN 1..array_length(v_branch_blks, 1) LOOP
            SELECT blkno, live_items, dead_items, free_size, btpo_next
            INTO v_b_stats
            FROM bt_page_stats(v_idx_name, v_branch_blks[v_i]);

            SELECT COALESCE(array_agg((regexp_match(ctid::text, '^\((\d+),'))[1]::bigint ORDER BY itemoffset), ARRAY[]::bigint[])
            INTO v_b_children
            FROM bt_page_items(v_idx_name, v_branch_blks[v_i])
            WHERE itemoffset > CASE WHEN COALESCE(v_b_stats.btpo_next, 0) <> 0 THEN 1 ELSE 0 END
              AND COALESCE(dead, false) = false;

            v_b_key := 'Blk #' || v_branch_blks[v_i]::text;
            IF COALESCE(array_length(v_b_children, 1), 0) > 0 THEN
                v_leaf_blks := array_append(v_leaf_blks, v_b_children[1]);
                IF array_length(v_b_children, 1) > 1 THEN
                    v_leaf_blks := array_append(v_leaf_blks, v_b_children[array_length(v_b_children, 1)]);
                END IF;
            END IF;

            v_branches := v_branches || jsonb_build_object(
                'blockNumber', v_b_stats.blkno,
                'level', 1,
                'liveItems', v_b_stats.live_items,
                'deadItems', v_b_stats.dead_items,
                'freeSize', v_b_stats.free_size,
                'nextBlock', v_b_stats.btpo_next,
                'sampleTid', NULL,
                'keys', jsonb_build_array(v_b_key)
            );
        END LOOP;
    END IF;

    -- Inspect sampled physical leaf pages + resolve real key values via ctid (O(1) Tid Scan)
    v_branch_first_keys := ARRAY[]::text[];
    IF COALESCE(array_length(v_leaf_blks, 1), 0) > 0 THEN
        FOR v_i IN 1..array_length(v_leaf_blks, 1) LOOP
            v_l_blk := v_leaf_blks[v_i];
            SELECT blkno, live_items, dead_items, free_size, btpo_next
            INTO v_l_stats
            FROM bt_page_stats(v_idx_name, v_l_blk);

            SELECT
                (array_agg(COALESCE(htid, tids[1], ctid)::text ORDER BY itemoffset))[1],
                (array_agg(COALESCE(htid, tids[1], ctid)::text ORDER BY itemoffset DESC))[1]
            INTO v_first_tid, v_last_tid
            FROM bt_page_items(v_idx_name, v_l_blk)
            WHERE itemoffset > CASE WHEN COALESCE(v_l_stats.btpo_next, 0) <> 0 THEN 1 ELSE 0 END
              AND COALESCE(dead, false) = false
              AND COALESCE(htid, tids[1], ctid) IS NOT NULL;

            v_first_val := NULL;
            v_last_val := NULL;
            IF v_lead_col IS NOT NULL AND v_first_tid IS NOT NULL THEN
                BEGIN
                    EXECUTE format('SELECT (%I)::text FROM %I.%I WHERE ctid = $1::tid', v_lead_col, v_tbl_schema, v_tbl_name)
                    INTO v_first_val
                    USING v_first_tid;
                EXCEPTION WHEN OTHERS THEN
                    v_first_val := NULL;
                END;
            END IF;
            IF v_lead_col IS NOT NULL AND v_last_tid IS NOT NULL THEN
                BEGIN
                    EXECUTE format('SELECT (%I)::text FROM %I.%I WHERE ctid = $1::tid', v_lead_col, v_tbl_schema, v_tbl_name)
                    INTO v_last_val
                    USING v_last_tid;
                EXCEPTION WHEN OTHERS THEN
                    v_last_val := NULL;
                END;
            END IF;

            v_l_keys := jsonb_build_array(
                COALESCE(v_first_val, COALESCE(v_first_tid, 'Blk #' || v_l_blk::text)),
                COALESCE(v_last_val, COALESCE(v_last_tid, 'Blk #' || v_l_blk::text))
            );
            v_branch_first_keys := array_append(v_branch_first_keys, COALESCE(v_first_val, 'Blk #' || v_l_blk::text));

            v_leaf_item := jsonb_build_object(
                'blockNumber', v_l_stats.blkno,
                'level', v_level,
                'liveItems', v_l_stats.live_items,
                'deadItems', v_l_stats.dead_items,
                'freeSize', v_l_stats.free_size,
                'nextBlock', v_l_stats.btpo_next,
                'sampleTid', v_first_tid,
                'keys', v_l_keys
            );
            v_leaves := v_leaves || v_leaf_item;
        END LOOP;
    END IF;

    -- Enrich root separator keys with real boundary keys observed on sampled leaves
    IF COALESCE(array_length(v_branch_first_keys, 1), 0) >= 3 THEN
        v_root_keys := jsonb_build_array(
            v_branch_first_keys[2],
            v_branch_first_keys[LEAST(array_length(v_branch_first_keys, 1), GREATEST(3, array_length(v_branch_first_keys, 1) - 1))]
        );
    ELSIF COALESCE(array_length(v_branch_first_keys, 1), 0) >= 1 THEN
        v_root_keys := jsonb_build_array(v_branch_first_keys[1]);
    ELSE
        v_root_keys := jsonb_build_array('Root #' || v_root_blk::text);
    END IF;

    RETURN jsonb_build_object(
        'source', 'PAGEINSPECT',
        'rootBlock', v_root_blk,
        'treeHeight', v_level + 1,
        'totalIndexPages', v_total_pages,
        'root', jsonb_build_object(
            'blockNumber', v_root_stats.blkno,
            'level', 0,
            'liveItems', v_root_stats.live_items,
            'deadItems', v_root_stats.dead_items,
            'freeSize', v_root_stats.free_size,
            'nextBlock', v_root_stats.btpo_next,
            'sampleTid', NULL,
            'keys', v_root_keys
        ),
        'branches', v_branches,
        'leaves', v_leaves
    );
END;
$fn$;

REVOKE ALL ON SCHEMA btree_inspect FROM PUBLIC;
GRANT USAGE ON SCHEMA btree_inspect TO querylandia_ro;
REVOKE ALL ON FUNCTION btree_inspect.read_btree_pages(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION btree_inspect.read_btree_pages(text, text) TO querylandia_ro;
