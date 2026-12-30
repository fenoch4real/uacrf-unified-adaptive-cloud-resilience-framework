import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import type { BootstrapData } from '../lib/api';
import {
  Activity,
  ArrowDown,
  ArrowRight,
  BrainCircuit,
  Building2,
  CheckCircle2,
  Cpu,
  Factory,
  FileCheck2,
  GitBranch,
  HeartPulse,
  Landmark,
  Layers,
  Lock,
  Radio,
  RefreshCw,
  Scale,
  Server,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';

type LandscapeNodeId =
  | 'threats'
  | 'observe'
  | 'intelligence'
  | 'decision'
  | 'gate'
  | 'orchestration'
  | 'layers'
  | 'outcomes'
  | 'learning'
  | 'governance'
  | 'sec-finance'
  | 'sec-health'
  | 'sec-gov'
  | 'sec-telecom'
  | 'sec-energy'
  | 'sec-enterprise';

interface NodeSpec {
  id: LandscapeNodeId;
  category: string;
  title: string;
  badge: string;
  badgeTone: 'emerald' | 'blue' | 'slate' | 'amber';
  summary: string;
  controls: string[];
  platformMapping: string;
  scopeNote: string;
  routeTo: string;
  routeLabel: string;
}

const NODE_SPECS: Record<LandscapeNodeId, NodeSpec> = {
  threats: {
    id: 'threats',
    category: 'External Trigger',
    title: 'External Threats & Operational Changes',
    badge: 'Continuous Input Stream',
    badgeTone: 'amber',
    summary:
      'Regional cloud outages, Kubernetes scheduling faults, misconfigurations, ransomware or credential compromises, and AI distribution drift continuously perturb production environments.',
    controls: [
      'Detects infrastructure, config, deployment, and AI inference perturbations across clouds',
      'Triggers topology drift comparison against certified critical-journey baselines',
      'Scrubs sensitive PII/PHI/PAN payloads before telemetry enters control-plane storage',
    ],
    platformMapping: 'Edge Gateway (EDGE01) & Discovery Service (S03) Collectors',
    scopeNote:
      'Live customer cloud ingestion activates once read-only IAM/WIF and OpenTelemetry collectors are connected under Cloud Feeds.',
    routeTo: '/settings/connections',
    routeLabel: 'Inspect Cloud Feeds & Collectors',
  },
  observe: {
    id: 'observe',
    category: 'Stage 1 · Anticipatory Loop',
    title: 'Continuous Observability',
    badge: 'Implemented in Core',
    badgeTone: 'emerald',
    summary:
      'Ingests read-only cloud asset inventory, Kubernetes topology, AI endpoint health, and OpenTelemetry signals with strict freshness tracking.',
    controls: [
      'Read-only cloud discovery across AWS, GCP, Azure, OCI, and Kubernetes clusters',
      'Tracks signal freshness timestamps so stale metrics flip to UNKNOWN instead of fake green',
      'Separates read-only observation credentials completely from recovery execution roles (NFR-SEC-003)',
    ],
    platformMapping: 'Discovery Service (S03) + PiiPhiScrubber + Neo4j Topology (S06)',
    scopeNote:
      'Supports multi-cloud collectors via read-only IAM/OIDC bindings configured per tenant.',
    routeTo: '/settings/connections',
    routeLabel: 'Open Cloud Feeds & IaC Packs',
  },
  intelligence: {
    id: 'intelligence',
    category: 'Stage 2 · Anticipatory Loop',
    title: 'Resilience Intelligence & Risk Assessment',
    badge: 'Implemented in Core',
    badgeTone: 'emerald',
    summary:
      'Evaluates cross-layer dependency graphs across 9 fault domains to detect hidden shared points of failure and enforce sector impact tolerances.',
    controls: [
      'Audits failover path independence across DNS, KMS keys, IdPs, storage, and releases (P5)',
      'Scores operational readiness across critical business journeys using deterministic rules',
      'Optional Keras + Ray ML forecasting surfaces early risk advisories strictly in SHADOW mode',
    ],
    platformMapping: 'control-core (Graph S06 + Assessment + Objectives) + ML Trainer',
    scopeNote:
      'ML forecasting runs in SHADOW advisory mode behind dual toggles and auto-demotes if drift exceeds 0.15.',
    routeTo: '/dependencies',
    routeLabel: 'Open Neo4j Dependency Map',
  },
  decision: {
    id: 'decision',
    category: 'Stage 3 · Decision Core',
    title: 'Adaptive Decision-Making',
    badge: 'Implemented in Core',
    badgeTone: 'emerald',
    summary:
      'Combines service-level objectives, dependency context, and sandboxed AI advisor candidates into explainable, bounded resilience actions.',
    controls: [
      'Evaluates candidate recovery paths against customer SLOs and acceptable degradation bounds',
      'Sandboxed AI advisors surface troubleshooting rationale with P7 Critic dissent preserved',
      'Preserves causal context and empirical fallback evidence for AIModel workloads',
    ],
    platformMapping: 'Advisory Service (S09) + control-core (Objectives S05 + Catalog S02)',
    scopeNote:
      'Advisory outputs propose ranked options only; execution requires deterministic policy and approval gates.',
    routeTo: '/advisory',
    routeLabel: 'Open AI Triage & Dissent',
  },
  gate: {
    id: 'gate',
    category: 'Stage 4 · Control Boundary',
    title: 'Policy & Human-Approval Gate',
    badge: 'Zero-Assumption Enforced',
    badgeTone: 'emerald',
    summary:
      'Enforces OPA Rego deterministic safety policies and two-person separation of duties before issuing single-use signed recovery authority tokens.',
    controls: [
      'Blocks unverified automation (HTTP 422) whenever telemetry signals or OPA policies are unavailable',
      'Requires independent dual-party approval (HTTP 403 self-approval block) for high-impact actions',
      'Invalidates stale approvals automatically if blast radius widens (HTTP 409 WIDENING, P2/P3)',
    ],
    platformMapping: 'control-core (Policy S10 · OPA Rego) + Keycloak (S01 · OIDC)',
    scopeNote:
      'Zero-assumption OPA guardrails and dual-approval queues execute natively in this control plane.',
    routeTo: '/control/approvals',
    routeLabel: 'Open 2-Person Approval Inbox',
  },
  orchestration: {
    id: 'orchestration',
    category: 'Stage 5 · Absorption & Restoration',
    title: 'Resilience Orchestration',
    badge: 'Durable Sagas + 8-Layer Undo',
    badgeTone: 'emerald',
    summary:
      'Defaults to safe HITL DRY_RUN_SIMULATED verification or executes Temporal workflows verifying all 8 stack layers with auto-rollback on degradation.',
    controls: [
      'Re-validates live blast radius and single-use RS256 authorization token prior to dispatch',
      'Checks Compute, Kubernetes, App, Data, Security, AI, SLO, and Synthetic User Probe layers (P6)',
      'Runs deterministic compensation rollback automatically whenever post-action checks fail',
    ],
    platformMapping: 'Recovery Service (S11 · Temporal 1.25 + Cloud Gateway Adapters)',
    scopeNote:
      'Human-in-the-Loop simulation is active by default; live cloud mutations require explicit Phase 4 IAM roles.',
    routeTo: '/recover',
    routeLabel: 'Open Safe Recovery Console',
  },
  layers: {
    id: 'layers',
    category: 'Target Socio-Technical Stack',
    title: 'Operational System Layers',
    badge: '3 Synchronized Domains',
    badgeTone: 'blue',
    summary:
      'Aligns preventive and restorative controls across Application & AI Lifecycles, Platform & Operations (K8s, CI/CD, meshes), and Cloud/Edge Infrastructure.',
    controls: [
      'Application & AI Lifecycle: microservices, AIModel inference endpoints, and deterministic fallbacks',
      'Platform & Operations: Kubernetes scheduling, service meshes, GitOps CI gates, and incident response',
      'Infrastructure: multi-region compute, storage replication, KMS/IdP custody, and DNS traffic shifting',
    ],
    platformMapping: 'Unified Neo4j Dependency Graph Across Normalized Cloud & AI Entities',
    scopeNote:
      'Governance and compliance oversight wraps all three operational layers continuously.',
    routeTo: '/resources',
    routeLabel: 'Inspect Shared Cloud Locks',
  },
  outcomes: {
    id: 'outcomes',
    category: 'Verified Assurance Output',
    title: 'Resilience & Service Outcomes',
    badge: 'Immutable Proof',
    badgeTone: 'emerald',
    summary:
      'Sustains essential customer journeys under stress while sealing cryptographically chained evidence bundles and auditor-ready reports.',
    controls: [
      'Writes SHA-256 hash-chained records to immutable Object Lock WORM storage (S04)',
      'Generates live OSCAL 1.1.2 SSP exports and watermarked External Assurance Rooms (S14)',
      'Dispatches HMAC-SHA256 signed CloudEvents webhooks to Slack, PagerDuty, Jira, and SIEMs',
    ],
    platformMapping: 'control-core (Evidence S04 + Reporting S14) + Outbox Stream',
    scopeNote:
      'Technical evidence assembly runs continuously; formal third-party audit sign-off occurs inside Assurance Rooms.',
    routeTo: '/evidence',
    routeLabel: 'Inspect Evidence Vault',
  },
  learning: {
    id: 'learning',
    category: 'Left Closed Loop · Learn & Adapt',
    title: 'Learning & Adaptation',
    badge: 'Implemented (Dual-Approved Adapt)',
    badgeTone: 'emerald',
    summary:
      'Closes the post-incident Learn->Adapt loop by converting verified lessons into owner-assigned proposals for policy thresholds, runbooks, and chaos drills.',
    controls: [
      'Blocks incident closure until SHA-256 verification digests are attached to learning items',
      'AdaptationLifecycleService enforces dual-approval (proposer != reviewer) on every proposal',
      'Retrains optional Keras 3 + Ray ML risk estimators offline behind dual feature toggles',
    ],
    platformMapping: 'control-core (Knowledge S08) + Model Cards + ML Trainer (MLT01)',
    scopeNote:
      'Adaptive changes require explicit human separation-of-duties approval rather than silent self-modification.',
    routeTo: '/knowledge',
    routeLabel: 'Open Post-Incident Lessons',
  },
  governance: {
    id: 'governance',
    category: 'Right Closed Loop · Runtime Oversight',
    title: 'Governance & Compliance',
    badge: '13 Frameworks · 15 Controls',
    badgeTone: 'emerald',
    summary:
      'Embeds regulatory controls, blast-radius limits, and approval authority directly inside runtime decision pathways across 13 compliance frameworks.',
    controls: [
      'Technical crosswalks mapped across SOC 2, ISO 27001/22301/42001, GDPR, DORA, UK PRA, PCI DSS v4.0, NIST AI RMF, HIPAA, FedRAMP, NIS2/NERC CIP & NIST SSDF',
      'Enforces risk-tiered autonomy ceilings (Levels 0-4) and dual-person approval on high-impact actions',
      'Streams decision and control evidence into watermarked Auditor Rooms & OSCAL SSP exports',
    ],
    platformMapping: 'Policy Gate (S10) + ComplianceAssuranceService (S14)',
    scopeNote:
      'Technical controls and evidence bundles generate automatically; CPA/3PAO/QSA reviews consume read-only Assurance Rooms.',
    routeTo: '/assurance',
    routeLabel: 'Open Audit & Assurance Rooms',
  },
  'sec-finance': {
    id: 'sec-finance',
    category: 'Critical Sector · Profile Implemented',
    title: 'Financial Services',
    badge: 'Sector Profile + DORA / PCI / SOC 2',
    badgeTone: 'emerald',
    summary:
      'Protects payment clearing, trading platforms, and AI fraud-scoring paths with deterministic continuity rules, dual-approval custody, and financial regulatory mappings.',
    controls: [
      'SectorProfileService binds Financial Services impact outcomes with DORA, SOC 2, PCI DSS v4.0 & UK PRA crosswalks',
      'Audits hidden shared HSM/KMS keys, identity providers, and settlement database bottlenecks',
      'Caps bounded autonomy at Level 3 with mandatory dual-human approval for irreversible controls',
    ],
    platformMapping: 'SectorProfileService (FINANCIAL_SERVICES) + EU DORA / PCI DSS / SOC 2',
    scopeNote:
      'Technical sector profile, autonomy ceilings, and compliance mappings execute natively.',
    routeTo: '/setup',
    routeLabel: 'Configure Sector Profile',
  },
  'sec-health': {
    id: 'sec-health',
    category: 'Critical Sector · Profile Implemented',
    title: 'Healthcare Systems',
    badge: 'Sector Profile + HIPAA / ISO 42001',
    badgeTone: 'emerald',
    summary:
      'Safeguards EHR availability, clinical workflows, and diagnostic AI systems with pre-storage PHI redaction, model drift demotion, and Level 2 autonomy ceiling.',
    controls: [
      'Redacts PHI/PII automatically at ingress before telemetry touches control-plane storage',
      'Maps safeguards and model drift demotion directly to HIPAA, ISO 42001 & NIST AI RMF controls',
      'Caps automated autonomy at Level 2 so clinical AI changes remain clinician/operator-gated',
    ],
    platformMapping: 'SectorProfileService (HEALTHCARE) + PiiPhiScrubber + HIPAA / ISO 42001',
    scopeNote:
      'Sector autonomy ceilings and PHI redaction run natively across ingestion and advisory.',
    routeTo: '/setup',
    routeLabel: 'Configure Sector Profile',
  },
  'sec-gov': {
    id: 'sec-gov',
    category: 'Critical Sector · Profile Implemented',
    title: 'Government Infrastructure',
    badge: 'Sector Profile + FedRAMP / OSCAL',
    badgeTone: 'emerald',
    summary:
      'Supports citizen service continuity, identity sovereignty, and OSCAL 1.1.2 evidence packaging with FIPS 3072-bit RSA profiles and Level 2 autonomy ceiling.',
    controls: [
      'Produces OSCAL 1.1.2 artifacts mapped to FedRAMP, NIST SSDF, ISO 27001 & ISO 22301 controls',
      'Enforces PostgreSQL FORCE RLS isolation and strict separation of read discovery from recovery roles',
      'Applies 3072-bit RSA FIPS crypto profile and immutable Object Lock authority trails',
    ],
    platformMapping: 'SectorProfileService (GOVERNMENT) + FedRAMP / NIST SSDF / OSCAL 1.1.2',
    scopeNote:
      'Technical controls and OSCAL SSP export run natively in ED-REG-BOUNDARY.',
    routeTo: '/assurance',
    routeLabel: 'Export OSCAL 1.1.2 SSP',
  },
  'sec-telecom': {
    id: 'sec-telecom',
    category: 'Critical Sector · Profile Implemented',
    title: 'Telecommunications',
    badge: 'Sector Profile + NIS2 / ISO 22301',
    badgeTone: 'blue',
    summary:
      'Governs multi-cluster Kubernetes, DNS, and gateway failover paths with bounded blast radius, 8-layer probe verification, and EU NIS2 / ISO 22301 mappings.',
    controls: [
      'Tracks cross-region cluster, DNS, and gateway coupling through the Neo4j dependency graph',
      'Validates service restoration through live 8-layer probes and automatic rollback compensation',
      'Maps continuity and zero-assumption controls to EU NIS2, ISO 22301 & SOC 2 crosswalks',
    ],
    platformMapping: 'SectorProfileService (TELECOMMUNICATIONS) + K8s/DNS Adapters + NIS2',
    scopeNote:
      'Models multi-cloud K8s and edge control-plane workloads natively.',
    routeTo: '/dependencies',
    routeLabel: 'Inspect Cluster & DNS Graph',
  },
  'sec-energy': {
    id: 'sec-energy',
    category: 'Critical Sector · Profile Implemented',
    title: 'Energy & Industrial Systems',
    badge: 'Sector Profile + NERC CIP / NIS2',
    badgeTone: 'blue',
    summary:
      'Enforces strict zero-assumption handling on stale telemetry and human-gated Level 2 boundary controls mapped to NERC CIP and EU NIS2.',
    controls: [
      'Halts unverified automation whenever signals go stale or missing across cyber-physical boundaries',
      'Keeps human approval mandatory (max autonomy Level 2) before executing cross-domain actions',
      'Maps operational recovery and incident learning closure directly to NERC CIP / EU NIS2 controls',
    ],
    platformMapping: 'SectorProfileService (ENERGY_INDUSTRIAL) + Zero-Assumption OPA + NERC CIP',
    scopeNote:
      'Enforces strict Level 2 boundary governance across cloud infrastructure.',
    routeTo: '/control',
    routeLabel: 'Check Telemetry Freshness',
  },
  'sec-enterprise': {
    id: 'sec-enterprise',
    category: 'Sector Profile · Profile Implemented',
    title: 'General Enterprise Cloud',
    badge: 'Sector Profile + SOC 2 / ISO 27001',
    badgeTone: 'emerald',
    summary:
      'Protects SaaS, internal developer platforms, and multi-cloud enterprise customer journeys with SOC 2 / ISO 27001 crosswalks and Level 3 bounded autonomy.',
    controls: [
      'Prevents hidden cross-region KMS/IdP/DNS bottlenecks across critical SaaS customer journeys',
      'Automates continuous control evidence collection mapped directly to SOC 2 Type II & ISO/IEC 27001',
      'Caps bounded automation at Level 3 with dual-person custody for shared infrastructure mutations',
    ],
    platformMapping: 'SectorProfileService (GENERAL_ENTERPRISE) + SOC 2 / ISO 27001',
    scopeNote:
      'Technical sector caps and automated SOC 2 / OSCAL exports execute natively.',
    routeTo: '/journeys',
    routeLabel: 'Review Customer Journeys',
  },
};

const CORE_STAGES: {
  id: LandscapeNodeId;
  step: string;
  label: string;
  sublabel: string;
  icon: typeof Activity;
}[] = [
  {
    id: 'observe',
    step: '01',
    label: 'Continuous Observability',
    sublabel: 'Multi-cloud read discovery · OTel · Freshness checks',
    icon: Activity,
  },
  {
    id: 'intelligence',
    step: '02',
    label: 'Resilience Intelligence & Risk Assessment',
    sublabel: '9-domain independence graph · Shadow ML risk',
    icon: Cpu,
  },
  {
    id: 'decision',
    step: '03',
    label: 'Adaptive Decision-Making',
    sublabel: 'SLO evaluation · Sandboxed AI advisor candidates',
    icon: BrainCircuit,
  },
  {
    id: 'gate',
    step: '04',
    label: 'Policy & Human-Approval Gate',
    sublabel: 'Zero-assumption OPA Rego rules · Dual-person token release',
    icon: Lock,
  },
  {
    id: 'orchestration',
    step: '05',
    label: 'Resilience Orchestration',
    sublabel: 'Durable Temporal sagas · 8-layer probe & auto-undo',
    icon: GitBranch,
  },
];

interface LiveNodeSignal {
  pill: string;
  tone: 'emerald' | 'blue' | 'slate' | 'amber';
  headline: string;
  detail: string;
}

const SECTORS: {
  id: LandscapeNodeId;
  sectorCode: string;
  label: string;
  sub: string;
  icon: typeof Landmark;
}[] = [
  { id: 'sec-finance', sectorCode: 'FINANCIAL_SERVICES', label: 'Financial Services', sub: 'DORA · PCI · SOC 2', icon: Landmark },
  { id: 'sec-health', sectorCode: 'HEALTHCARE', label: 'Healthcare', sub: 'HIPAA · ISO 42001', icon: HeartPulse },
  { id: 'sec-gov', sectorCode: 'GOVERNMENT', label: 'Government', sub: 'FedRAMP · OSCAL', icon: Building2 },
  { id: 'sec-telecom', sectorCode: 'TELECOMMUNICATIONS', label: 'Telecom & Edge', sub: 'NIS2 · K8s Edge', icon: Radio },
  { id: 'sec-energy', sectorCode: 'ENERGY_INDUSTRIAL', label: 'Energy & Industrial', sub: 'NERC CIP · NIS2', icon: Factory },
  { id: 'sec-enterprise', sectorCode: 'GENERAL_ENTERPRISE', label: 'General Enterprise', sub: 'SOC 2 · ISO 27001', icon: Server },
];

const asArray = (v: unknown): any[] => (Array.isArray(v) ? v : []);
const asObj = (v: unknown): Record<string, any> =>
  v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, any>) : {};

