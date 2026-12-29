import { useEffect, useMemo, useRef } from 'react';
import { Link } from 'react-router-dom';
import {
  ReactFlow,
  Background,
  Controls,
  MiniMap,
  Handle,
  Position,
  useReactFlow,
  type Node,
  type Edge,
  MarkerType,
} from '@xyflow/react';
import { shortUrn } from '../lib/api';

function FitViewHelper({ graphKey, containerRef }: { graphKey: string; containerRef: React.RefObject<HTMLDivElement | null> }) {
  const { fitView } = useReactFlow();
  useEffect(() => {
    const run = () => fitView({ padding: 0.14, duration: 150 });
    const t1 = window.setTimeout(run, 50);
    const t2 = window.setTimeout(run, 220);
    let ro: ResizeObserver | null = null;
    if (typeof ResizeObserver !== 'undefined' && containerRef.current) {
      ro = new ResizeObserver(run);
      ro.observe(containerRef.current);
    }
    return () => {
      window.clearTimeout(t1);
      window.clearTimeout(t2);
      ro?.disconnect();
    };
  }, [fitView, graphKey, containerRef]);
  return null;
}

function ServiceNode({
  data,
}: {
  data: { label: string; badge: string; sub?: string; tone?: string; selected?: boolean };
}) {
  const toneBorder =
    data.tone === 'amber'
      ? 'border-amber-400 bg-amber-50/80'
      : data.tone === 'rose'
        ? 'border-rose-400 bg-rose-50/80'
        : data.tone === 'cobalt'
          ? 'border-blue-400 bg-blue-50/70'
          : data.tone === 'emerald'
            ? 'border-emerald-400 bg-emerald-50/70'
            : 'border-slate-300 bg-white';
  return (
    <div
      className={`min-w-[195px] rounded-xl border-2 px-3.5 py-2.5 shadow-xs transition ${toneBorder} ${
        data.selected ? 'ring-2 ring-slate-950 ring-offset-1' : ''
      }`}
    >
      <Handle type="target" position={Position.Left} className="!h-2.5 !w-2.5 !bg-slate-600" />
      <div className="flex items-center justify-between gap-2">
        <span className="truncate text-xs font-bold text-slate-950">{data.label}</span>
        <span className="shrink-0 rounded bg-slate-900 px-1.5 py-0.5 text-[10px] font-semibold text-white">
          {data.badge}
        </span>
      </div>
      {data.sub && (
        <div className="font-mono-code mt-1 truncate text-[10px] text-slate-600">{data.sub}</div>
      )}
      <Handle type="source" position={Position.Right} className="!h-2.5 !w-2.5 !bg-emerald-600" />
    </div>
  );
}

const nodeTypes = { serviceNode: ServiceNode };

const DATA_LABELS = new Set(['Database', 'DataStore', 'Queue', 'FeatureStore', 'Dataset']);
const SHARED_LABELS = new Set(['EncryptionKey', 'IdentityProvider', 'DNSService', 'SharedResource', 'FailureDomain', 'ExternalProvider']);

