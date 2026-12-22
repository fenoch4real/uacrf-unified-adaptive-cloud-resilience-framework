import React, { useEffect, useMemo, useState } from 'react';
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom';
import * as Dialog from '@radix-ui/react-dialog';
import {
  Activity,
  Bot,
  Boxes,
  CheckSquare,
  ChevronRight,
  Cloud,
  Command,
  Compass,
  Cpu,
  CreditCard,
  FileCheck2,
  FlaskConical,
  GitBranch,
  HelpCircle,
  History,
  KeyRound,
  LayoutDashboard,
  Lock,
  Menu,
  Network,
  Play,
  RotateCcw,
  Search,
  ServerCog,
  Settings2,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  Users,
  Webhook,
  Workflow,
  X,
} from 'lucide-react';
import { BootstrapData, postContextActor, postContextEnvironment, purgeSandboxWorkspace } from '../lib/api';
import { ConfirmDialog, SlideOverDrawer } from './UiPrimitives';

interface NavItem {
  to: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  keywords?: string;
  essential?: boolean;
}

const NAV_SECTIONS: Array<{ title: string; items: NavItem[] }> = [
  {
    title: 'Everyday Operations',
    items: [
      { to: '/', label: 'Overview', icon: LayoutDashboard, keywords: 'home kpi status', essential: true },
      { to: '/control', label: 'Live Health & Alerts', icon: Activity, keywords: 'sli heatmap unknown control', essential: true },
      { to: '/control/approvals', label: 'Approval Inbox (2-Person)', icon: CheckSquare, keywords: 'two-person opa 409 pending', essential: true },
      { to: '/recover', label: 'Safe Recovery Console', icon: RotateCcw, keywords: 'temporal hitl dry run kill switch', essential: true },
      { to: '/assess', label: 'Failure Risk Checks', icon: FileCheck2, keywords: 'envelope rs256 counter assessment', essential: true },
    ],
  },
  {
    title: 'Your Apps & Dependencies',
    items: [
      { to: '/journeys', label: 'Customer Journeys', icon: Compass, keywords: 'checkout steps business impact', essential: true },
      { to: '/services', label: 'Services & Compute', icon: ServerCog, keywords: 'promotion inbox compute placement', essential: true },
      { to: '/dependencies', label: 'Dependency Map', icon: Network, keywords: 'react flow neo4j spof graph', essential: true },
      { to: '/resources', label: 'Shared Cloud Locks (KMS/DNS)', icon: Boxes, keywords: 'kms idp dns p5 resources' },
      { to: '/evidence', label: 'Tamper-Proof Evidence Vault', icon: ShieldCheck, keywords: 'worm s3 quality' },
    ],
  },
  {
    title: 'AI, Testing & Audit',
    items: [
      { to: '/agents', label: 'AI Agents & Models', icon: Bot, keywords: 'ai dependencies' },
      { to: '/advisory', label: 'AI Triage & Advice', icon: Sparkles, keywords: 'triage runs advisory' },
      { to: '/knowledge', label: 'Post-Incident Lessons', icon: Workflow, keywords: 'knowledge adapt' },
      { to: '/models', label: 'ML Safety Forecasts', icon: Cpu, keywords: 'model guard drift' },
      { to: '/experiments', label: 'Chaos Drills History', icon: FlaskConical, keywords: 'experiments' },
      { to: '/assurance', label: 'External Audit Rooms', icon: ShieldAlert, keywords: 'dora soc2 assurance' },
    ],
  },
  {
    title: 'Setup & Admin',
    items: [
      { to: '/setup', label: 'Setup & Onboarding', icon: ChevronRight, keywords: 'wizard environment purge', essential: true },
      { to: '/settings/connections', label: 'Cloud Feeds & Telemetry', icon: Cloud, keywords: 'prometheus datadog pagerduty iac', essential: true },
      { to: '/settings/webhooks', label: 'CI Gate & On-Call Alerts', icon: Webhook, keywords: 'terraform tfplan spof webhooks' },
      { to: '/settings/access', label: 'Team Roles & Audit Trail', icon: Users, keywords: 'invites roles matrix audit' },
      { to: '/settings/billing', label: 'Plans, Billing & OSCAL', icon: CreditCard, keywords: 'stripe oscal finops erp' },
    ],
  },
];

