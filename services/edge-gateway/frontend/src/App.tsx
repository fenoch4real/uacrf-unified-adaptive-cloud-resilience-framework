import { useCallback, useEffect, useState } from 'react';
import { Link, BrowserRouter, Route, Routes, useLocation, useParams } from 'react-router-dom';
import { BootstrapData, getBootstrap, getPageData } from './lib/api';
import { AppShell } from './components/AppShell';
import { BTN_PRIMARY, BTN_SECONDARY, Card, FlashBanner } from './components/UiPrimitives';
import { OverviewPage, SetupWizardPage } from './pages/OverviewAndSetupPages';
import { HelpGuidePage } from './pages/HelpGuidePage';
import { ControlPage, RecoverPage } from './pages/ControlAndRecoverPages';
import {
  AgentsPage,
  AiDependenciesPage,
  DependenciesPage,
  JourneyDetailPage,
  JourneysPage,
  ResourcesPage,
  ServicesPage,
} from './pages/CatalogAndTopologyPages';
import {
  AssessPage,
  AssessReportPage,
  AssurancePage,
  EvidencePage,
} from './pages/AssessEvidenceAssurancePages';
import {
  AdvisoryPage,
  ComputePage,
  ExperimentsPage,
  KnowledgePage,
  ModelsPage,
  OrchestrationPage,
} from './pages/AdvisoryModelsKnowledgePages';
import {
  AccessRolesAuditPage,
  AdminSuitePage,
  BillingPage,
  ConnectionsPage,
  WebhooksAndGatePage,
} from './pages/SettingsPages';

