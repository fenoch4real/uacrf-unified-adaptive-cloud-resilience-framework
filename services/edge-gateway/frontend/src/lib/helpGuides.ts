export interface PageGuide {
  path: string;
  category: 'Operations' | 'Topology & AI' | 'Control & Recovery' | 'Audit & Governance' | 'Setup & Admin';
  title: string;
  meaning: string;
  steps: string[];
  nextAction: string;
  nextTo: string;
  nextLabel: string;
}

export interface GuidedRecipe {
  id: string;
  badge: string;
  tone: 'emerald' | 'cobalt' | 'amber';
  title: string;
  outcome: string;
  steps: Array<{
    instruction: string;
    to: string;
    cta: string;
  }>;
}

export const CORE_FIVE_STEPS: Array<{ s: string; to: string; d: string }> = [
  {
    s: '1. Setup & Clouds',
    to: '/setup',
    d: 'Connect a read-only cloud account or load a Terraform lab via Chaos Sandbox (:8490).',
  },
  {
    s: '2. Services & Journeys',
    to: '/journeys',
    d: 'Register services and bind them to ordered steps in revenue-impacting Customer Journeys.',
  },
  {
    s: '3. Dependency Map & Checks',
    to: '/dependencies',
    d: 'Inspect services, AIModel agents (USES_MODEL), and hidden shared KMS/IdP/DNS SPOFs in one graph.',
  },
  {
    s: '4. Live Health & Approvals',
    to: '/control',
    d: 'Monitor zero-assumption telemetry (UNKNOWN when blind) and enforce two-person OPA approvals.',
  },
  {
    s: '5. Safe Recovery & Proof',
    to: '/recover',
    d: 'Run DRY_RUN_SIMULATED or HITL confirm-manual workflows with 8-layer undo and OSCAL proof.',
  },
];