const ESSENTIAL_ROUTES = new Set(
  NAV_SECTIONS.flatMap((s) => s.items.filter((i) => i.essential).map((i) => i.to)),
);

const PAGE_GUIDES: Record<string, { title: string; meaning: string; nextAction: string; nextTo: string; nextLabel: string }> = {
  '/': {
    title: 'Overview — Multi-Cloud Resilience & Safety Posture',
    meaning: 'Summarizes normalized cloud feeds (AWS, GCP, Azure, OCI), AI agent & fallback proofs, P5 shared-fate SPOF blockers, business-impact-backed journeys, and UACRF’s enforced safety guarantees (Zero-Assumption UNKNOWN, Two-Person OPA, Shadow AI, and Reversible S11 Recovery).',
    nextAction: 'Follow Steps 1–5 across the top strip, or click Inspect Multi-Cloud + AI Dependency Map to examine blocked SPOFs.',
    nextTo: '/dependencies',
    nextLabel: 'Inspect Dependency Map →',
  },
  '/setup': {
    title: 'Setup & Onboarding — Connect Clouds or Open Sandbox',
    meaning: 'Choose between connecting a real read-only cloud account OR testing safely inside the separate Chaos Sandbox (:8490).',
    nextAction: 'If you are learning, launch Chaos Sandbox (:8490), click "Terraform 4-Cloud Complex Lab" (19 nodes across AWS, GCP, Azure, and OCI including normalized AI agents), then inspect Services, Dependency Map, and AI Agents.',
    nextTo: '/dependencies',
    nextLabel: 'Inspect Dependency Map →',
  },
  '/settings/connections': {
    title: 'Cloud Feeds & Telemetry — Where Data Enters UACRF',
    meaning: 'Displays every read-only cloud account (AWS, GCP, Azure, OCI) and metrics feed attached to this workspace.',
    nextAction: 'Once feeds are listed under Registered Connections, review discovered services in Services & Compute.',
    nextTo: '/services',
    nextLabel: 'Open Services & Compute →',
  },
  '/services': {
    title: 'Services & Compute — Your App Inventory',
    meaning: 'Lists every app, database, and cloud component found across your clouds. You can link each service to a Customer Journey like Checkout.',
    nextAction: 'Group your critical services under Customer Journeys so you know what business workflow breaks during an outage.',
    nextTo: '/journeys',
    nextLabel: 'Open Customer Journeys →',
  },
  '/journeys': {
    title: 'Customer Journeys — Business Flows That Matter Most',
    meaning: 'Maps technical services to real business journeys (like Card Checkout). Click any card to edit steps and set downtime cost tolerances.',
    nextAction: 'Check the Dependency Map next to see if multiple regions secretly share one database, DNS zone, or encryption key.',
    nextTo: '/dependencies',
    nextLabel: 'Open Dependency Map →',
  },
  '/dependencies': {
    title: 'Dependency Map — Spot Hidden Single Points of Failure',
    meaning: 'Visualizes conventional apps, databases, normalized AI agents (AIModel badges linked by USES_MODEL edges), and shared cloud infrastructure in one canvas. Amber "SHARED/SPOF" boxes warn when primary and backup paths share one point of failure.',
    nextAction: 'Check AI Agents & AI Model Dependencies to confirm fallback rules for every AIModel node, or run a Failure Risk Check to audit shared SPOFs.',
    nextTo: '/assess',
    nextLabel: 'Run Failure Risk Check →',
  },
  '/agents': {
    title: 'AI Agents & Workloads — Normalized Multi-Cloud AI Fleet',
    meaning: 'Registers autonomous AI agents normalized across AWS, GCP, Azure, and OCI with non-human runtime identities and links them to customer journeys. Structural call edges live in Dependency Map while safety proof lives in AI Model Dependencies.',
    nextAction: 'Switch to the AI Model Dependencies tab to confirm every AI workload has an observed runtime endpoint and a verified deterministic fallback rule.',
    nextTo: '/ai-dependencies',
    nextLabel: 'Check AI Model Dependencies →',
  },
  '/ai-dependencies': {
    title: 'AI Model Dependencies — Empirical Fallback & Endpoint Proof',
    meaning: 'Verifies whether each AI agent model endpoint and deterministic rule fallback is empirically observed (QUALIFIED) rather than assumed from static docs. Dependency edges stay unified in Dependency Map.',
    nextAction: 'Inspect ML Safety Forecasts next to review drift scores and SHADOW governance for every registered model card.',
    nextTo: '/models',
    nextLabel: 'Open ML Safety Forecasts →',
  },
  '/models': {
    title: 'ML Safety Forecasts — Model Cards & Shadow Guardrails',
    meaning: 'Tracks calibration, drift scores, and deterministic fallback policies across cloud AI workloads. Models stay read-only in SHADOW until empirical safety gates and two-person approval pass (drift > 0.15 auto-demotes).',
    nextAction: 'Return to Dependency Map or Live Health & Alerts to see how AI workloads interact with your core infrastructure.',
    nextTo: '/dependencies',
    nextLabel: 'Open Dependency Map →',
  },
  '/assess': {
    title: 'Failure Risk Checks — Audit Failover Independence',
    meaning: 'Tests whether your backup path truly survives if a primary region fails. "Not Independent" means both paths share a trap like a single KMS key or IdP.',
    nextAction: 'Click "Review & Seal →" on any report to sign it, or open Live Health & Alerts to monitor real-time service telemetry.',
    nextTo: '/control',
    nextLabel: 'Open Live Health & Alerts →',
  },
  '/control': {
    title: 'Live Health & Alerts — Zero-Assumption Monitoring',
    meaning: 'Shows real-time health. Green (NORMAL) = healthy verified metrics. Amber (UNKNOWN) = missing or old metrics — UACRF refuses to fake green or act blindly.',
    nextAction: 'Submit a degraded telemetry number (like 91% in the evaluator) or trigger a Chaos Drill to watch UACRF create a safe Approval request.',
    nextTo: '/control/approvals',
    nextLabel: 'Open Approval Inbox →',
  },
  '/control/approvals': {
    title: 'Approval Inbox (2-Person) — Guarded Change Review',
    meaning: 'Fixes wait here for independent human review. To prevent one operator from making a mistake alone, UACRF blocks approving your own request.',
    nextAction: 'To test two-person approval locally, switch the acting user in the top-right dropdown (e.g., Daniel Reed -> another reviewer), click Approve -> Mint JWS Auth, then go to Safe Recovery Console.',
    nextTo: '/recover',
    nextLabel: 'Open Safe Recovery Console →',
  },
  '/recover': {
    title: 'Safe Recovery Console — Test Before Touching Live Apps',
    meaning: 'Runs approved fixes inside a safe crash-proof workflow. Stays in Safe Simulation (DRY_RUN_SIMULATED) by default so live clouds are never modified unless explicitly confirmed.',
    nextAction: 'Use Simulation Mode first or test the emergency Global Kill Switch if automation needs to stop immediately.',
    nextTo: '/',
    nextLabel: 'Return to Overview →',
  },
};

