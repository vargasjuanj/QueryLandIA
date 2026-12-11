package com.querylandia.analyzer.application.usecase;

import com.querylandia.analyzer.application.port.out.SchemaMetadataPort;
import com.querylandia.analyzer.domain.service.ChallengeCatalog;
import com.querylandia.contracts.ChallengeDto;
import com.querylandia.contracts.TableSchemaDto;
import java.util.List;

public class GetSchemaAndChallengesUseCase {

    private final SchemaMetadataPort schemaMetadataPort;

    public GetSchemaAndChallengesUseCase(SchemaMetadataPort schemaMetadataPort) {
        this.schemaMetadataPort = schemaMetadataPort;
    }

    public List<TableSchemaDto> getSchema() {
        return schemaMetadataPort.loadSandboxSchema();
    }

    public List<ChallengeDto> getChallenges() {
        return ChallengeCatalog.all();
    }

    public boolean isPostgresReachable() {
        return schemaMetadataPort.isPostgresReachable();
    }
}