export const PAGE_GUIDES: Record<string, PageGuide> = {
  '/': {
    path: '/',
    category: 'Operations',
    title: 'Overview — Multi-Cloud Resilience & Safety Posture',
    meaning:
      'Shows live cloud feed coverage, AI agent & fallback proofs, shared-fate SPOF blockers, critical journeys, and the live Interactive Closed-Loop Architecture Map.',
    steps: [
      'Check the Step 1–5 banner at the top to spot missing feeds, unmapped services, or pending approvals.',
      'Click any stage or sector card in the Closed-Loop Architecture Map to inspect live backend signals and route directly into it.',
      'Notice Amber badges mean attention/pending or SPOFs; Slate means awaiting live data rather than faking green.',
    ],
    nextAction: 'Follow Steps 1–5 across the top strip, or open Setup Wizard if starting a new environment.',
    nextTo: '/setup',
    nextLabel: 'Open Setup Wizard →',
  },
  '/help': {
    path: '/help',
    category: 'Setup & Admin',
    title: 'Guided Help & Operator Playbook',
    meaning:
      'Central interactive handbook with goal-based step-by-step walkthroughs, screen directory for all 32 portal routes, Overview pill legend, and plain-English glossary.',
    steps: [
      'Pick a task recipe matching your goal (Onboarding, Failover SPOF Audit, Control & 2-Person Review, or Audit Evidence).',
      'Use the search bar to find instructions for any screen, badge, or regulatory control.',
      'Click any direct route button inside a step to jump straight to that screen.',
    ],
    nextAction: 'Jump to Overview or launch the Setup Wizard to onboard your workspace.',
    nextTo: '/',
    nextLabel: 'Return to Overview →',
  },
  '/setup': {
    path: '/setup',
    category: 'Setup & Admin',
    title: 'Setup & Onboarding — Connect Clouds or Open Sandbox',
    meaning:
      'Guided wizard for creating environments, choosing your critical sector ceiling, attaching read-only cloud feeds, registering core services/journeys, and launching Chaos Sandbox (:8490).',
    steps: [
      'Choose or create a Sandbox or Production environment in the topbar or Step 1 card.',
      'Select a Critical Sector template (Financial, Healthcare, Government, Telecom, Energy, or Enterprise) to bind autonomy bounds.',
      'Connect a real read-only AWS/GCP/Azure/OCI feed OR open Chaos Sandbox (:8490) in nonprod to project a 19-node lab.',
    ],
    nextAction: 'Verify discovered feeds under Cloud Feeds & Telemetry or inspect the Dependency Map.',
    nextTo: '/dependencies',
    nextLabel: 'Inspect Dependency Map →',
  },
  '/settings/connections': {
    path: '/settings/connections',
    category: 'Setup & Admin',
    title: 'Cloud Feeds & Telemetry — Read-Only Ingestion',
    meaning:
      'Manages AWS, GCP, Azure, OCI, OpenTelemetry, Prometheus/PromQL, and Datadog read-only collectors, 1-click IaC templates, and Verify IAM Boundary checks.',
    steps: [
      'Copy a read-only Terraform/CloudFormation/Bicep pack or bind existing OIDC/WIF/IAM roles.',
      'Run Verify IAM Boundary to prove observation credentials cannot mutate production workloads.',
      'Toggle streaming or poll inventory and filter the 25-row live telemetry feed by provider/source (AWS, GCP, OCI, AZURE, PROMETHEUS, DATADOG, PAGERDUTY, TRAVERSAL).',
    ],
    nextAction: 'Promote newly discovered cloud workloads and bind them onto Customer Journeys.',
    nextTo: '/services',
    nextLabel: 'Open Services & Compute →',
  },
  '/services': {
    path: '/services',
    category: 'Topology & AI',
    title: 'Services & Compute — Workload Catalog & Promotion Inbox',
    meaning:
      'Lists registered microservices and databases alongside discovered cloud candidates waiting in the Promotion Inbox before entering protected journeys.',
    steps: [
      'Review discovered workloads in the Promotion Inbox and confirm owners + service criticality.',
      'Attach every critical service to a Customer Journey step so outages reflect business impact.',
      'Keep non-critical utilities clearly separated from Tier-0 customer journeys.',
    ],
    nextAction: 'Group promoted services under Customer Journeys to set business downtime tolerances.',
    nextTo: '/journeys',
    nextLabel: 'Open Customer Journeys →',
  },
  '/compute': {
    path: '/compute',
    category: 'Topology & AI',
    title: 'Compute Placements & Provider Aliases',
    meaning:
      'Maps internal canonical service identities to cloud-native runtime placements (EKS, GKE, AKS, OKE, ECS) and provider ARNs/OCIDs/ARM IDs.',
    steps: [
      'Verify each service maps cleanly to its active regions, clusters, and zones.',
      'Confirm multi-cloud provider resource aliases resolve without ALIAS_CONFLICT warnings.',
    ],
    nextAction: 'Review the multi-layer Dependency Map to confirm compute failover spans separate zones/regions.',
    nextTo: '/dependencies',
    nextLabel: 'Open Dependency Map →',
  },
  '/journeys': {
    path: '/journeys',
    category: 'Topology & AI',
    title: 'Customer Journeys — Business Flows & Impact Approval',
    meaning:
      'Connects cloud services and AI agents to ordered business journey steps (e.g., Card Checkout) with two-person-approved revenue and regulatory impact tolerances.',
    steps: [
      'Open or create a Customer Journey and order its critical runtime steps.',
      'Link participating Services and AI Agents to each step.',
      'Submit and dual-approve the Business Impact Profile (with a second actor) so exposure rollups activate.',
    ],
    nextAction: 'Inspect the Dependency Map next to check whether primary and backup regions share hidden infrastructure.',
    nextTo: '/dependencies',
    nextLabel: 'Open Dependency Map →',
  },
  '/journeys/:journeyId': {
    path: '/journeys/:journeyId',
    category: 'Topology & AI',
    title: 'Journey Detail — Step Ordering & Capability Binding',
    meaning:
      'Inspects one Customer Journey’s ordered steps, bound services/AI agents, business impact sign-off state, and combined failover posture.',
    steps: [
      'Reorder steps or attach missing Services / AI Agents directly onto steps.',
      'Verify P5 path independence and Business Impact approval show verified status.',
    ],
    nextAction: 'Run a Failure Risk Assessment for this Customer Journey under Assess.',
    nextTo: '/assess',
    nextLabel: 'Run Failure Risk Check →',
  },
  '/dependencies': {
    path: '/dependencies',
    category: 'Topology & AI',
    title: 'Dependency Map — Unified Topology & Shared SPOF Finder',
    meaning:
      'Visualizes apps, databases, AIModel nodes (USES_MODEL edges), and shared infrastructure in the Neo4j 58-label/55-relationship graph with automatic SPOF highlighting.',
    steps: [
      'Use Fit View / focus filters to trace primary vs. fallback paths across all 9 fault domains.',
      'Look for Amber SHARED/SPOF boxes where both regions depend on the same KMS key, IdP, DNS zone, or DB.',
      'Confirm uncertain or inferred edges before relying on them in P5 failover certification.',
    ],
    nextAction: 'Run a P1/P5 Failure Risk Check to generate signed evidence of failover independence.',
    nextTo: '/assess',
    nextLabel: 'Run Failure Risk Check →',
  },
  '/resources': {
    path: '/resources',
    category: 'Topology & AI',
    title: 'Shared Cloud Locks (KMS, IdP, DNS & Storage)',
    meaning:
      'Inventories cross-region shared-fate resources so architects can break hidden KMS, identity provider, DNS, or storage bottlenecks before an outage.',
    steps: [
      'Filter shared resources linked to more than one primary/backup path.',
      'Prioritize multi-region KMS key isolation, redundant IdP issuers, and independent DNS control planes.',
    ],
    nextAction: 'Re-run P5 Path Certification in Failure Risk Checks after removing shared locks.',
    nextTo: '/assess',
    nextLabel: 'Open Failure Risk Checks →',
  },
  '/agents': {
    path: '/agents',
    category: 'Topology & AI',
    title: 'AI Agents & Workloads — Multi-Cloud AI Registry',
    meaning:
      'Registers AI workloads across AWS Bedrock/SageMaker, GCP Vertex AI, Azure OpenAI, and OCI GenAI with scoped autonomy bounds and prompt/tool contracts.',
    steps: [
      'Register each customer-facing AI agent using a valid non-human UUID principal ID (or click New UUID to generate one).',
      'Link critical AI agents into Customer Journeys alongside deterministic fallback rules.',
    ],
    nextAction: 'Open AI Model Dependencies to verify empirical endpoint and fallback qualification.',
    nextTo: '/ai-dependencies',
    nextLabel: 'Check AI Model Dependencies →',
  },
  '/ai-dependencies': {
    path: '/ai-dependencies',
    category: 'Topology & AI',
    title: 'AI Model Dependencies — Empirical Endpoint & Fallback Proof',
    meaning:
      'Audits whether each AIModel dependency has an empirically QUALIFIED model endpoint and deterministic fallback rule rather than relying on static docs.',
    steps: [
      'Inspect endpoint and fallback qualification aspects (QUALIFIED vs. UNQUALIFIED) per AI agent.',
      'Resolve any unverified fallback rule before granting elevated autonomy to an AI-backed journey.',
    ],
    nextAction: 'Review ML Safety Forecasts to verify drift monitoring and SHADOW mode protections.',
    nextTo: '/models',
    nextLabel: 'Open ML Safety Forecasts →',
  },
  '/models': {
    path: '/models',
    category: 'Audit & Governance',
    title: 'ML Safety Forecasts — Model Cards & Drift Auto-Demotion',
    meaning:
      'Governs Model Cards and optional Keras 3 + Ray risk estimators (ml-trainer). Models stay advisory (SHADOW) and auto-demote if drift exceeds 0.15.',
    steps: [
      'Check calibration and drift windows for every registered Model Card.',
      'Keep dual toggles locked in SHADOW unless datasets are live and drift remains below threshold.',
    ],
    nextAction: 'Open AI Triage & Advice to test Critic dissent and prompt firewalls.',
    nextTo: '/advisory',
    nextLabel: 'Open AI Triage & Advice →',
  },
  '/advisory': {
    path: '/advisory',
    category: 'Control & Recovery',
    title: 'AI Triage & Advice — Critic Dissent & Prompt Firewall',
    meaning:
      'Runs the bounded 3-role AI pipeline (Evidence Reader -> Recovery Planner -> Adversarial Critic) where blocking Critic dissent is never outvoted (P7).',
    steps: [
      'Trigger a coordinated triage briefing on an active degraded service.',
      'Inspect Critic objections and causal citations preserved prominently at the top.',
      'Notice advisory outputs recommend options only; they never bypass OPA or Human Custody.',
    ],
    nextAction: 'Move to Live Health & Approvals to authorize bounded remediation safely.',
    nextTo: '/control',
    nextLabel: 'Open Live Health & Alerts →',
  },
  '/advisory/setup': {
    path: '/advisory/setup',
    category: 'Control & Recovery',
    title: 'AI Advisory Provider Setup & Kill Switch',
    meaning:
      'Configures advisory LLM provider bindings (Deterministic, OpenAI, Bedrock, Azure OpenAI, Vertex AI, OCI GenAI), call budgets, and the instant AI Kill Switch.',
    steps: [
      'Set token/cost caps and select a supported LLM provider or Deterministic safe mode.',
      'Verify the AI Kill Switch halts outbound agent calls immediately without disrupting deterministic Core rules.',
    ],
    nextAction: 'Return to AI Triage & Advice to verify bounded runs.',
    nextTo: '/advisory',
    nextLabel: 'Open AI Triage & Advice →',
  },
  '/orchestration': {
    path: '/orchestration',
    category: 'Control & Recovery',
    title: 'Multi-Agent Orchestration Ledger',
    meaning:
      'Displays historical S09 multi-agent coordination runs, token usage, checkpoint deadlines, and P7 Critic arbitration records.',
    steps: [
      'Verify token/budget ceilings strictly decrease across resumed checkpoints.',
      'Audit whether blocking Critic warnings stopped unsafe AI suggestions.',
    ],
    nextAction: 'Review ML Safety Forecasts or open Live Health & Alerts.',
    nextTo: '/control',
    nextLabel: 'Open Live Health & Alerts →',
  },
  '/evidence': {
    path: '/evidence',
    category: 'Audit & Governance',
    title: 'Tamper-Proof Evidence Vault (WORM & P4)',
    meaning:
      'Lists WORM-locked evidence packages (VERIFIED, PROVISIONAL, REJECTED), completeness counts, canonical SHA-256 digests, and bundle verification exports.',
    steps: [
      'Inspect incoming package completeness (available/total items), digest, and qualification stamp.',
      'Enter any worm:// object key into Verify WORM Object Key (Verify WORM Blob) or inspect signed S3 Object Lock evidence details.',
    ],
    nextAction: 'Use qualified evidence packages inside Failure Risk Checks & External Audit Rooms.',
    nextTo: '/assess',
    nextLabel: 'Open Failure Risk Checks →',
  },
  '/evidence/quality': {
    path: '/evidence/quality',
    category: 'Audit & Governance',
    title: 'Evidence Quality Gates & Freshness Auditing',
    meaning:
      'Focuses on telemetry freshness, canonical asset binding, and reasons why stale or unverified signals were quarantined (PROVISIONAL / REJECTED).',
    steps: [
      'Inspect rejected/provisional payloads to pinpoint disconnected asset IDs or expired collector heartbeats.',
      'Fix collector sync in Cloud Feeds rather than overriding quality gates.',
    ],
    nextAction: 'Check Cloud Feeds & Telemetry to restore live ingestion.',
    nextTo: '/settings/connections',
    nextLabel: 'Open Cloud Feeds →',
  },
  '/assess': {
    path: '/assess',
    category: 'Audit & Governance',
    title: 'Failure Risk Checks (P1 & P5) — Path Independence Audit',
    meaning:
      'Creates and inspects P1/P5 readiness assessments certifying failover independence across 9 domains (turning Stage 02 from 1 Assessment into Certified or SPOF Blocked).',
    steps: [
      'Select a Customer Journey and run a resilience assessment against the current Neo4j graph revision.',
      'Open Review & Seal on a report to record independent two-person reviews and mint an RS256 DecisionEnvelope.',
      'Run replay verification anytime to prove historical decisions were never altered.',
    ],
    nextAction: 'Open Live Health & Alerts to tie verified risk rules into runtime OPA custody.',
    nextTo: '/control',
    nextLabel: 'Open Live Health & Alerts →',
  },
  '/assess/:assessmentId/report': {
    path: '/assess/:assessmentId/report',
    category: 'Audit & Governance',
    title: 'Assessment Dossier — Two-Person Review & P1 Sealing',
    meaning:
      'Displays one P1/P5 readiness dossier with Technical & Independent reviewer sign-offs, shared-fate witness paths, and RS256 JWS envelope sealing.',
    steps: [
      'Approve Technical Review with the owner/architect actor.',
      'Switch to an independent reviewer (two-person rule blocks self-review with 403) to seal the RS256 DecisionEnvelope.',
    ],
    nextAction: 'Publish sealed evidence into an External Audit Room under Assurance.',
    nextTo: '/assurance',
    nextLabel: 'Open External Audit Rooms →',
  },
  '/control': {
    path: '/control',
    category: 'Control & Recovery',
    title: 'Live Health & Alerts — Zero-Assumption Rule Evaluation',
    meaning:
      'Displays Fleet Heatmap risk posture (NORMAL, GUARDED, ELEVATED, CRITICAL, or UNKNOWN under GOV-TEL-001) and proposes OPA-gated recovery options.',
    steps: [
      'Click any Fleet Heatmap tile or Focus on a service row to pre-fill live SLI metrics, freshness age, and Section 8 rule breakdown pills.',
      'Submit an SLI evaluation cleanly, or preview incoming SLO imports via SLO Objective Import Conflict Preview (Keep Stricter / Accept Imported).',
      'Use Propose Bounded Recovery below the evaluator to queue an OPA-checked fix into Approval Inbox.',
    ],
    nextAction: 'Open the Approval Inbox to review pending recovery proposals with a second operator.',
    nextTo: '/control/approvals',
    nextLabel: 'Open Approval Inbox →',
  },
  '/control/approvals': {
    path: '/control/approvals',
    category: 'Control & Recovery',
    title: 'Approval Inbox (2-Person Custody & P2/P3 Gates)',
    meaning:
      'Queues recovery proposals for independent peer sign-off (403 SELF_APPROVAL_FORBIDDEN), verifies blast radius has not widened (409 WIDENING), and mints single-use RS256 tokens.',
    steps: [
      'Verify an independent peer (not the proposer) reviews impact scope and OPA policy verdict.',
      'Use the top-right actor switcher before clicking Approve -> Mint JWS Auth, or submit Controlled Break-Glass Escalation with verified step-up MFA (<= 120m TTL).',
      'Proceed to Safe Recovery Console to execute HITL simulation or gated recovery.',
    ],
    nextAction: 'Open Safe Recovery Console to run or confirm the authorized recovery workflow.',
    nextTo: '/recover',
    nextLabel: 'Open Safe Recovery Console →',
  },
  '/recover': {
    path: '/recover',
    category: 'Control & Recovery',
    title: 'Safe Recovery Console — HITL Simulation & 8-Layer Undo',
    meaning:
      'Runs approved fixes safely in Human-in-the-Loop DRY_RUN_SIMULATED mode by default, verifies all 8 stack layers (P6), supports confirm-manual, and provides the Global Kill Switch.',
    steps: [
      'Inspect pending HITL proposals (PROPOSED_AWAITING_HUMAN), enriched summary/route/blast details, and single-use nonce custody.',
      'Apply changes in your cloud or run simulation, verify the live S05 health banner beside the action button, then click Confirm & Verify (EXECUTED_AND_VERIFIED).',
      'Test the Tenant Kill Switch anytime to block recovery dispatch in milliseconds.',
    ],
    nextAction: 'Record lessons learned in Post-Incident Lessons to close the adaptive governance loop.',
    nextTo: '/knowledge',
    nextLabel: 'Open Post-Incident Lessons →',
  },
  '/knowledge': {
    path: '/knowledge',
    category: 'Audit & Governance',
    title: 'Post-Incident Lessons & Dual-Approved Learn -> Adapt',
    meaning:
      'Closes post-incident learning items (blocked with 409 VERIFICATION_REQUIRED until SHA-256 verification digests exist) and governs dual-approved threshold/runbook updates.',
    steps: [
      'Propose POLICY_THRESHOLD, RUNBOOK, or FAULT_DRILL adaptations and route to a peer reviewer for approval.',
      'Submit runbooks or attach SHA-256 verification digests to close open learning items cleanly.',
    ],
    nextAction: 'Inspect Chaos Drills History or open External Audit Rooms to share compliance proof.',
    nextTo: '/assurance',
    nextLabel: 'Open External Audit Rooms →',
  },
  '/experiments': {
    path: '/experiments',
    category: 'Control & Recovery',
    title: 'Chaos Drills & Live 12-Surface Telemetry Sandbox (:8490)',
    meaning:
      'Tracks nonproduction chaos experiments (S13), active blast-radius abort guardrails, and launches Chaos Workbench (:8490) for Terraform topology labs and live multi-surface telemetry simulation.',
    steps: [
      'Click Open Chaos Sandbox (:8490) in Nonproduction Lab (Production workspaces enforce NONPROD_ONLY_GUARD).',
      'Pick a Terraform preset or Custom SPOF Builder, then toggle Live Telemetry Stream to emit realistic waveforms across AWS, GCP, Azure, OCI, Inventory, Correlation, OTel OTLP, Prometheus, Datadog, PagerDuty v3, Traversal AI-SRE, and S05 Control.',
      'Inject operational fault drills (Telemetry Blackout preserves active topology and tests UNKNOWN staleness, OPA Gate Outage tests fail-closed, Drift > 0.15 tests SHADOW demotion) and verify ABORTED_BY_GUARDRAIL halts.',
    ],
    nextAction: 'Inspect ingested observations in Cloud Feeds or close lessons in Post-Incident Lessons.',
    nextTo: '/knowledge',
    nextLabel: 'Open Post-Incident Lessons →',
  },
  '/assurance': {
    path: '/assurance',
    category: 'Audit & Governance',
    title: 'External Audit Rooms & 13-Framework OSCAL Exports',
    meaning:
      'Generates live 13-framework / 15-control crosswalks, exports OSCAL 1.1.2 System Security Plans, and creates expiring watermarked read-only Assurance Rooms.',
    steps: [
      'Pick target regulatory frameworks (SOC 2, DORA, HIPAA, ISO 27001/42001, PCI DSS, FedRAMP, NIS2).',
      'Create a time-bound watermarked Assurance Room link for external auditors with zero DB access risk.',
      'Export machine-readable OSCAL 1.1.2 JSON directly from the Assurance console.',
    ],
    nextAction: 'Review Team Roles & Audit Trail or Commercial Plans in Settings.',
    nextTo: '/settings/access',
    nextLabel: 'Manage Team & Auditor Access →',
  },
  '/settings/webhooks': {
    path: '/settings/webhooks',
    category: 'Setup & Admin',
    title: 'CI Gate, Webhooks & On-Call Chaos Freezes',
    meaning:
      'Manages HMAC-SHA256 CloudEvents webhooks (Slack, Teams, PagerDuty, Jira, SIEM), Shift-Left CI/CD SPOF Gate rules (uacrf-ci-gate.sh), and incident freeze windows.',
    steps: [
      'Register SSRF-guarded HTTPS webhook destinations (SLACK_BLOCKS, TEAMS_CARD, PAGERDUTY_V2, CLOUDEVENTS, JIRA_ISSUE, SERVICENOW_INCIDENT) and run Test or Pause/Enable controls.',
      'Verify PagerDuty / on-call incident freeze windows automatically halt chaos drills during live incidents.',
    ],
    nextAction: 'Review Cloud Feeds & Telemetry or Team Roles & Audit Trail.',
    nextTo: '/settings/connections',
    nextLabel: 'Open Cloud Feeds →',
  },
  '/settings/access': {
    path: '/settings/access',
    category: 'Setup & Admin',
    title: 'Team Access, Invites & Two-Person Role Grants',
    meaning:
      'Admits principals, issues time-limited teammate/auditor invite links, and enforces independent two-person approval for privileged role grants.',
    steps: [
      'Invite operators or read-only external auditors cleanly via revocable workspace invites.',
      'Use an independent second approver to activate admin or recovery-approver grants.',
    ],
    nextAction: 'Review Admin Suite or Plans & Billing next.',
    nextTo: '/settings/admin-suite',
    nextLabel: 'Open Admin Suite →',
  },
  '/settings/roles': {
    path: '/settings/roles',
    category: 'Setup & Admin',
    title: 'Role Matrix & Separation-of-Duties Grants',
    meaning:
      'Displays active RBAC memberships across roles (ORG_ADMIN, PLATFORM_ADMIN, OWNER, APPROVER, SRE, AUDITOR) and grant decisions.',
    steps: [
      'Audit which principals hold APPROVER vs. SRE permissions to maintain clean separation of duties.',
      'Confirm at least two active admins exist before revoking privileged grants.',
    ],
    nextAction: 'Check Authorization Audit or Team Access.',
    nextTo: '/settings/audit',
    nextLabel: 'Open Authorization Audit →',
  },
  '/settings/audit': {
    path: '/settings/audit',
    category: 'Setup & Admin',
    title: 'Authorization Audit & Principal History',
    meaning:
      'Tracks immutable role grant decisions, invite issuance/revocations, and principal admission records.',
    steps: [
      'Inspect reviewer vs. proposer identities across historical role elevation decisions.',
      'Include identity audit logs inside SOC 2 / DORA compliance packets.',
    ],
    nextAction: 'Export compliance evidence from External Audit Rooms.',
    nextTo: '/assurance',
    nextLabel: 'Open External Audit Rooms →',
  },
  '/settings/billing': {
    path: '/settings/billing',
    category: 'Setup & Admin',
    title: 'Plans, Billing, Metering & Stripe Checkout',
    meaning:
      'Displays commercial SKUs, live S14 usage metering (MTR-SVC, MTR-AGT, MTR-ASS, MTR-ARM, etc.), SHA-256 itemized invoices, and Stripe Checkout.',
    steps: [
      'Inspect active metered usage generated automatically from registered assets, journeys, and assurance rooms.',
      'Run Sandbox Stripe Checkout tests or configure isolated billing gateway secrets cleanly.',
    ],
    nextAction: 'Open Admin Suite to manage sector profiles and commercial engagement milestones.',
    nextTo: '/settings/admin-suite',
    nextLabel: 'Open Admin Suite →',
  },
  '/settings/admin-suite': {
    path: '/settings/admin-suite',
    category: 'Setup & Admin',
    title: 'Admin Suite — Sector Profiles, Commercial Lifecycle & FinOps',
    meaning:
      'Binds one of 6 NJBEI 2026 Critical Sector templates (maxAutonomyLevel & dual-approval guardrails), tracks 6-role onboarding RACI, and oversees FinOps budgets & OSCAL SSP exports.',
    steps: [
      'Bind your tenant Sector Profile (FINANCIAL_SERVICES, HEALTHCARE, etc.) at the top of Admin Suite to clamp autonomy limits.',
      'Verify Overview’s Sector Map updates from DEFAULT · L3 to ACTIVE for your bound profile.',
    ],
    nextAction: 'Return to Overview to see your active Sector Profile reflected across the Closed-Loop Map.',
    nextTo: '/',
    nextLabel: 'Return to Overview →',
  },
};

