import { useMemo } from 'react';
import {
  ReactFlow,
  Background,
  Controls,
  MiniMap,
  Handle,
  Position,
  type Node,
  type Edge,
  MarkerType,
} from '@xyflow/react';

function ServiceNode({ data }: { data: { label: string; badge: string; sub?: string; tone?: string } }) {
  const toneBorder =
    data.tone === 'amber'
      ? 'border-amber-400 bg-amber-50/70'
      : data.tone === 'rose'
        ? 'border-rose-400 bg-rose-50/70'
        : data.tone === 'emerald'
          ? 'border-emerald-400 bg-emerald-50/60'
          : 'border-slate-300 bg-white';
  return (
    <div className={`min-w-[180px] rounded-xl border-2 px-3.5 py-2.5 shadow-xs ${toneBorder}`}>
      <Handle type="target" position={Position.Left} className="!h-2.5 !w-2.5 !bg-slate-600" />
      <div className="flex items-center justify-between gap-2">
        <span className="text-xs font-bold text-slate-950">{data.label}</span>
        <span className="rounded bg-slate-900 px-1.5 py-0.5 text-[10px] font-semibold text-white">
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

export function TopologyFlow({
  edges,
  discoveredEdges,
  sharedResources,
  onSelectEdge,
}: {
  edges: Array<Record<string, any>>;
  discoveredEdges: Array<Record<string, any>>;
  sharedResources: Array<Record<string, any>>;
  onSelectEdge?: (edge: Record<string, any>) => void;
}) {
  const { nodes, flowEdges } = useMemo(() => {
    const nodeMap = new Map<string, Node>();
    const combined: Array<Record<string, any>> = [
      ...edges.map((e) => ({ ...e, __confirmed: true })),
      ...discoveredEdges.map((e) => ({ ...e, __confirmed: e.edgeState === 'CONFIRMED' || e.ownerConfirmed })),
    ];

    const sharedIds = new Set(sharedResources.map((s) => String(s.canonicalId)));

    let col0 = 0;
    let col1 = 0;
    const ensureNode = (id: string, display: string, label: string, isTarget: boolean) => {
      if (nodeMap.has(id)) return;
      const isShared = sharedIds.has(id) || label === 'SharedResource' || label === 'FailureDomain';
      const idx = isTarget ? col1++ : col0++;
      nodeMap.set(id, {
        id,
        type: 'serviceNode',
        position: { x: isTarget ? 430 : 40, y: 30 + idx * 105 },
        data: {
          label: display || id.split(':').slice(-1)[0] || id,
          badge: isShared ? 'SHARED/SPOF' : label || 'Service',
          sub: id,
          tone: isShared ? 'amber' : 'emerald',
        },
      });
    };

    const builtEdges: Edge[] = [];
    combined.slice(0, 32).forEach((e, i) => {
      const src = String(e.sourceCanonicalId || e.fromCanonicalId || `src-${i}`);
      const tgt = String(e.targetCanonicalId || e.toCanonicalId || `tgt-${i}`);
      ensureNode(src, String(e.sourceDisplay || src), String(e.sourceLabel || 'Service'), false);
      ensureNode(tgt, String(e.targetDisplay || tgt), String(e.targetLabel || 'Dependency'), true);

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

    if (nodeMap.size === 0) {
      nodeMap.set('empty-placeholder', {
        id: 'empty-placeholder',
        type: 'serviceNode',
        position: { x: 180, y: 110 },
        data: {
          label: 'Zero Observed Topology Edges',
          badge: 'UNKNOWN',
          sub: 'Connect Cloud / OTel Discovery to populate Neo4j graph',
          tone: 'amber',
        },
      });
    }

    return { nodes: Array.from(nodeMap.values()), flowEdges: builtEdges };
  }, [edges, discoveredEdges, sharedResources]);

  return (
    <div
      className="h-[430px] w-full overflow-hidden rounded-xl border border-slate-200 bg-slate-50"
      role="region"
      aria-label="Interactive Cloud Dependency Topology Graph"
    >
      <ReactFlow
        nodes={nodes}
        edges={flowEdges}
        nodeTypes={nodeTypes}
        fitView
        onEdgeClick={(_, edge) => {
          if (onSelectEdge && edge.data) onSelectEdge(edge.data as Record<string, any>);
        }}
      >
        <Background color="#cbd5e1" gap={20} size={1} />
        <Controls />
        <MiniMap zoomable pannable className="!border !border-slate-200 !bg-white" />
      </ReactFlow>
    </div>
  );
}
