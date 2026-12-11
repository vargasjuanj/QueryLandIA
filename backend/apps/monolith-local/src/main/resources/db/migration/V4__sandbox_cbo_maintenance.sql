-- Safe CBO maintenance operations (ANALYZE = RUNSTATS, CLUSTER = REORG) via SECURITY DEFINER
CREATE OR REPLACE FUNCTION sandbox_admin.analyze_sandbox_table(p_table TEXT)
RETURNS TEXT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, ql_sandbox
AS $$
BEGIN
    IF NOT pg_try_advisory_xact_lock(77421001) THEN
        RAISE EXCEPTION 'Another sandbox operation is in progress';
    END IF;

    IF p_table IS NULL OR NOT EXISTS (
        SELECT 1
        FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'ql_sandbox'
          AND c.relname = p_table
          AND c.relkind = 'r'
    ) THEN
        RAISE EXCEPTION 'Invalid sandbox table: %', p_table;
    END IF;

    EXECUTE format('ANALYZE ql_sandbox.%I', p_table);
    RETURN format('ANALYZE completado en ql_sandbox.%I (estadísticas CBO actualizadas).', p_table);
END;
$$;

CREATE OR REPLACE FUNCTION sandbox_admin.cluster_sandbox_table(p_table TEXT, p_index_name TEXT)
RETURNS TEXT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, ql_sandbox
AS $$
BEGIN
    IF NOT pg_try_advisory_xact_lock(77421001) THEN
        RAISE EXCEPTION 'Another sandbox operation is in progress';
    END IF;

    IF p_table IS NULL OR p_index_name IS NULL OR NOT EXISTS (
        SELECT 1
        FROM pg_indexes
        WHERE schemaname = 'ql_sandbox'
          AND tablename = p_table
          AND indexname = p_index_name
    ) THEN
        RAISE EXCEPTION 'Index %.% not found in ql_sandbox', p_table, p_index_name;
    END IF;

    EXECUTE format('CLUSTER ql_sandbox.%I USING %I', p_table, p_index_name);
    EXECUTE format('ANALYZE ql_sandbox.%I', p_table);
    RETURN format('CLUSTER físico (REORG) + ANALYZE ejecutado en ql_sandbox.%I usando %I.', p_table, p_index_name);
END;
$$;

CREATE OR REPLACE FUNCTION sandbox_admin.reset_experiment_indexes()
RETURNS INT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, ql_sandbox
AS $$
DECLARE
    v_rec   RECORD;
    v_tbl   RECORD;
    v_count INT := 0;
BEGIN
    IF NOT pg_try_advisory_xact_lock(77421001) THEN
        RAISE EXCEPTION 'Another sandbox index operation is in progress';
    END IF;

    FOR v_rec IN
        SELECT indexname
        FROM pg_indexes
        WHERE schemaname = 'ql_sandbox'
          AND indexname LIKE 'idx_ql_exp_%'
    LOOP
        EXECUTE format('DROP INDEX IF EXISTS ql_sandbox.%I', v_rec.indexname);
        v_count := v_count + 1;
    END LOOP;

    FOR v_tbl IN
        SELECT c.relname
        FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'ql_sandbox'
          AND c.relkind = 'r'
    LOOP
        EXECUTE format('ANALYZE ql_sandbox.%I', v_tbl.relname);
    END LOOP;

    RETURN v_count;
END;
$$;

REVOKE ALL ON FUNCTION sandbox_admin.analyze_sandbox_table(TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION sandbox_admin.cluster_sandbox_table(TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION sandbox_admin.analyze_sandbox_table(TEXT) TO querylandia_sandbox;
GRANT EXECUTE ON FUNCTION sandbox_admin.cluster_sandbox_table(TEXT, TEXT) TO querylandia_sandbox;