function routeToPageKey(pathname: string): string {
  if (pathname === '/') return 'overview';
  if (pathname.startsWith('/journeys/')) return 'journey-detail';
  if (pathname.startsWith('/assess/') && pathname.endsWith('/report')) return 'assess-report';
  return pathname.replace(/^\/+/, '').replace(/\//g, '-');
}

function RoutedWorkspace({
  bootstrap,
  onBootstrapChange,
  onNotify,
}: {
  bootstrap: BootstrapData;
  onBootstrapChange: (b: BootstrapData) => void;
  onNotify: (tone: 'success' | 'error' | 'info', msg: string) => void;
}) {
  const location = useLocation();
  const params = useParams();
  const [data, setData] = useState<Record<string, any>>({});
  const [loading, setLoading] = useState(true);
  const [refreshTick, setRefreshTick] = useState(0);

  const pageKey = routeToPageKey(location.pathname);
  const journeyMatch = location.pathname.match(/^\/journeys\/([^/]+)$/);
  const assessMatch = location.pathname.match(/^\/assess\/([^/]+)\/report$/);
  const journeyIdParam = params.journeyId || (journeyMatch ? decodeURIComponent(journeyMatch[1]) : undefined);
  const assessmentIdParam = params.assessmentId || (assessMatch ? decodeURIComponent(assessMatch[1]) : undefined);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const query = new URLSearchParams(location.search);
      const { data: payload, error } = await getPageData(pageKey, {
        journeyId: journeyIdParam,
        assessmentId: assessmentIdParam,
        service: query.get('service') || undefined,
      });
      if (error) {
        onNotify('error', error);
      }
      setData({ ...payload, approvalsMode: pageKey === 'control-approvals' });
    } catch (err) {
      onNotify('error', err instanceof Error ? err.message : 'Unable to reach UACRF BFF');
    } finally {
      setLoading(false);
    }
  }, [pageKey, location.search, journeyIdParam, assessmentIdParam, bootstrap.environmentId, bootstrap.actorId]);

  useEffect(() => {
    load();
  }, [load, refreshTick]);

  const props = {
    bootstrap,
    data,
    onRefresh: () => setRefreshTick((t) => t + 1),
    onBootstrapChange,
    onNotify,
  };

  return (
    <>
      {loading && (
        <div
          aria-live="polite"
          className="mb-3 flex items-center gap-2 rounded-lg border border-slate-200 bg-white/90 px-3 py-1.5 text-[11px] font-medium text-slate-600 shadow-2xs"
        >
          <span className="h-2 w-2 animate-pulse rounded-full bg-emerald-500" />
          Synchronizing live workspace state...
        </div>
      )}
      <Routes>
      <Route path="/" element={<OverviewPage {...props} />} />
      <Route path="/setup" element={<SetupWizardPage {...props} />} />
      <Route path="/control" element={<ControlPage {...props} />} />
      <Route path="/control/approvals" element={<ControlPage {...props} />} />
      <Route path="/recover" element={<RecoverPage {...props} />} />
      <Route path="/journeys" element={<JourneysPage {...props} />} />
      <Route path="/journeys/:journeyId" element={<JourneyDetailPage {...props} />} />
      <Route path="/services" element={<ServicesPage {...props} />} />
      <Route path="/agents" element={<AgentsPage {...props} />} />
      <Route path="/resources" element={<ResourcesPage {...props} />} />
      <Route path="/dependencies" element={<DependenciesPage {...props} />} />
      <Route path="/ai-dependencies" element={<AiDependenciesPage {...props} />} />
      <Route path="/evidence" element={<EvidencePage {...props} />} />
      <Route path="/evidence/quality" element={<EvidencePage {...props} />} />
      <Route path="/assess" element={<AssessPage {...props} />} />
      <Route path="/assess/:assessmentId/report" element={<AssessReportPage {...props} />} />
      <Route path="/assurance" element={<AssurancePage {...props} />} />
      <Route path="/advisory" element={<AdvisoryPage {...props} />} />
      <Route path="/advisory/setup" element={<AdvisoryPage {...props} />} />
      <Route path="/knowledge" element={<KnowledgePage {...props} />} />
      <Route path="/models" element={<ModelsPage {...props} />} />
      <Route path="/experiments" element={<ExperimentsPage {...props} />} />
      <Route path="/orchestration" element={<OrchestrationPage {...props} />} />
      <Route path="/compute" element={<ComputePage {...props} />} />
      <Route path="/settings/connections" element={<ConnectionsPage {...props} />} />
      <Route path="/settings/access" element={<AccessRolesAuditPage {...props} />} />
      <Route path="/settings/roles" element={<AccessRolesAuditPage {...props} />} />
      <Route path="/settings/audit" element={<AccessRolesAuditPage {...props} />} />
      <Route path="/settings/webhooks" element={<WebhooksAndGatePage {...props} />} />
      <Route path="/settings/billing" element={<BillingPage {...props} />} />
      <Route path="/settings/admin-suite" element={<AdminSuitePage {...props} />} />
      <Route path="/help" element={<HelpGuidePage {...props} />} />
      <Route
        path="*"
        element={
          <Card className="p-8 text-center">
            <div className="text-xs font-semibold tracking-wider text-amber-700 uppercase">Route Not Found</div>
            <h1 className="font-display mt-2 text-xl font-bold text-slate-950">Workspace Page Does Not Exist</h1>
            <p className="mt-2 text-xs text-slate-600">
              The requested path is not a registered UACRF route. Return to Overview or open Guided Setup.
            </p>
            <div className="mt-5 flex justify-center gap-2">
              <Link to="/" className={BTN_PRIMARY}>Return to Overview</Link>
              <Link to="/setup" className={BTN_SECONDARY}>Open Setup Wizard</Link>
            </div>
          </Card>
        }
      />
    </Routes>
    </>
  );
}

export default function App() {
  const [bootstrap, setBootstrap] = useState<BootstrapData | null>(null);
  const [flash, setFlash] = useState<{ tone: 'success' | 'error' | 'info'; message: string } | null>(null);

  useEffect(() => {
    getBootstrap().then(setBootstrap).catch(() => {
      setBootstrap({
        tenantId: '11111111-1111-7111-8111-111111111111',
        environmentId: '22222222-2222-7222-8222-222222222222',
        actorId: '33333333-3333-7333-8333-333333333303',
        actorName: 'Maya Chen',
        oidcAuthenticated: false,
        oidcEnabled: false,
        oidcRoles: [],
        sandboxFlushEnabled: true,
        environments: [],
        activeEnvironment: { kind: 'PRODUCTION', name: 'Production' },
        actors: [],
      });
    });
  }, []);

  if (!bootstrap) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 text-xs font-medium text-slate-600">
        Loading UACRF Control Plane...
      </div>
    );
  }

  return (
    <BrowserRouter>
      <AppShell
        bootstrap={bootstrap}
        onBootstrapChange={setBootstrap}
        onNotify={(tone, message) => setFlash({ tone, message })}
      >
        <FlashBanner flash={flash} onClear={() => setFlash(null)} />
        <RoutedWorkspace
          bootstrap={bootstrap}
          onBootstrapChange={setBootstrap}
          onNotify={(tone, message) => setFlash({ tone, message })}
        />
      </AppShell>
    </BrowserRouter>
  );
}
