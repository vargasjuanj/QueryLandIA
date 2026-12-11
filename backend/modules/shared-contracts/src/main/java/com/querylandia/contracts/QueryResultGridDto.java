package com.querylandia.contracts;

import java.util.List;
import java.util.Map;

public record QueryResultGridDto(
        List<String> columns, List<Map<String, Object>> rows, int returnedRows, boolean truncated) {}