export function getPageGuide(pathname: string): PageGuide {
  if (PAGE_GUIDES[pathname]) {
    return PAGE_GUIDES[pathname];
  }
  if (pathname.startsWith('/journeys/')) {
    return PAGE_GUIDES['/journeys/:journeyId'];
  }
  if (pathname.startsWith('/assess/') && pathname.endsWith('/report')) {
    return PAGE_GUIDES['/assess/:assessmentId/report'];
  }
  return PAGE_GUIDES['/'];
}

export const GUIDED_RECIPES: GuidedRecipe[] = [
  {
    id: 'onboard',
    badge: 'Start Here · 5 Mins',
    tone: 'emerald',
    title: 'Onboard a Cloud Estate & Customer Journey',
    outcome: 'Live feeds connected, services mapped to a business workflow, and sector autonomy clamped.',
    steps: [
      { instruction: 'Create or select your environment and bind a Sector Profile.', to: '/setup', cta: 'Open Setup Wizard' },
      { instruction: 'Connect read-only cloud/OTel feeds and run Verify IAM Boundary.', to: '/settings/connections', cta: 'Open Cloud Feeds' },
      { instruction: 'Promote discovered services and bind them to an ordered Customer Journey.', to: '/journeys', cta: 'Map Customer Journeys' },
    ],
  },
  {
    id: 'spof-assess',
    badge: 'SKU-ASSESS · Diagnostic',
    tone: 'cobalt',
    title: 'Expose Shared Cloud SPOFs & Seal a P1 Readiness Dossier',
    outcome: 'Turns Stage 02 from 1 Assessment into Certified (green) or flags hidden KMS/IdP/DNS traps.',
    steps: [
      { instruction: 'Inspect primary vs. fallback topology edges and shared SPOF nodes.', to: '/dependencies', cta: 'Inspect Dependency Map' },
      { instruction: 'Run a P1/P5 Failure Risk Assessment on your flagship journey.', to: '/assess', cta: 'Run Risk Check' },
      { instruction: 'Record Technical + Independent peer review to seal the RS256 DecisionEnvelope.', to: '/assess', cta: 'Review & Seal Report' },
    ],
  },
  {
    id: 'ai-safety',
    badge: 'P7 & AI Governance',
    tone: 'cobalt',
    title: 'Qualify AI Agents & Verify Critic Dissent Protection',
    outcome: 'Multi-cloud AI agents mapped with empirical fallbacks and SHADOW drift auto-demotion.',
    steps: [
      { instruction: 'Register multi-cloud AI workloads (Bedrock, Vertex, Azure OpenAI, OCI GenAI).', to: '/agents', cta: 'Open AI Agents' },
      { instruction: 'Verify empirical endpoint & fallback qualification (QUALIFIED).', to: '/ai-dependencies', cta: 'Check AI Dependencies' },
      { instruction: 'Inspect SHADOW model drift guards and test P7 Critic dissent triage.', to: '/advisory', cta: 'Open AI Triage' },
    ],
  },
  {
    id: 'hitl-recover',
    badge: 'P2 / P3 / P6 Custody',
    tone: 'amber',
    title: 'Handle a Live Alert Through 2-Person Approval & Safe Recovery',
    outcome: 'No self-approvals, blast radius checked at dispatch (409 guard), and HITL/8-layer verification.',
    steps: [
      { instruction: 'Focus on the degraded service and generate a bounded recovery proposal.', to: '/control', cta: 'Open Live Health' },
      { instruction: 'Switch to a second authorized user to peer-approve and mint a single-use P3 token.', to: '/control/approvals', cta: 'Open Approval Inbox' },
      { instruction: 'Verify simulation or confirm manual execution with live 8-layer checks.', to: '/recover', cta: 'Open Recovery Console' },
    ],
  },
  {
    id: 'chaos-telemetry',
    badge: 'Chaos Workbench :8490',
    tone: 'cobalt',
    title: 'Simulate Live Telemetry & Stress-Test Any Configured Sandbox',
    outcome: '12 UACRF telemetry, OTel, Prometheus, Datadog, PagerDuty, Traversal, and S05 streams verified safely.',
    steps: [
      { instruction: 'Open Chaos Sandbox (:8490) from Chaos Experiments or Setup Wizard (nonprod only) and load Terraform 4-Cloud Complex Lab or keep your custom topology.', to: '/experiments', cta: 'Open Chaos Experiments' },
      { instruction: 'Toggle Live Telemetry Stream ON in :8490 (use Brownout, Flash Surge, or AI Drift waveforms) and verify live observations arrive cleanly.', to: '/settings/connections', cta: 'Inspect Telemetry Feed' },
      { instruction: 'Trigger Telemetry Blackout, OPA Gate Outage, or Probe Failure in :8490 and verify UNKNOWN, fail-closed, and 8-layer verdicts in Live Health.', to: '/control', cta: 'Inspect Live Control' },
    ],
  },
  {
    id: 'audit-worm',
    badge: 'OSCAL 1.1.2 & SOC 2',
    tone: 'emerald',
    title: 'Close Post-Incident Lessons & Share Watermarked Auditor Proof',
    outcome: 'Auditors receive cryptographic OSCAL/WORM bundles with zero production DB credentials.',
    steps: [
      { instruction: 'Confirm incoming evidence batches seal cleanly as VERIFIED.', to: '/evidence', cta: 'Open Evidence Vault' },
      { instruction: 'Attach SHA-256 verification digests to close incident learning items.', to: '/knowledge', cta: 'Close Learning Items' },
      { instruction: 'Create a time-bound watermarked Assurance Room and export OSCAL 1.1.2.', to: '/assurance', cta: 'Open Audit Rooms' },
    ],
  },
];

