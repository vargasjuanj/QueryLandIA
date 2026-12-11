package com.querylandia.contracts;

public record ChallengeDto(
        String id,
        String title,
        String conceptTag,
        String description,
        String goal,
        String hint,
        int targetMaxBlocks,
        String initialSql,
        String expectedOutcome) {}
