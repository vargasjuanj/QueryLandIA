import { ExplainPlanNodeDto } from '../../core/models/querylandia.models';

export interface PositionedPlanNode {
  node: ExplainPlanNodeDto;
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface PlanEdgeGeometry {
  fromId: string;
  toId: string;
  path: string;
  strokeWidth: number;
  rows: number;
}

export interface PlanTreeLayout {
  nodes: PositionedPlanNode[];
  edges: PlanEdgeGeometry[];
  width: number;
  height: number;
}

const CARD_WIDTH = 276;
const CARD_HEIGHT = 128;
const H_GAP = 40;
const V_GAP = 64;
const PADDING = 24;

/**
 * Computes tidy non-overlapping bottom-up subtree coordinates for PEV2-style EXPLAIN cards & SVG Bézier edges.
 */
export function layoutExplainTree(root: ExplainPlanNodeDto | null | undefined): PlanTreeLayout {
  if (!root) {
    return { nodes: [], edges: [], width: 400, height: 220 };
  }

  interface SubtreeMeta {
    node: ExplainPlanNodeDto;
    depth: number;
    widthSlots: number;
    x: number;
    y: number;
    children: SubtreeMeta[];
  }

  const measure = (node: ExplainPlanNodeDto, depth: number): SubtreeMeta => {
    const children = (node.children ?? []).map((c) => measure(c, depth + 1));
    const widthSlots =
      children.length === 0 ? 1 : children.reduce((sum, ch) => sum + ch.widthSlots, 0);
    return { node, depth, widthSlots, x: 0, y: 0, children };
  };

  const assignPositions = (meta: SubtreeMeta, leftSlot: number): void => {
    meta.y = PADDING + meta.depth * (CARD_HEIGHT + V_GAP);
    if (meta.children.length === 0) {
      meta.x = PADDING + leftSlot * (CARD_WIDTH + H_GAP);
      return;
    }
    let cursor = leftSlot;
    for (const child of meta.children) {
      assignPositions(child, cursor);
      cursor += child.widthSlots;
    }
    const firstChild = meta.children[0];
    const lastChild = meta.children[meta.children.length - 1];
    meta.x = (firstChild.x + lastChild.x) / 2;
  };

  const rootMeta = measure(root, 0);
  assignPositions(rootMeta, 0);

  const positioned: PositionedPlanNode[] = [];
  const edges: PlanEdgeGeometry[] = [];
  let maxX = 0;
  let maxY = 0;

  const collect = (meta: SubtreeMeta) => {
    positioned.push({
      node: meta.node,
      x: meta.x,
      y: meta.y,
      width: CARD_WIDTH,
      height: CARD_HEIGHT,
    });
    maxX = Math.max(maxX, meta.x + CARD_WIDTH);
    maxY = Math.max(maxY, meta.y + CARD_HEIGHT);

    for (const child of meta.children) {
      const startX = meta.x + CARD_WIDTH / 2;
      const startY = meta.y + CARD_HEIGHT;
      const endX = child.x + CARD_WIDTH / 2;
      const endY = child.y;
      const midY = (startY + endY) / 2;
      const path = `M ${startX} ${startY} C ${startX} ${midY}, ${endX} ${midY}, ${endX} ${endY}`;
      const rows = Math.max(0, child.node.actualRows);
      const strokeWidth = Number((1.6 + Math.min(6.4, Math.log10(rows + 1) * 1.45)).toFixed(2));
      edges.push({
        fromId: meta.node.id,
        toId: child.node.id,
        path,
        strokeWidth,
        rows,
      });
      collect(child);
    }
  };

  collect(rootMeta);

  return {
    nodes: positioned,
    edges,
    width: Math.max(360, maxX + PADDING),
    height: Math.max(220, maxY + PADDING),
  };
}
