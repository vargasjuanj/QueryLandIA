package com.querylandia.analyzer.domain.model;

import java.util.List;

/**
 * Pure domain representation of physical B-Tree pages read via PostgreSQL pageinspect.
 */
public record PhysicalBTreeSnapshot(
        String source,
        int rootBlock,
        int treeHeight,
        int totalIndexPages,
        PhysicalPage root,
        List<PhysicalPage> branches,
        List<PhysicalPage> leaves) {

    public PhysicalBTreeSnapshot {
        branches = branches == null ? List.of() : List.copyOf(branches);
        leaves = leaves == null ? List.of() : List.copyOf(leaves);
    }

    public record PhysicalPage(
            int blockNumber,
            int level,
            int liveItems,
            int deadItems,
            int freeSize,
            int nextBlock,
            String sampleTid,
            List<String> keys) {

        public PhysicalPage {
            keys = keys == null ? List.of() : List.copyOf(keys);
        }
    }
}
