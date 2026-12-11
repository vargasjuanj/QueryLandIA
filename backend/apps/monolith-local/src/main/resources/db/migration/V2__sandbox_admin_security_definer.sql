CREATE SCHEMA IF NOT EXISTS sandbox_admin AUTHORIZATION querylandia_owner;

REVOKE ALL ON SCHEMA sandbox_admin FROM PUBLIC;
GRANT USAGE ON SCHEMA sandbox_admin TO querylandia_sandbox;
GRANT USAGE ON SCHEMA ql_sandbox TO querylandia_sandbox;
REVOKE CREATE ON SCHEMA ql_sandbox FROM querylandia_sandbox;

-- Safe structured index creation owned by querylandia_owner
CREATE OR REPLACE FUNCTION sandbox_admin.create_experiment_index(
    p_table           TEXT,
    p_key_columns     TEXT[],
    p_include_columns TEXT[] DEFAULT ARRAY[]::TEXT[],
    p_partial_column  TEXT   DEFAULT NULL,
    p_partial_value   TEXT   DEFAULT NULL,
    p_method          TEXT   DEFAULT 'btree'
)
RETURNS TEXT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, ql_sandbox
AS $$
DECLARE
    v_method      TEXT := lower(coalesce(p_method, 'btree'));
    v_idx_name    TEXT;
    v_key_item    TEXT;
    v_col_name    TEXT;
    v_dir         TEXT;
    v_col_type    TEXT;
    v_key_sql     TEXT := '';
    v_inc_sql     TEXT := '';
    v_where_sql   TEXT := '';
    v_existing    INT;
    v_ddl         TEXT;
BEGIN
    IF NOT pg_try_advisory_xact_lock(77421001) THEN
        RAISE EXCEPTION 'Another sandbox index operation is in progress';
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

    IF v_method NOT IN ('btree', 'hash') THEN
        RAISE EXCEPTION 'Unsupported index method: %. Allowed: btree, hash', v_method;
    END IF;

    IF p_key_columns IS NULL OR array_length(p_key_columns, 1) IS NULL OR array_length(p_key_columns, 1) > 4 THEN
        RAISE EXCEPTION 'Key columns must contain between 1 and 4 entries';
    END IF;

    SELECT count(*) INTO v_existing
    FROM pg_indexes
    WHERE schemaname = 'ql_sandbox'
      AND indexname LIKE 'idx_ql_exp_%';

    IF v_existing >= 10 THEN
        RAISE EXCEPTION 'Sandbox limit reached (max 10 experiment indexes). Drop an index first.';
    END IF;

    FOREACH v_key_item IN ARRAY p_key_columns LOOP
        v_col_name := split_part(trim(v_key_item), ':', 1);
        v_dir      := upper(nullif(split_part(trim(v_key_item), ':', 2), ''));

        IF v_dir IS NOT NULL AND v_dir NOT IN ('ASC', 'DESC') THEN
            RAISE EXCEPTION 'Invalid sort direction for column %', v_col_name;
        END IF;

        IF NOT EXISTS (
            SELECT 1
            FROM pg_attribute a
            JOIN pg_class c ON c.oid = a.attrelid
            JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'ql_sandbox'
              AND c.relname = p_table
              AND a.attname = v_col_name
              AND a.attnum > 0
              AND NOT a.attisdropped
        ) THEN
            RAISE EXCEPTION 'Unknown column %.%', p_table, v_col_name;
        END IF;

        IF v_key_sql <> '' THEN
            v_key_sql := v_key_sql || ', ';
        END IF;
        v_key_sql := v_key_sql || format('%I%s', v_col_name, COALESCE(' ' || v_dir, ''));
    END LOOP;

    IF p_include_columns IS NOT NULL AND array_length(p_include_columns, 1) > 0 THEN
        IF v_method <> 'btree' THEN
            RAISE EXCEPTION 'INCLUDE columns are only supported for btree indexes';
        END IF;
        FOREACH v_col_name IN ARRAY p_include_columns LOOP
            IF NOT EXISTS (
                SELECT 1
                FROM pg_attribute a
                JOIN pg_class c ON c.oid = a.attrelid
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'ql_sandbox'
                  AND c.relname = p_table
                  AND a.attname = v_col_name
                  AND a.attnum > 0
                  AND NOT a.attisdropped
            ) THEN
                RAISE EXCEPTION 'Unknown INCLUDE column %.%', p_table, v_col_name;
            END IF;
            IF v_inc_sql <> '' THEN
                v_inc_sql := v_inc_sql || ', ';
            END IF;
            v_inc_sql := v_inc_sql || format('%I', v_col_name);
        END LOOP;
        v_inc_sql := ' INCLUDE (' || v_inc_sql || ')';
    END IF;

    IF p_partial_column IS NOT NULL AND trim(p_partial_column) <> '' THEN
        SELECT format_type(a.atttypid, a.atttypmod) INTO v_col_type
        FROM pg_attribute a
        JOIN pg_class c ON c.oid = a.attrelid
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'ql_sandbox'
          AND c.relname = p_table
          AND a.attname = p_partial_column
          AND a.attnum > 0
          AND NOT a.attisdropped;

        IF v_col_type IS NULL THEN
            RAISE EXCEPTION 'Unknown partial predicate column %.%', p_table, p_partial_column;
        END IF;
        IF p_partial_value IS NULL THEN
            RAISE EXCEPTION 'Partial predicate value cannot be null';
        END IF;

        IF v_col_type ~ '^(integer|bigint|smallint|numeric)' THEN
            IF p_partial_value !~ '^-?[0-9]+(\.[0-9]+)?$' THEN
                RAISE EXCEPTION 'Numeric literal expected for partial column %', p_partial_column;
            END IF;
            v_where_sql := format(' WHERE %I = %s', p_partial_column, p_partial_value);
        ELSE
            v_where_sql := format(' WHERE %I = %L', p_partial_column, p_partial_value);
        END IF;
    END IF;

    v_idx_name := 'idx_ql_exp_' || substr(md5(
        p_table || '|' || v_method || '|' || v_key_sql || '|' || v_inc_sql || '|' || v_where_sql
    ), 1, 10);

    v_ddl := format(
        'CREATE INDEX IF NOT EXISTS %I ON ql_sandbox.%I USING %s (%s)%s%s',
        v_idx_name, p_table, v_method, v_key_sql, v_inc_sql, v_where_sql
    );

    EXECUTE v_ddl;
    EXECUTE format('ANALYZE ql_sandbox.%I', p_table);

    RETURN v_idx_name;
