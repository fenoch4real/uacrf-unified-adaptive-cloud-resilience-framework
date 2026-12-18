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
import { ConfirmDialog } from './UiPrimitives';

interface NavItem {
  to: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  keywords?: string;
}

const NAV_SECTIONS: Array<{ title: string; items: NavItem[] }> = [
  {
    title: 'Operations Overview',
    items: [
      { to: '/', label: 'Overview', icon: LayoutDashboard, keywords: 'home kpi status' },
      { to: '/control', label: 'Control & Fleet Health', icon: Activity, keywords: 'sli heatmap unknown' },
      { to: '/control/approvals', label: 'Approval Inbox (P1–P7)', icon: CheckSquare, keywords: 'two-person opa 409' },
      { to: '/recover', label: 'Recovery & Kill Switch', icon: RotateCcw, keywords: 'temporal hitl dry run' },
      { to: '/assess', label: 'Assessments & Replay', icon: FileCheck2, keywords: 'envelope rs256 counter' },
    ],
  },
  {
    title: 'Catalog & Topology',
    items: [
      { to: '/journeys', label: 'Customer Journeys', icon: Compass },
      { to: '/services', label: 'Services & Compute', icon: ServerCog, keywords: 'promotion inbox compute placement' },
      { to: '/dependencies', label: 'Dependency Graph', icon: Network, keywords: 'react flow neo4j spof' },
      { to: '/resources', label: 'Shared Resources', icon: Boxes, keywords: 'kms idp dns p5' },
      { to: '/evidence', label: 'Evidence Vault & Quality', icon: ShieldCheck, keywords: 'worm s3 quality' },
    ],
  },
  {
    title: 'Intelligence & Assurance',
    items: [
      { to: '/agents', label: 'AI Workloads & Lineage', icon: Bot, keywords: 'ai dependencies' },
      { to: '/advisory', label: 'Advisory & Orchestration', icon: Sparkles, keywords: 'triage runs' },
      { to: '/knowledge', label: 'Knowledge & Adapt', icon: Workflow },
      { to: '/models', label: 'ML Model Governance', icon: Cpu },
      { to: '/experiments', label: 'Chaos Experiments', icon: FlaskConical },
      { to: '/assurance', label: 'Assurance Rooms', icon: ShieldAlert, keywords: 'dora soc2' },
    ],
  },
  {
    title: 'Onboarding & Admin',
    items: [
      { to: '/setup', label: 'Setup & Onboarding', icon: ChevronRight, keywords: 'wizard environment purge' },
      { to: '/settings/connections', label: 'Cloud & Telemetry', icon: Cloud, keywords: 'prometheus datadog pagerduty iac' },
      { to: '/settings/webhooks', label: 'Webhooks & CI Gate', icon: Webhook, keywords: 'terraform tfplan spof' },
      { to: '/settings/access', label: 'Access, Roles & Audit', icon: Users, keywords: 'invites roles matrix audit' },
      { to: '/settings/billing', label: 'Billing & Admin Suite', icon: CreditCard, keywords: 'stripe oscal finops erp' },
    ],
  },
];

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
  const [cmdQuery, setCmdQuery] = useState('');
  const [cmdIdx, setCmdIdx] = useState(0);
  const [purgeConfirmOpen, setPurgeConfirmOpen] = useState(false);
  const [purging, setPurging] = useState(false);
  const [ssePulse, setSsePulse] = useState<{ riskState: string; observedSliValue: string; timestamp?: string } | null>(null);
  const location = useLocation();
  const navigate = useNavigate();

  useEffect(() => {
    setMobileNavOpen(false);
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

  const navContent = (
    <nav aria-label="Primary Control-Plane Navigation" className="flex flex-1 flex-col gap-3.5 overflow-y-auto px-3 py-3">
      {NAV_SECTIONS.map((section) => (
        <div key={section.title}>
          <div className="px-2.5 pb-1 text-[10px] font-bold tracking-wider text-slate-400 uppercase">
            {section.title}
          </div>
          <ul className="space-y-0.5">
            {section.items.map((item) => {
              const Icon = item.icon;
              return (
                <li key={item.to}>
                  <NavLink
                    to={item.to}
                    end={item.to === '/' || item.to === '/control'}
                    className={({ isActive }) =>
                      `flex items-center gap-2 rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                        isActive
                          ? 'bg-emerald-500/15 text-emerald-300 ring-1 ring-emerald-500/30'
                          : 'text-slate-300 hover:bg-white/5 hover:text-white'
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
      ))}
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
              <div className="text-[10px] font-medium text-emerald-400">Spring Modulith Core</div>
            </div>
          </Link>
        </div>
        {navContent}
        <div className="border-t border-slate-800 px-4 py-2.5 text-[11px] text-slate-400">
          <div>Zero-Assumption · P1–P7 Active</div>
          <div className="font-mono-code mt-0.5 text-[10px] text-slate-400">
            SLI Pulse: {ssePulse?.observedSliValue || '--'} ({ssePulse?.riskState || 'SYNC'})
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
        <header className="uacrf-topbar sticky top-0 z-30 flex items-center justify-between gap-2 border-b border-slate-200 bg-white/95 px-3 py-2.5 backdrop-blur-sm sm:px-6">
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
              className="max-w-[125px] truncate rounded-lg border border-slate-200 bg-white px-2 py-1.5 text-[11px] font-semibold text-slate-900 focus:border-emerald-600 focus:outline-none sm:max-w-none sm:px-2.5 sm:text-xs"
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
    </div>
  );
}
