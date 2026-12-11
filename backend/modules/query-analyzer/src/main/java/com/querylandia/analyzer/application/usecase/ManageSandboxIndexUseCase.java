package com.querylandia.analyzer.application.usecase;

import com.querylandia.analyzer.application.port.out.SandboxDdlPort;
import com.querylandia.analyzer.domain.exception.SandboxDdlException;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.CreateIndexResponseDto;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.MaintainTableRequest;
import com.querylandia.contracts.MaintainTableResponseDto;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public class ManageSandboxIndexUseCase {

    private static final Pattern SAFE_EXP_INDEX = Pattern.compile("^idx_ql_exp_[a-f0-9]+$");
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-z_][a-z0-9_]*$");

    private final SandboxDdlPort sandboxDdlPort;

    public ManageSandboxIndexUseCase(SandboxDdlPort sandboxDdlPort) {
        this.sandboxDdlPort = sandboxDdlPort;
    }

    public List<IndexInfoDto> listIndexes() {
        return sandboxDdlPort.listIndexes();
    }

    public CreateIndexResponseDto createIndex(CreateIndexRequest request) {
        return sandboxDdlPort.createIndex(request);
    }

    public void dropIndex(String indexName) {
        if (indexName == null || !SAFE_EXP_INDEX.matcher(indexName).matches()) {
            throw new SandboxDdlException("Solo se pueden eliminar índices experimentales (idx_ql_exp_*).");
        }
        sandboxDdlPort.dropIndex(indexName);
    }

    public int resetExperimentIndexes() {
        return sandboxDdlPort.resetExperimentIndexes();
    }

    public MaintainTableResponseDto maintainTable(MaintainTableRequest request) {
        if (request == null
                || request.table() == null
                || !SAFE_IDENTIFIER.matcher(request.table().trim()).matches()) {
            throw new SandboxDdlException("Nombre de tabla inválido para mantenimiento CBO.");
        }
        String action = request.action() == null ? "" : request.action().trim().toUpperCase(Locale.ROOT);
        if (!"ANALYZE".equals(action) && !"CLUSTER".equals(action)) {
            throw new SandboxDdlException("Acción CBO no soportada: " + action + ". Permitidas: ANALYZE, CLUSTER.");
        }
        String indexName =
                request.indexName() == null ? null : request.indexName().trim();
        if ("CLUSTER".equals(action)
                && (indexName == null || !SAFE_IDENTIFIER.matcher(indexName).matches())) {
            throw new SandboxDdlException("CLUSTER (REORG) requiere un índice B-Tree válido.");
        }
        return sandboxDdlPort.maintainTable(
                new MaintainTableRequest(request.table().trim(), action, indexName));
    }
}