const EXTRA_CMD_ITEMS: NavItem[] = [
  { to: '/compute', label: 'Compute Placements', icon: Cloud, keywords: 'eks gke aks' },
  { to: '/evidence/quality', label: 'Evidence Quality Gates', icon: Lock, keywords: 'worm freshness' },
  { to: '/ai-dependencies', label: 'AI Dependency Lineage', icon: GitBranch, keywords: 'llm vector fallback' },
  { to: '/orchestration', label: 'Orchestration Runs', icon: Play, keywords: 'multi-agent ledger' },
  { to: '/settings/roles', label: 'Role Matrix', icon: KeyRound, keywords: 'rbac permissions' },
  { to: '/settings/audit', label: 'Authorization Audit', icon: History, keywords: 'grants ledger' },
  { to: '/settings/admin-suite', label: 'Admin Suite & OSCAL', icon: Settings2, keywords: 'oscal erp finops' },
];

export function AppShell({
  bootstrap,
  onBootstrapChange,
  onNotify,
  children,
}: {
  bootstrap: BootstrapData | null;
  onBootstrapChange: (b: BootstrapData) => void;
  onNotify: (tone: 'success' | 'error' | 'info', msg: string) => void;
  children: React.ReactNode;
}) {
  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const [cmdOpen, setCmdOpen] = useState(false);
  const [guideOpen, setGuideOpen] = useState(false);
  const [simpleNav, setSimpleNav] = useState<boolean>(() => {
    if (typeof window === 'undefined') return true;
    const saved = window.localStorage.getItem('uacrf_simple_nav_v1');
    return saved === null ? true : saved === 'true';
  });
  const [cmdQuery, setCmdQuery] = useState('');
  const [cmdIdx, setCmdIdx] = useState(0);
  const [purgeConfirmOpen, setPurgeConfirmOpen] = useState(false);
  const [purging, setPurging] = useState(false);
  const [ssePulse, setSsePulse] = useState<{ riskState: string; observedSliValue: string; timestamp?: string } | null>(null);
  const location = useLocation();
  const navigate = useNavigate();

  useEffect(() => {
    setMobileNavOpen(false);
    if (!ESSENTIAL_ROUTES.has(location.pathname) && !location.pathname.startsWith('/journeys/')) {
      setSimpleNav(false);
    }
  }, [location.pathname]);

  useEffect(() => {
    setCmdIdx(0);
  }, [cmdQuery, cmdOpen]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCmdOpen((v) => !v);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  useEffect(() => {
    if (typeof EventSource === 'undefined') return;
    const es = new EventSource('/events/stream');
    es.addEventListener('snapshot', (evt: MessageEvent) => {
      try {
        setSsePulse(JSON.parse(evt.data));
      } catch {
        // Ignore malformed SSE heartbeats
      }
    });
    return () => es.close();
  }, [bootstrap?.environmentId]);

  const flatItems = useMemo(() => [...NAV_SECTIONS.flatMap((s) => s.items), ...EXTRA_CMD_ITEMS], []);
  const filteredCmd = useMemo(() => {
    const q = cmdQuery.trim().toLowerCase();
    if (!q) return flatItems.slice(0, 12);
    return flatItems.filter(
      (it) =>
        it.label.toLowerCase().includes(q) ||
        it.to.toLowerCase().includes(q) ||
        (it.keywords || '').toLowerCase().includes(q),
    );
  }, [cmdQuery, flatItems]);

  const activeEnv = bootstrap?.activeEnvironment || {};
  const isProd = Boolean(
    activeEnv.production ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'PRODUCTION' ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'REGULATED',
  );

  async function handleEnvChange(newEnvId: string) {
    const res = await postContextEnvironment(newEnvId);
    if (res.ok) {
      onBootstrapChange(res.data);
      onNotify('info', 'Switched active environment workspace.');
    } else {
      onNotify('error', res.error || 'Failed to switch environment');
    }
  }

  async function handleActorChange(actorId: string) {
    const match = (bootstrap?.actors || []).find((a) => String(a.principalId) === actorId);
    const actorName = match ? String(match.displayName || 'Operator') : 'Operator';
    const res = await postContextActor(actorId, actorName);
    if (res.ok) {
      onBootstrapChange(res.data);
      onNotify('info', `Acting as ${actorName}`);
    } else {
      onNotify('error', res.error || 'Actor switch blocked');
    }
  }

  async function handleGlobalPurge() {
    setPurging(true);
    const res = await purgeSandboxWorkspace();
    setPurging(false);
    if (res.ok) {
      onNotify('success', `Purged sandbox for fresh setup (${res.data?.totalDeletedRows ?? 0} rows cleared).`);
      navigate('/setup');
    } else {
      onNotify('error', res.error || 'Purge blocked on production boundary');
    }
  }

  const showingAllNav = !simpleNav;

  function setMenuMode(simple: boolean) {
    setSimpleNav(simple);
    if (typeof window !== 'undefined') {
      window.localStorage.setItem('uacrf_simple_nav_v1', String(simple));
    }
  }

  const navContent = (
    <nav aria-label="Primary Control-Plane Navigation" className="flex flex-1 flex-col gap-3.5 overflow-y-auto px-3 py-3">
      <div className="flex rounded-lg bg-slate-900 p-0.5 text-[11px] font-semibold">
        <button
          type="button"
          onClick={() => setMenuMode(true)}
          className={`flex-1 rounded-md px-2 py-1 transition ${
            !showingAllNav ? 'bg-emerald-500 font-bold text-slate-950 shadow-xs' : 'text-slate-200 hover:text-white'
          }`}
        >
          Essential (10)
        </button>
        <button
          type="button"
          onClick={() => setMenuMode(false)}
          className={`flex-1 rounded-md px-2 py-1 transition ${
            showingAllNav ? 'bg-emerald-500 font-bold text-slate-950 shadow-xs' : 'text-slate-200 hover:text-white'
          }`}
        >
          All Tools (21)
        </button>
      </div>
      {NAV_SECTIONS.map((section) => {
        const items = showingAllNav ? section.items : section.items.filter((i) => i.essential);
        if (items.length === 0) return null;
        return (
        <div key={section.title}>
          <div className="px-2.5 pb-1 text-[10px] font-bold tracking-wider text-slate-300 uppercase">
            {section.title}
          </div>
          <ul className="space-y-0.5">
            {items.map((item) => {
              const Icon = item.icon;
              return (
                <li key={item.to}>
                  <NavLink
                    to={item.to}
                    end={item.to === '/' || item.to === '/control'}
                    className={({ isActive }) =>
                      `flex items-center gap-2 rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                        isActive
                          ? 'bg-emerald-500/20 text-emerald-200 ring-1 ring-emerald-500/40'
                          : 'text-slate-200 hover:bg-white/10 hover:text-white'
                      }`
                    }
                  >
                    <Icon className="h-3.5 w-3.5 shrink-0" />
                    <span className="truncate">{item.label}</span>
                  </NavLink>
                </li>
              );
            })}
          </ul>
        </div>
        );
      })}
    </nav>
  );

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 md:flex">
      <a className="uacrf-skip-link" href="#main-content">
        Skip to main content
      </a>

      {/* Desktop Sidebar */}
      <aside
        aria-label="Portal Navigation"
        className="uacrf-sidebar hidden w-64 shrink-0 flex-col border-r border-slate-800 bg-[#080e1a] text-white md:sticky md:top-0 md:flex md:h-screen"
      >
        <div className="flex items-center justify-between border-b border-slate-800 px-4 py-3">
          <Link to="/" className="flex items-center gap-2.5 text-white no-underline">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-emerald-500 text-xs font-bold text-slate-950">
              U
            </span>
            <div>
              <div className="font-display text-sm font-bold tracking-tight">UACRF Portal</div>
              <div className="text-[10px] font-medium text-emerald-300">Cloud Resilience Hub</div>
            </div>
          </Link>
        </div>
        {navContent}
        <div className="border-t border-slate-800 px-4 py-2.5 text-[11px] text-slate-300">
          <div>Zero-Assumption Safety Active</div>
          <div className="font-mono-code mt-0.5 text-[10px] text-slate-300">
            Live Health: {ssePulse?.observedSliValue || '--'} ({ssePulse?.riskState || 'SYNC'})
          </div>
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileNavOpen && (
        <div className="fixed inset-0 z-50 flex md:hidden">
          <div className="fixed inset-0 bg-slate-950/60" onClick={() => setMobileNavOpen(false)} />
          <aside
            aria-label="Mobile Navigation"
            className="relative flex w-72 flex-col bg-[#080e1a] text-white shadow-2xl"
          >
            <div className="flex items-center justify-between border-b border-slate-800 px-4 py-4">
              <span className="font-display text-sm font-bold">UACRF Portal</span>
              <button
                type="button"
                aria-label="Close navigation menu"
                onClick={() => setMobileNavOpen(false)}
                className="rounded-lg p-1 text-slate-300 hover:bg-white/10"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            {navContent}
          </aside>
        </div>
      )}

      {/* Main Column */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="uacrf-topbar sticky top-0 z-30 flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 bg-white/95 px-3 py-2.5 backdrop-blur-sm sm:px-6">
          <div className="flex min-w-0 items-center gap-2">
            <button
              type="button"
              aria-label="Open navigation menu"
              onClick={() => setMobileNavOpen(true)}
              className="rounded-lg border border-slate-200 p-1.5 text-slate-700 hover:bg-slate-100 md:hidden"
            >
              <Menu className="h-4 w-4" />
            </button>

            <button
              type="button"
              onClick={() => setCmdOpen(true)}
              aria-label="Quick Jump Navigation"
              className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100"
            >
              <Search className="h-3.5 w-3.5 text-slate-500" />
              <span className="hidden sm:inline">Quick Jump</span>
              <kbd className="font-mono-code hidden items-center gap-0.5 rounded border border-slate-300 bg-white px-1.5 py-0.5 text-[10px] text-slate-600 sm:inline-flex">
                <Command className="h-2.5 w-2.5" />K
              </kbd>
            </button>

            <button
              type="button"
              onClick={() => setGuideOpen(true)}
              aria-label="Open Beginner Guide"
              className="inline-flex items-center gap-1.5 rounded-lg border border-emerald-300 bg-emerald-50 px-2.5 py-1.5 text-xs font-semibold text-emerald-900 hover:bg-emerald-100"
            >
              <HelpCircle className="h-3.5 w-3.5 text-emerald-700" />
              <span>Quick Guide</span>
            </button>

            <span
              className={`inline-flex shrink-0 items-center gap-1.5 rounded-full border px-2 py-0.5 text-[10px] font-bold tracking-wide sm:px-2.5 sm:py-1 sm:text-[11px] ${
                isProd
                  ? 'border-emerald-300 bg-emerald-50 text-emerald-900'
                  : 'border-amber-300 bg-amber-50 text-amber-900'
              }`}
            >
              <span
                className={`h-1.5 w-1.5 rounded-full sm:h-2 sm:w-2 ${isProd ? 'bg-emerald-600' : 'bg-amber-500'}`}
              />
              {isProd ? 'LIVE PRODUCTION' : 'SANDBOX'}
            </span>

            {!isProd && bootstrap?.sandboxFlushEnabled && (
              <button
                type="button"
                disabled={purging}
                onClick={() => setPurgeConfirmOpen(true)}
                title="Purge active sandbox for a completely clean setup"
                className="hidden items-center gap-1 rounded-lg border border-rose-200 bg-rose-50 px-2.5 py-1 text-[11px] font-semibold text-rose-800 hover:bg-rose-100 lg:inline-flex"
              >
                <RotateCcw className="h-3 w-3" /> Purge Sandbox
              </button>
            )}
          </div>

          <div className="flex min-w-0 items-center gap-1.5 sm:gap-2.5">
            <label htmlFor="envSelect" className="sr-only">
              Active Environment
            </label>
            <select
              id="envSelect"
              aria-label="Active Environment"
              value={bootstrap?.environmentId || ''}
              onChange={(e) => handleEnvChange(e.target.value)}
              className="max-w-[115px] min-w-0 truncate rounded-lg border border-slate-200 bg-white px-2 py-1.5 text-[11px] font-semibold text-slate-900 focus:border-emerald-600 focus:outline-none sm:max-w-none sm:px-2.5 sm:text-xs"
            >
              {(bootstrap?.environments || []).length > 0 ? (
                bootstrap!.environments.map((env) => {
                  const ek = String(env.envClass || env.kind || 'PRODUCTION').toUpperCase();
                  const tag = env.production || ek === 'PRODUCTION' || ek === 'REGULATED' ? 'LIVE' : 'SANDBOX';
                  return (
                    <option key={String(env.environmentId)} value={String(env.environmentId)}>
                      {String(env.name)} ({tag})
                    </option>
                  );
                })
              ) : (
                <option value={bootstrap?.environmentId || ''}>Production Boundary (LIVE)</option>
              )}
            </select>

            {bootstrap?.oidcAuthenticated ? (
              <div className="flex items-center gap-2">
                <span className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-semibold text-slate-900">
                  {bootstrap.actorName}
                </span>
                <a
                  href="/logout"
                  className="rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-100"
                >
                  Sign Out
                </a>
              </div>
            ) : (
              <>
                <label htmlFor="actorSelect" className="sr-only">
                  Acting Operator Persona
                </label>
                <select
                  id="actorSelect"
                  aria-label="Acting Operator Persona"
                  value={bootstrap?.actorId || ''}
                  onChange={(e) => handleActorChange(e.target.value)}
                  className="hidden max-w-[140px] truncate rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-800 focus:border-emerald-600 focus:outline-none sm:block"
                >
                  {(bootstrap?.actors || []).length > 0 ? (
                    bootstrap!.actors.map((a) => (
                      <option key={String(a.principalId)} value={String(a.principalId)}>
                        {String(a.displayName)}
                      </option>
                    ))
                  ) : (
                    <option value={bootstrap?.actorId || ''}>
                      {bootstrap?.actorName || 'Maya Chen'}
                    </option>
                  )}
                </select>
              </>
            )}
          </div>
        </header>

        <main id="main-content" tabIndex={-1} className="light-grid flex-1 px-4 py-6 sm:px-6 lg:px-8">
          <div className="mx-auto max-w-7xl">{children}</div>
        </main>
      </div>

      <ConfirmDialog
        open={purgeConfirmOpen}
        onOpenChange={setPurgeConfirmOpen}
        title="Purge Sandbox for Fresh Setup"
        description="Deletes all services, sample applications, telemetry, graph edges, and proposals in the active non-production workspace so you can start completely clean."
        confirmLabel={purging ? 'Purging...' : 'Purge Workspace'}
        danger
        onConfirm={handleGlobalPurge}
      />

      {/* Cmd+K Command Palette */}
      <Dialog.Root open={cmdOpen} onOpenChange={setCmdOpen}>
        <Dialog.Portal>
          <Dialog.Overlay className="fixed inset-0 z-50 bg-slate-950/50 backdrop-blur-[1px]" />
          <Dialog.Content className="fixed top-20 left-1/2 z-50 w-[92vw] max-w-lg -translate-x-1/2 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl focus:outline-none">
            <Dialog.Title className="sr-only">Quick Command Navigation</Dialog.Title>
            <Dialog.Description className="sr-only">
              Filter and jump to any UACRF workspace screen
            </Dialog.Description>
            <div className="flex items-center border-b border-slate-200 px-4 py-3">
              <Search className="mr-2.5 h-4 w-4 text-slate-500" />
              <input
                autoFocus
                value={cmdQuery}
                onChange={(e) => setCmdQuery(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'ArrowDown' && filteredCmd.length > 0) {
                    e.preventDefault();
                    setCmdIdx((i) => (i + 1) % filteredCmd.length);
                  } else if (e.key === 'ArrowUp' && filteredCmd.length > 0) {
                    e.preventDefault();
                    setCmdIdx((i) => (i - 1 + filteredCmd.length) % filteredCmd.length);
                  } else if (e.key === 'Enter' && filteredCmd[cmdIdx]) {
                    e.preventDefault();
                    navigate(filteredCmd[cmdIdx].to);
                    setCmdOpen(false);
                    setCmdQuery('');
                  }
                }}
                placeholder="Jump to Control, Recover, Dependencies, Stripe Billing, Terraform Gate..."
                className="w-full text-sm text-slate-950 placeholder:text-slate-400 focus:outline-none"
              />
            </div>
            <div className="max-h-80 overflow-y-auto p-2">
              {filteredCmd.length === 0 ? (
                <div className="px-3 py-6 text-center text-xs text-slate-500">
                  No screens match "{cmdQuery}".
                </div>
              ) : (
                filteredCmd.map((item, idx) => {
                  const Icon = item.icon;
                  const active = idx === cmdIdx;
                  return (
                    <button
                      key={item.to}
                      type="button"
                      onMouseEnter={() => setCmdIdx(idx)}
                      onClick={() => {
                        navigate(item.to);
                        setCmdOpen(false);
                        setCmdQuery('');
                      }}
                      className={`flex w-full items-center justify-between rounded-lg px-3 py-2 text-left text-xs font-medium text-slate-800 ${
                        active ? 'bg-emerald-50 text-emerald-950 ring-1 ring-emerald-200' : 'hover:bg-slate-100'
                      }`}
                    >
                      <span className="flex items-center gap-2.5">
                        <Icon className="h-3.5 w-3.5 text-emerald-700" />
                        {item.label}
                      </span>
                      <span className="font-mono-code text-[10px] text-slate-500">{item.to}</span>
                    </button>
                  );
                })
              )}
            </div>
          </Dialog.Content>
        </Dialog.Portal>
      </Dialog.Root>

      <SlideOverDrawer
        open={guideOpen}
        onOpenChange={setGuideOpen}
        title="How to Use UACRF (Beginner Quick Guide)"
        description="Plain-English walkthrough of the page you are viewing, what to click next, and core safety rules."
      >
        {(() => {
          const g = PAGE_GUIDES[location.pathname] || {
            title: 'UACRF Governance Workspace',
            meaning: 'Inspect cloud readiness, safety approvals, AI advisories, or compliance exports for the active workspace.',
            nextAction: 'Return to Overview anytime to see the 5-step resilience journey.',
            nextTo: '/',
            nextLabel: 'Go to Overview →',
          };
          const sandboxUrl = bootstrap?.chaosSandboxUrl || 'http://localhost:8490';
          return (
            <div className="space-y-4 text-xs text-slate-700">
              <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4">
                <div className="text-[11px] font-bold tracking-wide text-emerald-900 uppercase">Current Screen</div>
                <div className="mt-1 text-sm font-bold text-slate-950">{g.title}</div>
                <p className="mt-1.5 leading-relaxed text-slate-800">{g.meaning}</p>
                <p className="mt-2 rounded-lg bg-white/80 p-2.5 font-medium text-slate-900">
                  <strong>Next Step:</strong> {g.nextAction}
                </p>
                <div className="mt-3 flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      setGuideOpen(false);
                      navigate(g.nextTo);
                    }}
                    className="inline-flex items-center gap-1 rounded-lg bg-slate-950 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
                  >
                    {g.nextLabel}
                  </button>
                  {!isProd && (
                    <a
                      href={sandboxUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50"
                    >
                      Open Chaos Sandbox (:8490) ↗
                    </a>
                  )}
                </div>
              </div>

              <div>
                <div className="mb-2 text-xs font-bold text-slate-950">Follow the 5 Core Steps in Order</div>
                <ol className="space-y-2">
                  {[
                    { s: '1. Setup & Clouds', to: '/setup', d: 'Connect a read-only cloud account or load a Terraform lab via Chaos Sandbox (:8490).' },
                    { s: '2. Services & Journeys', to: '/journeys', d: 'See your cloud components and link them to business workflows (like Checkout).' },
                    { s: '3. Dependency Map & Checks', to: '/dependencies', d: 'See services, AIModel agents (USES_MODEL), and hidden SPOFs (shared KMS, IdP, DNS) in one blast-radius graph.' },
                    { s: '4. Live Health & Approvals', to: '/control', d: 'Watch real-time health. In strict/prod mode, switch users in top-right to approve a fix as a second person.' },
                    { s: '5. Safe Recovery', to: '/recover', d: 'Test fixes in Safe Simulation (DRY_RUN_SIMULATED) before touching live cloud resources.' },
                  ].map((item) => (
                    <li key={item.to} className="rounded-lg border border-slate-200 bg-slate-50 p-2.5">
                      <button
                        type="button"
                        onClick={() => {
                          setGuideOpen(false);
                          navigate(item.to);
                        }}
                        className="font-bold text-emerald-800 hover:underline"
                      >
                        {item.s} →
                      </button>
                      <div className="mt-0.5 text-slate-700">{item.d}</div>
                    </li>
                  ))}
                </ol>
              </div>

              <div className="rounded-xl border border-slate-200 bg-white p-3.5">
                <div className="mb-2 text-xs font-bold text-slate-950">Plain-English Terms Inside This App</div>
                <dl className="space-y-2">
                  <div>
                    <dt className="font-bold text-slate-900">UNKNOWN (Amber)</dt>
                    <dd className="text-slate-600">Metrics are missing or older than 5 minutes. UACRF refuses to guess green or trigger blind actions.</dd>
                  </div>
                  <div>
                    <dt className="font-bold text-slate-900">Two-Person Approval</dt>
                    <dd className="text-slate-600">The person proposing a fix cannot approve it themselves. Use the top-right user dropdown (e.g., switch Daniel Reed to another reviewer) to simulate a teammate approving.</dd>
                  </div>
                  <div>
                    <dt className="font-bold text-slate-900">DRY_RUN_SIMULATED</dt>
                    <dd className="text-slate-600">Safe test mode. Recovery steps verify without altering real cloud workloads.</dd>
                  </div>
                  <div>
                    <dt className="font-bold text-slate-900">Shared-Fate SPOF (P5)</dt>
                    <dd className="text-slate-600">A hidden shared dependency (like one KMS key or DNS zone) that would crash both your primary and backup regions together.</dd>
                  </div>
                  <div>
                    <dt className="font-bold text-slate-900">AIModel &amp; USES_MODEL</dt>
                    <dd className="text-slate-600">Normalized AI agent nodes inside the Dependency Map so you see shared cloud blast radius alongside verified fallback rules in AI Model Dependencies.</dd>
                  </div>
                  <div>
                    <dt className="font-bold text-slate-900">SHADOW Model Card</dt>
                    <dd className="text-slate-600">Advisory-only AI safety record tracking drift and deterministic fallbacks; never holds autonomous production authority without passing safety gates and two-person review.</dd>
                  </div>
                </dl>
              </div>
            </div>
          );
        })()}
      </SlideOverDrawer>
    </div>
  );
}
