package com.querylandia.analyzer.application.port.out;

import com.querylandia.contracts.TableSchemaDto;
import java.util.List;

public interface SchemaMetadataPort {

    List<TableSchemaDto> loadSandboxSchema();

    boolean isPostgresReachable();
}
