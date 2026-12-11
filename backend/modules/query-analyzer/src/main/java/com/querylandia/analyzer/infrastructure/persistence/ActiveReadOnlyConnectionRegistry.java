package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.application.port.out.ExternalConnectionPort;
import com.querylandia.analyzer.domain.exception.InvalidSqlSafetyException;
import com.querylandia.analyzer.domain.exception.SqlExecutionException;
import com.querylandia.contracts.ConnectionStatusDto;
import com.querylandia.contracts.ExternalConnectionRequest;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Holds the active read-only DataSource and target schema (defaulting to ql_sandbox, optionally swapped
 * to an external PostgreSQL database in strict BEGIN READ ONLY mode).
 */
@Component
public class ActiveReadOnlyConnectionRegistry implements ExternalConnectionPort {

    private static final Pattern HOST_PATTERN = Pattern.compile("^[a-zA-Z0-9._:-]{1,255}$");
    private static final Pattern DB_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$");
    private static final Pattern SCHEMA_PATTERN = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]{0,62}$");

    private final DataSource defaultRoDataSource;
    private final AtomicReference<ActiveTarget> activeRef;

    public ActiveReadOnlyConnectionRegistry(@Qualifier("roDataSource") DataSource defaultRoDataSource) {
        this.defaultRoDataSource = defaultRoDataSource;
        this.activeRef = new AtomicReference<>(defaultTarget(defaultRoDataSource));
    }

    public DataSource activeDataSource() {
        return activeRef.get().dataSource();
    }

    public String activeSchema() {
        return activeRef.get().schema();
    }

    public boolean isExternal() {
        return activeRef.get().external();
    }

    @Override
    public ConnectionStatusDto currentStatus() {
        ActiveTarget cur = activeRef.get();
        int count = countSchemaTables(cur.dataSource(), cur.schema());
        return new ConnectionStatusDto(
                cur.external(),
                cur.host(),
                cur.port(),
                cur.database(),
                cur.schema(),
                count,
                cur.external()
                        ? "Solo Lectura conectado a " + cur.host() + ":" + cur.port() + "/" + cur.database() + "."
                                + cur.schema()
                        : "Sandbox local (ql_sandbox)");
    }

    @Override
    public synchronized ConnectionStatusDto connectExternal(ExternalConnectionRequest request) {
        String host = cleanAndValidate(request.host(), HOST_PATTERN, "Host inválido");
        String database = cleanAndValidate(request.database(), DB_PATTERN, "Nombre de base de datos inválido");
        String schema = cleanAndValidate(request.schema(), SCHEMA_PATTERN, "Nombre de esquema inválido");
        String username = request.username() == null ? "" : request.username().trim();
        if (username.isBlank()) {
            throw new InvalidSqlSafetyException("El usuario es obligatorio.");
        }

        String jdbcUrl = "jdbc:postgresql://" + host + ":" + request.port() + "/" + database
                + (request.ssl() ? "?sslmode=require" : "");

        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName("ql-ext-ro");
        cfg.setJdbcUrl(jdbcUrl);
        cfg.setUsername(username);
        cfg.setPassword(request.password() == null ? "" : request.password());
        cfg.setMaximumPoolSize(2);
        cfg.setMinimumIdle(0);
        cfg.setConnectionTimeout(4500);
        cfg.setReadOnly(true);
        cfg.setAutoCommit(false);

        HikariDataSource extPool;
        try {
            extPool = new HikariDataSource(cfg);
        } catch (Exception ex) {
            throw new SqlExecutionException(
                    "No se pudo conectar a PostgreSQL (" + host + ":" + request.port() + "/" + database + "): "
                            + ex.getMessage(),
                    ex);
        }

        int tableCount;
        try (Connection conn = extPool.getConnection()) {
            conn.setAutoCommit(false);
            conn.setReadOnly(true);
            try (Statement st = conn.createStatement()) {
                st.execute("SET TRANSACTION READ ONLY");
                st.execute("SET LOCAL statement_timeout = '4000ms'");
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT count(*) FROM pg_tables WHERE schemaname = ?")) {
                ps.setString(1, schema);
                try (ResultSet rs = ps.executeQuery()) {
                    tableCount = rs.next() ? rs.getInt(1) : 0;
                }
            } finally {
                conn.rollback();
            }
        } catch (Exception ex) {
            extPool.close();
            throw new SqlExecutionException(
                    "Conexión rechazada o fallida en " + host + ":" + request.port() + "/" + database + ": "
                            + ex.getMessage(),
                    ex);
        }

        if (tableCount <= 0) {
            extPool.close();
            throw new SqlExecutionException("Conectado a '" + database + "', pero el esquema '" + schema
                    + "' no tiene tablas visibles para este usuario.");
        }

        ActiveTarget next = new ActiveTarget(true, extPool, extPool, host, request.port(), database, schema);
        ActiveTarget prev = activeRef.getAndSet(next);
        if (prev != null && prev.ownedExternalPool() != null) {
            prev.ownedExternalPool().close();
        }
        return new ConnectionStatusDto(
                true,
                host,
                request.port(),
                database,
                schema,
                tableCount,
                "Solo Lectura conectado a " + host + ":" + request.port() + "/" + database + "." + schema + " ("
                        + tableCount + " tablas)");
    }

    @Override
    public synchronized ConnectionStatusDto disconnectToSandbox() {
        ActiveTarget prev = activeRef.getAndSet(defaultTarget(defaultRoDataSource));
        if (prev != null && prev.ownedExternalPool() != null) {
            prev.ownedExternalPool().close();
        }
        return currentStatus();
    }

    @PreDestroy
    public void shutdown() {
        ActiveTarget cur = activeRef.get();
        if (cur != null && cur.ownedExternalPool() != null) {
            cur.ownedExternalPool().close();
        }
    }

    private static ActiveTarget defaultTarget(DataSource roDs) {
        return new ActiveTarget(false, roDs, null, "localhost", 5432, "querylandia", "ql_sandbox");
    }

    private static String cleanAndValidate(String raw, Pattern pattern, String msg) {
        String trimmed = raw == null ? "" : raw.trim();
        if (!pattern.matcher(trimmed).matches()) {
            throw new InvalidSqlSafetyException(msg + ".");
        }
        return trimmed;
    }

    private static int countSchemaTables(DataSource ds, String schema) {
        try (Connection conn = ds.getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT count(*) FROM pg_tables WHERE schemaname = ?")) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (Exception ex) {
            return 0;
        }
    }

    private record ActiveTarget(
            boolean external,
            DataSource dataSource,
            HikariDataSource ownedExternalPool,
            String host,
            int port,
            String database,
            String schema) {}
}