export const LANDSCAPE_PILL_LEGEND: Array<{
  badge: string;
  tone: 'emerald' | 'amber' | 'cobalt' | 'slate';
  stage: string;
  meaning: string;
}> = [
  {
    badge: '1 Assessment',
    tone: 'slate',
    stage: '02 · Resilience Intelligence',
    meaning: 'A P1/P5 readiness assessment exists, but 0 failover paths are certified yet. Run path proof in /dependencies or /assess to move to Certified or SPOF Blocked.',
  },
  {
    badge: 'Certified / SPOF Blocked',
    tone: 'emerald',
    stage: '02 · Resilience Intelligence',
    meaning: 'Path independence proof ran across all 9 domains: Certified (green) confirms independent paths; SPOF Blocked (amber) pinpoints shared KMS/IdP/DNS locks.',
  },
  {
    badge: 'UNKNOWN (GOV-TEL-001)',
    tone: 'slate',
    stage: '03 · Adaptive Decision-Making',
    meaning: 'Fresh telemetry has not arrived (or expired > 5 min). UACRF stays UNKNOWN rather than faking green.',
  },
  {
    badge: 'OPA Enforced / Pending',
    tone: 'emerald',
    stage: '04 · Policy & Approval Gate',
    meaning: 'Live OPA Rego policy guard is reachable (emerald), proposals are queued for 2-person review (amber), or OPA failed closed (OPA Unreachable).',
  },
  {
    badge: 'HUMAN_CONFIRMED_VERIFIED',
    tone: 'emerald',
    stage: '05 · Resilience Orchestration',
    meaning: 'Operator verified HITL recovery against live S05 telemetry (emerald); DRY_RUN_SIMULATED or PROPOSED_AWAITING_HUMAN shows amber awaiting completion.',
  },
  {
    badge: 'DEFAULT · L3 / ACTIVE · L2',
    tone: 'cobalt',
    stage: 'Governance & 6 Sectors',
    meaning: 'Blue DEFAULT reflects fallback enterprise cap until you bind a specific sector in Setup or Admin Suite (which turns ACTIVE green).',
  },
];