function buildLiveSignals(
  bootstrap?: BootstrapData,
  data?: Record<string, any>,
): { signals: Record<LandscapeNodeId, LiveNodeSignal>; activeSectorCode: string; isDefaultSector: boolean } {
  const evals = asArray(data?.evaluations);
  const conns = asArray(data?.connections);
  const assessments = asArray(data?.assessments);
  const proposals = asArray(data?.proposals);
  const services = asArray(data?.services);
  const agents = asArray(data?.agents);
  const aiDependencies = asArray(data?.aiDependencies);
  const models = asArray(data?.models);
  const certifications = asArray(data?.certifications);
  const journeys = asArray(data?.journeys);
  const executions = asArray(data?.executions);
  const learningItems = asArray(data?.learningItems);
  const adaptations = asArray(data?.adaptations);
  const valueSummary = asObj(data?.valueSummary);
  const sectorProfile = asObj(data?.sectorProfile);
  const policyStatus = asObj(data?.policyStatus);

  const activeSectorCode = String(sectorProfile.sectorCode || 'GENERAL_ENTERPRISE')
    .trim()
    .toUpperCase()
    .replace(/[\s-]+/g, '_');
  const isDefaultSector = !sectorProfile.sectorCode || String(sectorProfile.updatedBy || '') === 'default';
  const sectorAutonomy = sectorProfile.maxAutonomyLevel ?? 3;
  const sectorDual = sectorProfile.requiresDualApproval !== false;
  const envName = String(bootstrap?.activeEnvironment?.name || 'Workspace');
  const isProd = Boolean(bootstrap?.activeEnvironment?.production);

  const firstEval = evals[0] || null;
  const riskState = firstEval ? String(firstEval.riskState || 'UNKNOWN') : 'UNKNOWN';
  const nonNormalEvals = evals.filter((e) => {
    const st = String(e?.riskState || 'UNKNOWN').toUpperCase();
    return st !== 'NORMAL';
  });
  const pendingProposals = proposals.filter(
    (p) => String(p?.approvalStatus || '').toUpperCase() === 'PENDING_APPROVAL',
  );
  const pendingAdaptations = adaptations.filter((a) => {
    const st = String(a?.status || a?.approvalStatus || '').toUpperCase();
    return st === 'PROPOSED' || st === 'PENDING' || st === 'PENDING_APPROVAL';
  });
  const openLearnings = learningItems.filter(
    (l) => String(l?.status || '').toUpperCase() !== 'CLOSED',
  );

  const providers: string[] = asArray(valueSummary.connectedProviders).map(String);
  const blockingDomains: string[] = asArray(valueSummary.blockingSharedDomains).map(String);
  const spofsBlocked = Number(valueSummary.spofsBlocked ?? 0);
  const pathsCertified = Number(valueSummary.pathsCertified ?? 0);
  const aiTotal = Number(valueSummary.aiDependenciesTotal ?? aiDependencies.length);
  const aiQualified = Number(valueSummary.aiDependenciesQualified ?? 0);
  const shadowModels = Number(
    valueSummary.modelsShadow ?? models.filter((m) => String(m?.promotionStage || '') === 'SHADOW').length,
  );
  const journeysApproved = Number(valueSummary.journeysWithApprovedImpact ?? 0);
  const sealedAssessments = assessments.filter(
    (a) => String(a?.reportStatus || '').toUpperCase() === 'ISSUED',
  ).length;
  const draftAssessments = assessments.length - sealedAssessments;
  const meteredEvents = Number(valueSummary.meteredEvents ?? 0);
  const latestExec = executions[0] || null;
  const latestExecStatus = latestExec
    ? String(latestExec.executionStatus || latestExec.workflowState || '').toUpperCase()
    : '';
  const latestExecHitl = latestExec ? String(latestExec.hitlStatus || '').toUpperCase() : '';
  const orchDisplayStatus = latestExecHitl || latestExecStatus || 'UNKNOWN';
  const hasOpaStatus = Object.keys(policyStatus).length > 0;
  const opaEnabled = Boolean(policyStatus.opaEnabled);
  const opaReachable = Boolean(policyStatus.opaReachable);

  let gatePill = 'Guard Standby';
  let gateTone: LiveNodeSignal['tone'] = 'slate';
  if (opaEnabled && !opaReachable && hasOpaStatus) {
    gatePill = 'OPA Unreachable';
    gateTone = 'amber';
  } else if (pendingProposals.length > 0) {
    gatePill = `${pendingProposals.length} Pending`;
    gateTone = 'amber';
  } else if (opaReachable) {
    gatePill = isProd ? 'OPA Strict Prod' : 'OPA Enforced';
    gateTone = 'emerald';
  } else if (hasOpaStatus) {
    gatePill = isProd ? 'Prod Guard On' : 'Core Guard Ready';
    gateTone = 'emerald';
  }

  let orchTone: LiveNodeSignal['tone'] = 'slate';
  if (latestExec) {
    const isVerifiedOutcome =
      latestExecHitl === 'HUMAN_CONFIRMED_VERIFIED' ||
      latestExecHitl === 'LIVE_EXECUTED' ||
      latestExecStatus === 'EXECUTED_AND_VERIFIED' ||
      latestExecStatus === 'COMPLETED' ||
      latestExecStatus === 'VALIDATED';
    orchTone = isVerifiedOutcome ? 'emerald' : 'amber';
  }

  const signals: Record<LandscapeNodeId, LiveNodeSignal> = {
    threats: {
      pill: nonNormalEvals.length > 0 || spofsBlocked > 0
        ? `${nonNormalEvals.length} Alert · ${spofsBlocked} SPOF`
        : evals.length > 0 ? 'Nominal' : 'Awaiting Signals',
      tone: nonNormalEvals.length > 0 || spofsBlocked > 0 ? 'amber' : evals.length > 0 ? 'emerald' : 'slate',
      headline: `${nonNormalEvals.length} non-normal evaluation(s) · ${spofsBlocked} shared-fate blocker(s)`,
      detail: blockingDomains.length > 0
        ? `Shared domains blocking failover: ${blockingDomains.join(', ')}.`
        : evals.length > 0
          ? `Monitoring ${evals.length} objective evaluation(s) in ${envName}.`
          : `Zero-Assumption active in ${envName}: no synthetic fault triggers injected.`,
    },
    observe: {
      pill: conns.length > 0 ? `${conns.length} Feed${conns.length === 1 ? '' : 's'}` : '0 Feeds',
      tone: conns.length > 0 ? 'emerald' : 'slate',
      headline: conns.length > 0
        ? `${conns.length} cloud connection(s) (${providers.join(', ') || 'configured'})`
        : 'No read-only cloud feeds attached yet',
      detail: conns.length > 0
        ? `Polling ${services.length} workload(s) and ${agents.length} AI agent(s) on ${envName}.`
        : 'Connect AWS, GCP, Azure, OCI, or OTel in /settings/connections to ingest live inventory.',
    },
    intelligence: {
      pill: spofsBlocked > 0
        ? `${spofsBlocked} SPOF Blocked`
        : pathsCertified > 0
          ? `${pathsCertified} Certified`
          : `${assessments.length} Assessment${assessments.length === 1 ? '' : 's'}`,
      tone: spofsBlocked > 0 ? 'amber' : pathsCertified > 0 || aiQualified > 0 ? 'emerald' : 'slate',
      headline: `${pathsCertified} certified path(s), ${spofsBlocked} SPOF(s), ${aiQualified}/${aiTotal} AI fallbacks`,
      detail: `${assessments.length} P1/P5 assessment${assessments.length === 1 ? '' : 's'} · ${models.length} ML card(s) (${shadowModels} SHADOW).`,
    },
    decision: {
      pill: riskState,
      tone: riskState === 'NORMAL' ? 'emerald' : riskState === 'UNKNOWN' ? 'slate' : 'amber',
      headline: `Primary risk posture: ${riskState} · ${agents.length} AI agent(s)`,
      detail: firstEval
        ? `Latest SLI observation: ${firstEval.observedSliValue ?? '--'} (evaluated against S05 rules).`
        : 'GOV-TEL-001 active: risk stays UNKNOWN until fresh verified telemetry arrives.',
    },
    gate: {
      pill: gatePill,
      tone: gateTone,
      headline: `${pendingProposals.length} approval proposal(s) queued · ${proposals.length} total`,
      detail: `${opaReachable ? 'Live OPA Rego policy sidecar verified' : hasOpaStatus && opaEnabled ? 'OPA sidecar unreachable — fail-closed active' : 'Deterministic Core policy guard active'} on ${isProd ? 'LIVE PRODUCTION' : 'SANDBOX'} boundary.`,
    },
    orchestration: {
      pill: latestExec ? orchDisplayStatus : `${executions.length} Runs`,
      tone: orchTone,
      headline: latestExec
        ? `Latest S11 run: ${orchDisplayStatus}${latestExecHitl && latestExecStatus && latestExecHitl !== latestExecStatus ? ` (${latestExecStatus})` : ''}`
        : '0 recovery executions recorded (HITL standby)',
      detail: `Total tracked S11 workflows: ${executions.length}. Default safety mode stays HITL / DRY_RUN_SIMULATED.`,
    },
    layers: {
      pill: `${services.length + agents.length} Assets · ${journeys.length} Journeys`,
      tone: services.length + agents.length > 0 ? 'blue' : 'slate',
      headline: `${services.length} services, ${agents.length} AI workloads across ${journeys.length} journey(s)`,
      detail: `${journeysApproved}/${journeys.length} critical customer journey(s) have dual-approved business impact profiles.`,
    },
    outcomes: {
      pill: `${assessments.length} Reports · ${meteredEvents} Metered`,
      tone: sealedAssessments > 0 ? 'emerald' : assessments.length > 0 ? 'amber' : 'slate',
      headline: `${sealedAssessments} sealed / ${draftAssessments} draft P1 report(s) · ${certifications.length} P5 certification(s)`,
      detail: `${meteredEvents} commercial metering event(s) & immutable WORM verification records tracked in S14.`,
    },
    learning: {
      pill: `${openLearnings.length} Open · ${pendingAdaptations.length} Adapt`,
      tone: pendingAdaptations.length > 0 || openLearnings.length > 0 ? 'amber' : learningItems.length + adaptations.length > 0 ? 'blue' : 'slate',
      headline: `${openLearnings.length}/${learningItems.length} open learning item(s) · ${adaptations.length} adaptation proposal(s)`,
      detail: `${pendingAdaptations.length} adaptation proposal(s) awaiting independent second-person approval.`,
    },
    governance: {
      pill: `${activeSectorCode.replace(/_/g, ' ')} · L${sectorAutonomy}`,
      tone: isDefaultSector ? 'blue' : 'emerald',
      headline: `${isDefaultSector ? 'Default' : 'Bound'} Sector: ${sectorProfile.displayName || activeSectorCode} (Max Autonomy L${sectorAutonomy})`,
      detail: `Dual-person approval: ${sectorDual ? 'MANDATORY' : 'OPTIONAL'} · 13-framework OSCAL crosswalk active.`,
    },
    'sec-finance': { pill: 'DORA / PCI', tone: 'slate', headline: '', detail: '' },
    'sec-health': { pill: 'HIPAA / AI', tone: 'slate', headline: '', detail: '' },
    'sec-gov': { pill: 'FedRAMP', tone: 'slate', headline: '', detail: '' },
    'sec-telecom': { pill: 'NIS2', tone: 'slate', headline: '', detail: '' },
    'sec-energy': { pill: 'NERC CIP', tone: 'slate', headline: '', detail: '' },
    'sec-enterprise': { pill: 'SOC 2 / ISO', tone: 'slate', headline: '', detail: '' },
  };

  for (const sec of SECTORS) {
    const isBound = sec.sectorCode === activeSectorCode;
    const fws = asArray(sectorProfile.recommendedFrameworks).length > 0
      ? asArray(sectorProfile.recommendedFrameworks).join(', ')
      : sec.sub;
    signals[sec.id] = {
      pill: isBound ? `${isDefaultSector ? 'DEFAULT' : 'ACTIVE'} · L${sectorAutonomy}` : sec.sub,
      tone: isBound ? (isDefaultSector ? 'blue' : 'emerald') : 'slate',
      headline: isBound
        ? `${isDefaultSector ? 'DEFAULT TEMPLATE' : 'ACTIVE TENANT PROFILE'} · Max Autonomy Level ${sectorAutonomy} · Dual Approval ${sectorDual ? 'ON' : 'OFF'}`
        : `Standby template (${sec.sub}) — switch in /setup or Admin Suite`,
      detail: isBound
        ? `Active recommended frameworks: ${fws}.`
        : `Currently running ${sectorProfile.displayName || activeSectorCode}; click Configure Sector Profile to bind ${sec.label}.`,
    };
  }

  return { signals, activeSectorCode, isDefaultSector };
}