export function TopologyFlow({
  nodes: rawNodes = [],
  edges,
  discoveredEdges,
  sharedResources,
  selectedId,
  onSelectEdge,
  onSelectNode,
}: {
  nodes?: Array<Record<string, any>>;
  edges: Array<Record<string, any>>;
  discoveredEdges: Array<Record<string, any>>;
  sharedResources: Array<Record<string, any>>;
  selectedId?: string | null;
  onSelectEdge?: (edge: Record<string, any>) => void;
  onSelectNode?: (node: Record<string, any>) => void;
}) {
  const { flowNodes, flowEdges, maxRows } = useMemo(() => {
    const nodeMeta = new Map<string, { display: string; label: string; healthState?: string; subtitle?: string }>();
    for (const rn of rawNodes) {
      const cid = String(rn.canonicalId || '');
      if (!cid) continue;
      nodeMeta.set(cid, {
        display: String(rn.displayName || shortUrn(cid)),
        label: String(rn.nodeLabel || 'Service'),
        healthState: rn.healthState ? String(rn.healthState) : undefined,
        subtitle: rn.subtitle ? String(rn.subtitle) : cid,
      });
    }

    const combined: Array<Record<string, any>> = [
      ...edges.map((e) => ({ ...e, __confirmed: e.ownerConfirmed !== false && String(e.edgeState || '').toUpperCase() !== 'UNCERTAIN' })),
      ...discoveredEdges.map((e) => ({ ...e, __confirmed: e.edgeState === 'CONFIRMED' || Boolean(e.ownerConfirmed) })),
    ];

    const sharedIds = new Set(sharedResources.map((s) => String(s.canonicalId || s.sharedAssetId)));
    const inDegree = new Map<string, number>();
    const outAdj = new Map<string, string[]>();
    const allIds = new Set<string>();

    combined.slice(0, 40).forEach((e, i) => {
      const src = String(e.sourceCanonicalId || e.fromCanonicalId || `src-${i}`);
      const tgt = String(e.targetCanonicalId || e.toCanonicalId || `tgt-${i}`);
      allIds.add(src);
      allIds.add(tgt);
      if (!inDegree.has(src)) inDegree.set(src, 0);
      inDegree.set(tgt, (inDegree.get(tgt) || 0) + 1);
      outAdj.set(src, [...(outAdj.get(src) || []), tgt]);

      if (!nodeMeta.has(src)) {
        nodeMeta.set(src, {
          display: String(e.sourceDisplay || shortUrn(src)),
          label: String(e.sourceLabel || 'Service'),
        });
      }
      if (!nodeMeta.has(tgt)) {
        nodeMeta.set(tgt, {
          display: String(e.targetDisplay || shortUrn(tgt)),
          label: String(e.targetLabel || 'Dependency'),
        });
      }
    });

    // Compute topological column depth (0=roots/ingress, 1+=downstream, data/shared placed cleanly to right)
    const rank = new Map<string, number>();
    const queue: string[] = [];
    for (const id of allIds) {
      if ((inDegree.get(id) || 0) === 0) {
        rank.set(id, 0);
        queue.push(id);
      }
    }
    while (queue.length > 0) {
      const cur = queue.shift()!;
      const curRank = rank.get(cur) || 0;
      for (const nxt of outAdj.get(cur) || []) {
        const nextRank = Math.min(3, curRank + 1);
        if ((rank.get(nxt) ?? -1) < nextRank) {
          rank.set(nxt, nextRank);
          if (curRank < 3) queue.push(nxt);
        }
      }
    }

    const colCounters = new Map<number, number>();
    const builtNodes: Node[] = [];
    for (const id of allIds) {
      const meta = nodeMeta.get(id)!;
      const isShared = sharedIds.has(id) || SHARED_LABELS.has(meta.label);
      const isData = DATA_LABELS.has(meta.label);
      let col = rank.get(id) ?? 1;
      if (isShared) col = 3;
      else if (isData) col = Math.max(col, 2);
      else if (col > 1) col = 1;

      const row = colCounters.get(col) || 0;
      colCounters.set(col, row + 1);

      const tone = isShared
        ? 'amber'
        : meta.healthState === 'CRITICAL'
          ? 'rose'
          : isData
            ? 'cobalt'
            : 'emerald';

      builtNodes.push({
        id,
        type: 'serviceNode',
        position: { x: 36 + col * 310, y: 26 + row * 116 },
        data: {
          label: meta.display,
          badge: isShared ? 'SHARED/SPOF' : meta.label,
          sub: meta.subtitle || id,
          tone,
          selected: selectedId === id,
          raw: { canonicalId: id, ...meta },
        },
      });
    }

    const maxRowsInCol = Math.max(1, ...Array.from(colCounters.values()));

    const builtEdges: Edge[] = [];
    combined.slice(0, 40).forEach((e, i) => {
      const src = String(e.sourceCanonicalId || e.fromCanonicalId || `src-${i}`);
      const tgt = String(e.targetCanonicalId || e.toCanonicalId || `tgt-${i}`);
      const confirmed = Boolean(e.__confirmed);
      builtEdges.push({
        id: String(e.edgeId || e.id || `edge-${i}`),
        source: src,
        target: tgt,
        label: String(e.relationshipType || e.dependencyType || 'DEPENDS_ON'),
        animated: !confirmed,
        style: {
          stroke: confirmed ? '#059669' : '#d97706',
          strokeWidth: confirmed ? 2.2 : 1.8,
          strokeDasharray: confirmed ? undefined : '5,5',
        },
        markerEnd: {
          type: MarkerType.ArrowClosed,
          color: confirmed ? '#059669' : '#d97706',
        },
        data: e,
      });
    });

    return { flowNodes: builtNodes, flowEdges: builtEdges, maxRows: maxRowsInCol };
  }, [rawNodes, edges, discoveredEdges, sharedResources, selectedId]);

  const canvasHeight = Math.min(760, Math.max(480, 120 + maxRows * 116));
  const graphKey = `${flowNodes.map((n) => n.id).join('|')}::${flowEdges.length}`;
  const hasData = flowNodes.length > 0;
  const containerRef = useRef<HTMLDivElement>(null);

  return (
    <div
      ref={containerRef}
      style={{ height: `${canvasHeight}px` }}
      className="relative w-full overflow-hidden rounded-xl border border-slate-200 bg-slate-50"
      role="region"
      aria-label="Interactive Cloud Dependency Topology Graph"
    >
      <ReactFlow
        nodes={flowNodes}
        edges={flowEdges}
        nodeTypes={nodeTypes}
        minZoom={0.12}
        maxZoom={2.2}
        fitView
        fitViewOptions={{ padding: 0.14 }}
        onEdgeClick={(_, edge) => {
          if (onSelectEdge && edge.data) onSelectEdge(edge.data as Record<string, any>);
        }}
        onNodeClick={(_, node) => {
          if (onSelectNode && (node.data as any)?.raw) onSelectNode((node.data as any).raw);
        }}
      >
        <FitViewHelper graphKey={graphKey} containerRef={containerRef} />
        <Background color="#cbd5e1" gap={20} size={1} />
        {hasData && <Controls />}
        {hasData && <MiniMap zoomable pannable className="!border !border-slate-200 !bg-white" />}
      </ReactFlow>

      {!hasData && (
        <div className="pointer-events-none absolute inset-0 flex items-center justify-center p-6">
          <div className="pointer-events-auto max-w-md rounded-2xl border border-dashed border-slate-300 bg-white/95 p-6 text-center shadow-sm backdrop-blur-xs">
            <div className="text-sm font-bold text-slate-950">No Dependency Edges Projected Yet</div>
            <p className="mt-1.5 text-xs leading-relaxed text-slate-600">
              Load a sample case study in Chaos Workbench or attach a read-only Cloud / Prometheus discovery feed to project multi-tier topology edges into Neo4j.
            </p>
            <div className="mt-4 flex flex-wrap justify-center gap-2">
              <Link
                to="/settings/connections"
                className="inline-flex items-center justify-center rounded-lg bg-slate-950 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800"
              >
                Open Connections & Discovery
              </Link>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
