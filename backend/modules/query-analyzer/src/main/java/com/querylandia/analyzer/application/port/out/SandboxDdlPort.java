package com.querylandia.analyzer.application.port.out;

import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.CreateIndexResponseDto;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.MaintainTableRequest;
import com.querylandia.contracts.MaintainTableResponseDto;
import java.util.List;

public interface SandboxDdlPort {

    List<IndexInfoDto> listIndexes();

    CreateIndexResponseDto createIndex(CreateIndexRequest request);

    void dropIndex(String indexName);

    int resetExperimentIndexes();

    MaintainTableResponseDto maintainTable(MaintainTableRequest request);
}
