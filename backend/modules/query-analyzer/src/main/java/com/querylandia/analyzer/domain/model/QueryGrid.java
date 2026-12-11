package com.querylandia.analyzer.domain.model;

import java.util.List;
import java.util.Map;

public record QueryGrid(List<String> columns, List<Map<String, Object>> rows, int returnedRows, boolean truncated) {}