END;
$$;

CREATE OR REPLACE FUNCTION sandbox_admin.drop_experiment_index(p_index_name TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, ql_sandbox
AS $$
DECLARE
    v_table TEXT;
BEGIN
    IF NOT pg_try_advisory_xact_lock(77421001) THEN
        RAISE EXCEPTION 'Another sandbox index operation is in progress';
    END IF;

    IF p_index_name IS NULL OR p_index_name !~ '^idx_ql_exp_[a-f0-9]+$' THEN
        RAISE EXCEPTION 'Only experiment indexes (idx_ql_exp_*) can be dropped';
    END IF;

    SELECT tablename INTO v_table
    FROM pg_indexes
    WHERE schemaname = 'ql_sandbox'
      AND indexname = p_index_name;

    IF v_table IS NULL THEN
        RAISE EXCEPTION 'Experiment index not found: %', p_index_name;
    END IF;

    EXECUTE format('DROP INDEX IF EXISTS ql_sandbox.%I', p_index_name);
    EXECUTE format('ANALYZE ql_sandbox.%I', v_table);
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

    EXECUTE 'ANALYZE ql_sandbox.orders';
    EXECUTE 'ANALYZE ql_sandbox.customers';
    RETURN v_count;
END;
$$;

CREATE OR REPLACE FUNCTION sandbox_admin.list_experiment_indexes()
RETURNS TABLE (index_name TEXT, table_name TEXT, index_def TEXT)
LANGUAGE sql
SECURITY DEFINER
SET search_path = pg_catalog, ql_sandbox
AS $$
    SELECT indexname::text, tablename::text, indexdef::text
    FROM pg_indexes
    WHERE schemaname = 'ql_sandbox'
    ORDER BY tablename, indexname;
$$;

REVOKE ALL ON FUNCTION sandbox_admin.create_experiment_index(TEXT, TEXT[], TEXT[], TEXT, TEXT, TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION sandbox_admin.drop_experiment_index(TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION sandbox_admin.reset_experiment_indexes() FROM PUBLIC;
REVOKE ALL ON FUNCTION sandbox_admin.list_experiment_indexes() FROM PUBLIC;

GRANT EXECUTE ON FUNCTION sandbox_admin.create_experiment_index(TEXT, TEXT[], TEXT[], TEXT, TEXT, TEXT) TO querylandia_sandbox;
GRANT EXECUTE ON FUNCTION sandbox_admin.drop_experiment_index(TEXT) TO querylandia_sandbox;
GRANT EXECUTE ON FUNCTION sandbox_admin.reset_experiment_indexes() TO querylandia_sandbox;
GRANT EXECUTE ON FUNCTION sandbox_admin.list_experiment_indexes() TO querylandia_sandbox;