export function OperatingLandscapeMap({
  bootstrap,
  data,
}: {
  bootstrap?: BootstrapData;
  data?: Record<string, any>;
} = {}) {
  const [selected, setSelected] = useState<LandscapeNodeId>('gate');
  const active = NODE_SPECS[selected];
  const { signals, activeSectorCode, isDefaultSector } = buildLiveSignals(bootstrap, data);
  const liveActive = signals[selected];

  const badgeStyles: Record<NodeSpec['badgeTone'], string> = {
    emerald: 'border-emerald-200 bg-emerald-50 text-emerald-800',
    blue: 'border-blue-200 bg-blue-50 text-blue-800',
    slate: 'border-slate-200 bg-slate-100 text-slate-700',
    amber: 'border-amber-200 bg-amber-50 text-amber-800',
  };

  const dotStyles: Record<LiveNodeSignal['tone'], string> = {
    emerald: 'bg-emerald-500',
    blue: 'bg-blue-500',
    slate: 'bg-slate-400',
    amber: 'bg-amber-500',
  };

  const buttonRing = (id: LandscapeNodeId) =>
    selected === id
      ? 'border-emerald-500 ring-2 ring-emerald-500/20 bg-emerald-50/50 shadow-xs'
      : 'border-slate-200 bg-white hover:border-slate-300 hover:bg-slate-50/70';

  return (
    <section
      aria-label="Interactive Closed-Loop Architecture and Critical Sector Map"
      className="mt-6 overflow-hidden rounded-3xl border border-slate-200 bg-white shadow-xs"
    >
      {/* Header Bar */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200 bg-slate-50/80 px-6 py-4">
        <div>
          <p className="text-[11px] font-bold tracking-widest text-emerald-700 uppercase">
            Live Control Plane Telemetry · {bootstrap?.activeEnvironment?.name || 'Workspace'}
          </p>
          <h2 className="font-display mt-0.5 text-lg font-bold text-slate-950 sm:text-xl">
            Interactive Closed-Loop Architecture &amp; Critical Sector Map
          </h2>
        </div>
        <div className="flex flex-wrap items-center gap-3 text-[11px] font-medium text-slate-600">
          <span className="inline-flex items-center gap-1.5">
            <span className="h-2 w-2 rounded-full bg-emerald-500" />
            Verified / Healthy
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="h-2 w-2 rounded-full bg-amber-500" />
            Attention / Pending
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="h-2 w-2 rounded-full bg-slate-400" />
            Awaiting Data / Standby
          </span>
        </div>
      </div>

      {/* Main Split: Left Architecture Landscape + Right Grounded Inspector */}
      <div className="grid gap-0 lg:grid-cols-12">
        {/* DIAGRAM CANVAS (7 cols) */}
        <div className="bg-slate-50/40 p-5 sm:p-6 lg:col-span-7 lg:border-r lg:border-slate-200">
          {/* Top External Trigger */}
          <div className="flex flex-col items-center">
            <button
              type="button"
              onClick={() => setSelected('threats')}
              className={`w-full max-w-md rounded-xl border px-4 py-2.5 text-center transition ${
                selected === 'threats'
                  ? 'border-amber-500 bg-amber-50 ring-2 ring-amber-500/20'
                  : 'border-amber-200 bg-amber-50/60 hover:border-amber-300'
              }`}
            >
              <div className="flex items-center justify-center gap-2 text-xs font-bold text-amber-900">
                <ShieldAlert className="h-4 w-4 text-amber-600" />
                <span>External Threats &amp; Operational Changes</span>
                <span className={`rounded-full border px-2 py-0.5 text-[10px] font-semibold ${badgeStyles[signals.threats.tone]}`}>
                  {signals.threats.pill}
                </span>
              </div>
              <p className="mt-0.5 text-[11px] text-amber-800/80">
                {signals.threats.headline}
              </p>
            </button>
            <div className="my-1.5 flex items-center gap-1.5 text-[10px] font-medium text-slate-500">
              <ArrowDown className="h-3.5 w-3.5 text-slate-600" />
              <span>Continuous signals &amp; perturbations</span>
            </div>
          </div>

          {/* UACRF Framework Boundary */}
          <div className="rounded-2xl border-2 border-slate-300 bg-white p-3.5 shadow-inner sm:p-4">
            <div className="mb-3 flex items-center justify-between">
              <span className="rounded-md border border-emerald-200 bg-emerald-50 px-2.5 py-0.5 text-[10px] font-bold tracking-wider text-emerald-800 uppercase">
                UACRF Framework Boundary
              </span>
              <span className="text-[11px] font-medium text-slate-500">
                Independent Multi-Cloud Control Plane
              </span>
            </div>

            {/* 3-Column Closed Loop: Learning Rail | Core Stack | Governance Rail */}
            <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-12">
              {/* Left Rail: Learning & Adaptation */}
              <button
                type="button"
                onClick={() => setSelected('learning')}
                className={`flex flex-row items-center justify-between gap-2 rounded-xl border p-3 text-left transition sm:col-span-2 sm:flex-col sm:justify-center sm:text-center ${
                  selected === 'learning'
                    ? 'border-blue-500 bg-blue-50 ring-2 ring-blue-500/20'
                    : 'border-blue-200 bg-blue-50/50 hover:border-blue-300'
                }`}
              >
                <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-blue-100 text-blue-700">
                  <RefreshCw className="h-4 w-4" />
                </div>
                <div>
                  <p className="text-xs font-bold text-blue-950">Learning &amp; Adaptation</p>
                  <p className="mt-1 text-[10px] leading-snug text-blue-800/80">
                    {signals.learning.pill}
                  </p>
                </div>
              </button>

              {/* Center Spine: 5 Pipeline Stages + 3 System Layers + Outcomes */}
              <div className="space-y-1.5 sm:col-span-8">
                {CORE_STAGES.map((stage) => {
                  const Icon = stage.icon;
                  const sig = signals[stage.id];
                  return (
                    <button
                      key={stage.id}
                      type="button"
                      onClick={() => setSelected(stage.id)}
                      className={`flex w-full items-center gap-3 rounded-xl border px-3 py-2 text-left transition ${buttonRing(
                        stage.id,
                      )}`}
                    >
                      <div
                        className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-lg text-xs font-bold ${
                          selected === stage.id
                            ? 'bg-emerald-700 text-white'
                            : 'bg-slate-100 text-slate-700'
                        }`}
                      >
                        <Icon className="h-3.5 w-3.5" />
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center justify-between gap-1.5">
                          <span className="text-xs font-bold leading-snug text-slate-900">
                            {stage.step}. {stage.label}
                          </span>
                          <span className="inline-flex shrink-0 items-center gap-1.5">
                            <span className={`rounded-full border px-1.5 py-0.5 text-[10px] font-semibold ${badgeStyles[sig.tone]}`}>
                              {sig.pill}
                            </span>
                            <span className={`h-1.5 w-1.5 rounded-full ${dotStyles[sig.tone]}`} />
                          </span>
                        </div>
                        <p className="truncate text-[10px] text-slate-500">{sig.headline}</p>
                      </div>
                    </button>
                  );
                })}

                {/* Operational System Layers (3-up box) */}
                <button
                  type="button"
                  onClick={() => setSelected('layers')}
                  className={`w-full rounded-xl border p-2.5 text-left transition ${
                    selected === 'layers'
                      ? 'border-blue-500 bg-blue-50/70 ring-2 ring-blue-500/20'
                      : 'border-slate-200 bg-slate-50 hover:border-slate-300'
                  }`}
                >
                  <div className="mb-1.5 flex items-center justify-between gap-2">
                    <span className="inline-flex items-center gap-1.5 text-[11px] font-bold text-slate-800">
                      <Layers className="h-3.5 w-3.5 text-blue-600" />
                      Operational System Layers
                    </span>
                    <span className="text-[10px] font-semibold text-blue-700">{signals.layers.pill}</span>
                  </div>
                  <div className="grid grid-cols-1 gap-1.5 text-center sm:grid-cols-3">
                    {[
                      { label: 'Application & AI Lifecycle', icon: Sparkles },
                      { label: 'Platform & Operations', icon: Server },
                      { label: 'Infrastructure Layer', icon: Layers },
                    ].map((layer) => {
                      const LayerIcon = layer.icon;
                      return (
                        <div
                          key={layer.label}
                          className="rounded-lg border border-slate-200 bg-white px-1.5 py-1.5 text-[10px] font-semibold text-slate-700"
                        >
                          <LayerIcon className="mx-auto mb-0.5 h-3 w-3 text-slate-500" />
                          {layer.label}
                        </div>
                      );
                    })}
                  </div>
                </button>

                {/* Resilience & Service Outcomes */}
                <button
                  type="button"
                  onClick={() => setSelected('outcomes')}
                  className={`flex w-full items-center justify-between gap-2 rounded-xl border px-3 py-2 text-left transition ${buttonRing(
                    'outcomes',
                  )}`}
                >
                  <div className="flex items-center gap-2.5 min-w-0">
                    <div className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-emerald-100 text-emerald-700">
                      <FileCheck2 className="h-3.5 w-3.5" />
                    </div>
                    <div className="min-w-0">
                      <p className="text-xs font-bold text-slate-900">
                        Resilience &amp; Service Outcomes
                      </p>
                      <p className="truncate text-[10px] text-slate-500">
                        {signals.outcomes.headline}
                      </p>
                    </div>
                  </div>
                  <span className={`shrink-0 rounded-full border px-2 py-0.5 text-[10px] font-semibold ${badgeStyles[signals.outcomes.tone]}`}>
                    {signals.outcomes.pill}
                  </span>
                </button>
              </div>

              {/* Right Rail: Governance & Compliance */}
              <button
                type="button"
                onClick={() => setSelected('governance')}
                className={`flex flex-row items-center justify-between gap-2 rounded-xl border p-3 text-left transition sm:col-span-2 sm:flex-col sm:justify-center sm:text-center ${
                  selected === 'governance'
                    ? 'border-emerald-500 bg-emerald-50 ring-2 ring-emerald-500/20'
                    : 'border-emerald-200 bg-emerald-50/40 hover:border-emerald-300'
                }`}
              >
                <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-emerald-100 text-emerald-700">
                  <Scale className="h-4 w-4" />
                </div>
                <div>
                  <p className="text-xs font-bold text-emerald-950">Governance &amp; Compliance</p>
                  <p className="mt-1 text-[10px] leading-snug text-emerald-900/75">
                    {signals.governance.pill}
                  </p>
                </div>
              </button>
            </div>
          </div>

          {/* Connector to Protected Critical Digital Services */}
          <div className="my-2 flex items-center justify-center gap-1.5 text-[10px] font-medium text-slate-500">
            <ArrowDown className="h-3.5 w-3.5 text-emerald-600" />
            <span>Sustained essential digital service delivery across critical sectors</span>
          </div>

          {/* Bottom Bar: 6 Digital Infrastructure Sector Profiles */}
          <div className="rounded-2xl border border-slate-200 bg-white p-3">
            <div className="mb-2 flex items-center justify-between gap-2">
              <span className="text-[11px] font-bold tracking-wider text-slate-800 uppercase">
                Protected Critical Digital Services (6 Sector Profiles)
              </span>
              <span className="text-[10px] font-medium text-emerald-700">
                {isDefaultSector ? 'Default: ' : 'Active: '}
                {activeSectorCode.replace(/_/g, ' ')}
              </span>
            </div>
            <div className="grid grid-cols-2 gap-1.5 sm:grid-cols-3 lg:grid-cols-6">
              {SECTORS.map((sec) => {
                const SecIcon = sec.icon;
                const isSel = selected === sec.id;
                const isBound = sec.sectorCode === activeSectorCode;
                return (
                  <button
                    key={sec.id}
                    type="button"
                    onClick={() => setSelected(sec.id)}
                    className={`min-w-0 overflow-hidden rounded-xl border px-2 py-2 text-center transition ${
                      isSel
                        ? 'border-blue-600 bg-blue-50 text-blue-950 ring-2 ring-blue-600/20'
                        : isBound
                          ? isDefaultSector
                            ? 'border-blue-300 bg-blue-50/40 text-slate-900'
                            : 'border-emerald-400 bg-emerald-50/70 text-emerald-950'
                          : 'border-slate-200 bg-slate-50/70 text-slate-800 hover:border-slate-300 hover:bg-white'
                    }`}
                  >
                    <SecIcon
                      className={`mx-auto h-4 w-4 ${isSel ? 'text-blue-600' : isBound ? (isDefaultSector ? 'text-blue-600' : 'text-emerald-700') : 'text-slate-600'}`}
                    />
                    <p className="mt-1 text-[11px] leading-tight font-bold">{sec.label}</p>
                    <p className="mt-0.5 text-[9px] font-semibold text-slate-500">
                      {isBound ? `${isDefaultSector ? 'DEFAULT' : 'ACTIVE'} · ${sec.sub}` : sec.sub}
                    </p>
                  </button>
                );
              })}
            </div>
          </div>
        </div>

        {/* INSPECTOR PANEL (5 cols) */}
        <div className="flex flex-col justify-between bg-white p-6 sm:p-7 lg:col-span-5">
          <div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-[11px] font-bold tracking-widest text-slate-500 uppercase">
                {active.category}
              </span>
              <span
                className={`rounded-full border px-2.5 py-0.5 text-[11px] font-semibold ${
                  badgeStyles[liveActive.tone]
                }`}
              >
                {liveActive.pill}
              </span>
            </div>

            <h3 className="font-display mt-3 text-2xl font-bold text-slate-950">{active.title}</h3>
            <p className="mt-3 text-sm leading-relaxed text-slate-600">{active.summary}</p>

            {/* Live Environment Signal */}
            <div className={`mt-4 rounded-xl border p-3.5 ${badgeStyles[liveActive.tone]}`}>
              <p className="text-[10px] font-bold tracking-wider uppercase opacity-80">
                Live Environment Signal ({bootstrap?.activeEnvironment?.name || 'Workspace'})
              </p>
              <p className="mt-1 text-xs font-bold">{liveActive.headline}</p>
              <p className="mt-1 text-[11px] leading-relaxed opacity-90">{liveActive.detail}</p>
            </div>

            <div className="mt-6">
              <p className="text-xs font-bold tracking-wider text-slate-800 uppercase">
                Verified Capabilities &amp; Boundaries
              </p>
              <ul className="mt-3 space-y-2.5">
                {active.controls.map((item) => (
                  <li key={item} className="flex items-start gap-2.5 text-xs leading-relaxed text-slate-700">
                    <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
                    <span>{item}</span>
                  </li>
                ))}
              </ul>
            </div>

            <div className="mt-6 rounded-xl border border-slate-200 bg-slate-50 p-4">
              <p className="text-[10px] font-bold tracking-wider text-slate-500 uppercase">
                Platform Mapping
              </p>
              <p className="mt-1 text-xs font-semibold text-slate-900">{active.platformMapping}</p>
              <p className="mt-2 text-[11px] leading-relaxed text-slate-600">{active.scopeNote}</p>
            </div>
          </div>

          <div className="mt-6 flex flex-wrap items-center justify-between gap-3 border-t border-slate-200 pt-5">
            <Link
              to={active.routeTo}
              className="inline-flex items-center gap-1.5 text-xs font-semibold text-emerald-700 hover:text-emerald-800"
            >
              {active.routeLabel} <ArrowRight className="h-3.5 w-3.5" />
            </Link>
            <Link
              to="/assurance"
              className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-700 hover:text-slate-950"
            >
              <ShieldCheck className="h-3.5 w-3.5 text-blue-600" /> Inspect Trust &amp; Controls
            </Link>
          </div>
        </div>
      </div>
    </section>
  );
}
