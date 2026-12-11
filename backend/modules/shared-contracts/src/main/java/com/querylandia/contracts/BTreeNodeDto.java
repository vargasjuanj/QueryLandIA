package com.querylandia.contracts;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record BTreeNodeDto(
        String id,
        int level,
        List<String> keys,
        boolean highlighted,
        @Nullable String badge) {}
