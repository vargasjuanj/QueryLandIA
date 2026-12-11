package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.application.port.out.SandboxDdlPort;
import com.querylandia.analyzer.domain.exception.SandboxDdlException;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.CreateIndexResponseDto;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.IndexMethod;
import com.querylandia.contracts.MaintainTableRequest;
import com.querylandia.contracts.MaintainTableResponseDto;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Invokes SECURITY DEFINER functions in schema sandbox_admin using the non-owner querylandia_sandbox role.
 */
@Component
public class PostgresSandboxIndexAdapter implements SandboxDdlPort {

    private static final String EXTERNAL_RO_MESSAGE =
            "Modo Solo Lectura (BD externa): por seguridad no se crean ni modifican índices en bases externas. Copiá el DDL sugerido para aplicarlo en tu entorno.";

    private final DataSource sandboxDataSource;
    private final ActiveReadOnlyConnectionRegistry connectionRegistry;

    public PostgresSandboxIndexAdapter(@Qualifier("sandboxDataSource") DataSource sandboxDataSource) {
        this.sandboxDataSource = sandboxDataSource;
        this.connectionRegistry = null;
    }

    @Autowired
    public PostgresSandboxIndexAdapter(
            @Qualifier("sandboxDataSource") DataSource sandboxDataSource,
            ActiveReadOnlyConnectionRegistry connectionRegistry) {
        this.sandboxDataSource = sandboxDataSource;
        this.connectionRegistry = connectionRegistry;
    }

    @Override
    public List<IndexInfoDto> listIndexes() {
        if (connectionRegistry != null && connectionRegistry.isExternal()) {
            return listExternalIndexes(connectionRegistry.activeDataSource(), connectionRegistry.activeSchema());
        }
        String sql = """
                SELECT index_name,
                       table_name,
                       index_def,
                       COALESCE(pg_relation_size((quote_ident('ql_sandbox') || '.' || quote_ident(index_name))::regclass), 0) AS size_bytes
                FROM sandbox_admin.list_experiment_indexes()""";
        try (Connection conn = sandboxDataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            List<IndexInfoDto> result = new ArrayList<>();
            while (rs.next()) {
                String name = rs.getString("index_name");
                result.add(new IndexInfoDto(
                        name,
                        rs.getString("table_name"),
                        rs.getString("index_def"),
                        name != null && name.startsWith("idx_ql_exp_"),
                        rs.getLong("size_bytes")));
            }
            return List.copyOf(result);
        } catch (Exception ex) {
            throw new SandboxDdlException("Error listando índices del sandbox: " + ex.getMessage(), ex);
        }
    }

    private List<IndexInfoDto> listExternalIndexes(DataSource extDs, String schema) {
        String sql = """
                SELECT schemaname,
                       tablename,
                       indexname,
                       indexdef,
                       COALESCE(pg_relation_size((quote_ident(schemaname) || '.' || quote_ident(indexname))::regclass), 0) AS size_bytes
                FROM pg_indexes
                WHERE schemaname = ?
                ORDER BY tablename, indexname""";
        try (Connection conn = extDs.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                List<IndexInfoDto> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new IndexInfoDto(
                            rs.getString("indexname"),
                            rs.getString("tablename"),
                            rs.getString("indexdef"),
                            false,
                            rs.getLong("size_bytes")));
                }
                return List.copyOf(result);
            }
        } catch (Exception ex) {
            throw new SandboxDdlException("Error listando índices externos: " + ex.getMessage(), ex);
        }
    }

    @Override
    public CreateIndexResponseDto createIndex(CreateIndexRequest request) {
        ensureSandboxWritable();
        String sql = "SELECT sandbox_admin.create_experiment_index(?, ?, ?, ?, ?, ?)";
        try (Connection conn = sandboxDataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, request.table());
            Array keyArr = conn.createArrayOf("text", request.keyColumns().toArray());
            ps.setArray(2, keyArr);

            List<String> includes = request.includeColumns() == null ? List.of() : request.includeColumns();
            Array incArr = conn.createArrayOf("text", includes.toArray());
            ps.setArray(3, incArr);

            ps.setString(4, request.partialColumn());
            ps.setString(5, request.partialValue());
            IndexMethod method = request.method() == null ? IndexMethod.BTREE : request.method();
            ps.setString(6, method.pgMethod());

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SandboxDdlException("No se recibió nombre de índice al crear en sandbox.");
                }
                String idxName = rs.getString(1);
                return new CreateIndexResponseDto(
                        idxName, request.table(), "Índice " + idxName + " creado y ANALYZE ejecutado.");
            }
        } catch (SandboxDdlException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SandboxDdlException("No se pudo crear el índice en sandbox: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void dropIndex(String indexName) {
        ensureSandboxWritable();
        String sql = "SELECT sandbox_admin.drop_experiment_index(?)";
        try (Connection conn = sandboxDataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, indexName);
            ps.execute();
        } catch (Exception ex) {
            throw new SandboxDdlException("No se pudo eliminar el índice '" + indexName + "': " + ex.getMessage(), ex);
        }
    }

    @Override
    public int resetExperimentIndexes() {
        ensureSandboxWritable();
        String sql = "SELECT sandbox_admin.reset_experiment_indexes()";
        try (Connection conn = sandboxDataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (Exception ex) {
            throw new SandboxDdlException(
                    "No se pudieron reiniciar los índices experimentales: " + ex.getMessage(), ex);
        }
    }

    @Override
    public MaintainTableResponseDto maintainTable(MaintainTableRequest request) {
        ensureSandboxWritable();
        boolean isCluster = "CLUSTER".equalsIgnoreCase(request.action());
        String sql = isCluster
                ? "SELECT sandbox_admin.cluster_sandbox_table(?, ?)"
                : "SELECT sandbox_admin.analyze_sandbox_table(?)";
        try (Connection conn = sandboxDataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, request.table());
            if (isCluster) {
                ps.setString(2, request.indexName());
            }
            try (ResultSet rs = ps.executeQuery()) {
                String message = rs.next() ? rs.getString(1) : "Operación CBO completada.";
                return new MaintainTableResponseDto(request.table(), request.action(), message);
            }
        } catch (Exception ex) {
            throw new SandboxDdlException(
                    "Error ejecutando " + request.action() + " en sandbox: " + ex.getMessage(), ex);
        }
    }

    private void ensureSandboxWritable() {
        if (connectionRegistry != null && connectionRegistry.isExternal()) {
            throw new SandboxDdlException(EXTERNAL_RO_MESSAGE);
        }
    }
}
