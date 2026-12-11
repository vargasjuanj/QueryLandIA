package com.querylandia.analyzer.application.port.out;

import com.querylandia.analyzer.domain.model.IndexStatsSnapshot;

public interface IndexMetadataPort {

    IndexStatsSnapshot loadIndexStats(String tableName, String preferredIndexName);
}