export const PLAIN_TERMS_GLOSSARY: Array<{ term: string; desc: string }> = [
  {
    term: 'UNKNOWN (Amber / Slate)',
    desc: 'Metrics are missing or older than 5 minutes. UACRF refuses to guess green or trigger blind actions (GOV-TEL-001).',
  },
  {
    term: 'Two-Person Approval (403 / 409)',
    desc: 'The person proposing a fix cannot approve it themselves (403 SELF_APPROVAL_FORBIDDEN), and widened blast radius revokes stale sign-off (409 WIDENING).',
  },
  {
    term: 'DRY_RUN_SIMULATED & HITL',
    desc: 'Default safe recovery mode. UACRF prepares scope-locked steps without mutating live clouds unless explicitly verified or opt-in write roles exist.',
  },
  {
    term: 'Shared-Fate SPOF (P5)',
    desc: 'A hidden shared dependency (one KMS key, IdP, DNS zone, or DB) that would crash primary and backup regions together.',
  },
  {
    term: 'AIModel & USES_MODEL',
    desc: 'Normalized AI agent entities inside the Neo4j Dependency Map linking cloud AI endpoints alongside verified fallback rules.',
  },
  {
    term: 'SHADOW Model Card',
    desc: 'Advisory-only ML safety card tracking drift and deterministic fallbacks; auto-demotes if drift > 0.15 and never overrides OPA.',
  },
  {
    term: 'WORM Object Lock & OSCAL 1.1.2',
    desc: 'Write-Once-Read-Many SHA-256 evidence storage and machine-readable federal/enterprise audit exports.',
  },
  {
    term: 'Live Telemetry Simulator (12 Surfaces)',
    desc: 'Chaos Workbench (:8490) nonprod streamer that emits realistic waveform data into your configured sandbox across AWS, GCP, Azure, OCI, Inventory, Correlation, OTel, Prometheus, Datadog, PagerDuty, Traversal, and S05 Control.',
  },
  {
    term: 'NONPROD_ONLY_GUARD (Chaos Isolation)',
    desc: 'Safety invariant blocking simulated chaos faults and telemetry streaming against any PRODUCTION or LIVE boundary workspace (HTTP 400).',
  },
];
