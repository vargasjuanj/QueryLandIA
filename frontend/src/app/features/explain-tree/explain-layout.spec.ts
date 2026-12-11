import { describe, expect, it } from 'vitest';
import { ExplainPlanNodeDto } from '../../core/models/querylandia.models';
import { layoutExplainTree } from './explain-layout.util';

describe('layoutExplainTree', () => {
  it('computes non-overlapping positions and logarithmic edge widths', () => {
    const root: ExplainPlanNodeDto = {
      id: 'node-1',
      nodeType: 'Sort',
      startupCost: 120,
      totalCost: 240,
      planRows: 50,
      actualRows: 45,
      actualLoops: 1,
      actualTotalTimeMs: 4.5,
      exclusiveTimeMs: 1.2,
      sharedHitBlocks: 320,
      sharedReadBlocks: 0,
      exclusiveSharedBlocks: 0,
      heapFetches: 0,
      rowsRemovedByFilter: 0,
      sortKey: ['created_at DESC'],
      sortSpaceType: 'quicksort',
      badges: [],
      children: [
        {
          id: 'node-2',
          nodeType: 'Seq Scan',
          relationName: 'orders',
          startupCost: 0,
          totalCost: 200,
          planRows: 500,
          actualRows: 1000,
          actualLoops: 1,
          actualTotalTimeMs: 3.3,
          exclusiveTimeMs: 3.3,
          sharedHitBlocks: 320,
          sharedReadBlocks: 0,
          exclusiveSharedBlocks: 320,
          heapFetches: 0,
          rowsRemovedByFilter: 19000,
          filter: '(customer_id = 421)',
          sortKey: [],
          badges: ['Seq Scan', 'Rows Removed'],
          children: [],
        },
      ],
    };

    const result = layoutExplainTree(root);
    expect(result.nodes).toHaveLength(2);
    expect(result.edges).toHaveLength(1);
    expect(result.edges[0].path).toContain('M ');
    expect(result.edges[0].strokeWidth).toBeGreaterThan(4);
    expect(result.nodes[1].y).toBeGreaterThan(result.nodes[0].y);
  });
});
