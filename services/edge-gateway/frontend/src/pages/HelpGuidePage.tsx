import React, { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRight,
  BookOpen,
  CheckCircle2,
  Compass,
  ExternalLink,
  Search,
  ShieldCheck,
} from 'lucide-react';
import { BootstrapData } from '../lib/api';
import {
  CORE_FIVE_STEPS,
  GUIDED_RECIPES,
  LANDSCAPE_PILL_LEGEND,
  PAGE_GUIDES,
  PLAIN_TERMS_GLOSSARY,
  PageGuide,
} from '../lib/helpGuides';
import {
  BTN_PRIMARY,
  BTN_SECONDARY,
  Card,
  INPUT_CLS,
  PageHeader,
  Pill,
} from '../components/UiPrimitives';

const CATEGORIES: Array<'ALL' | PageGuide['category']> = [
  'ALL',
  'Operations',
  'Topology & AI',
  'Control & Recovery',
  'Audit & Governance',
  'Setup & Admin',
];

export function HelpGuidePage({ bootstrap }: { bootstrap?: BootstrapData }) {
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<'ALL' | PageGuide['category']>('ALL');
  const q = query.trim().toLowerCase();
  const isProd = Boolean(bootstrap?.activeEnvironment?.production);
  const sandboxUrl = bootstrap?.chaosSandboxUrl || 'http://localhost:8490';

  const screenList = useMemo(() => {
    return Object.values(PAGE_GUIDES).filter((g) => {
      if (category !== 'ALL' && g.category !== category) return false;
      if (!q) return true;
      return (
        g.title.toLowerCase().includes(q) ||
        g.path.toLowerCase().includes(q) ||
        g.meaning.toLowerCase().includes(q) ||
        g.steps.some((s) => s.toLowerCase().includes(q))
      );
    });
  }, [category, q]);

  const filteredRecipes = useMemo(() => {
    if (!q) return GUIDED_RECIPES;
    return GUIDED_RECIPES.filter(
      (r) =>
        r.title.toLowerCase().includes(q) ||
        r.outcome.toLowerCase().includes(q) ||
        r.steps.some((s) => s.instruction.toLowerCase().includes(q)),
    );
  }, [q]);

  const filteredGlossary = useMemo(() => {
    if (!q) return PLAIN_TERMS_GLOSSARY;
    return PLAIN_TERMS_GLOSSARY.filter(
      (item) => item.term.toLowerCase().includes(q) || item.desc.toLowerCase().includes(q),
    );
  }, [q]);

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Interactive Operator Playbook"
        title="Guided Help & Step-by-Step Walkthroughs"
        subtitle="Plain-English recipes for every workflow inside UACRF—from read-only cloud onboarding and SPOF audits to two-person approvals and OSCAL audit exports."
        actions={
          <>
            <Link to="/setup" className={BTN_PRIMARY}>
              Start Setup Wizard <ArrowRight className="h-3.5 w-3.5" />
            </Link>
            {!isProd && (
              <a
                href={sandboxUrl}
                target="_blank"
                rel="noopener noreferrer"
                className={BTN_SECONDARY}
              >
                Open Chaos Sandbox <ExternalLink className="h-3.5 w-3.5" />
              </a>
            )}
          </>
        }
      />

      {/* Search Bar */}
      <Card className="p-4">
        <label htmlFor="uacrf-help-search" className="sr-only">
          Search walkthroughs, screens, or glossary terms
        </label>
        <div className="relative flex items-center">
          <Search className="pointer-events-none absolute left-3 h-4 w-4 text-slate-400" />
          <input
            id="uacrf-help-search"
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search any task, screen (/assess, /recover, /assurance), or term (UNKNOWN, SPOF, OSCAL)..."
            className={`${INPUT_CLS} pl-9`}
          />
        </div>
      </Card>

      {/* 5-Step Core Workflow Strip */}
      <Card className="p-5">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Compass className="h-4 w-4 text-emerald-700" />
            <h2 className="font-display text-base font-bold text-slate-950">
              End-to-End Flow: 5 Core Steps in Order
            </h2>
          </div>
          <Pill tone="emerald">Zero-Assumption Safe by Default</Pill>
        </div>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          {CORE_FIVE_STEPS.map((item) => (
            <Link
              key={item.to}
              to={item.to}
              className="flex flex-col justify-between rounded-xl border border-slate-200 bg-slate-50/70 p-3.5 transition hover:border-emerald-400 hover:bg-emerald-50/40"
            >
              <div>
                <div className="text-xs font-bold text-emerald-800">{item.s}</div>
                <p className="mt-1 text-xs leading-relaxed text-slate-600">{item.d}</p>
              </div>
              <span className="mt-2.5 inline-flex items-center gap-1 text-[11px] font-semibold text-slate-900">
                Go to screen <ArrowRight className="h-3 w-3" />
              </span>
            </Link>
          ))}
        </div>
      </Card>

      {/* Task-Based Step-by-Step Recipes */}
      <section aria-label="Guided Task Recipes" className="space-y-3">
        <div className="flex items-center gap-2">
          <BookOpen className="h-4 w-4 text-emerald-700" />
          <h2 className="font-display text-lg font-bold text-slate-950">
            Goal-Based Walkthrough Recipes ({filteredRecipes.length})
          </h2>
        </div>
        <div className="grid gap-4 lg:grid-cols-2">
          {filteredRecipes.map((recipe) => (
            <Card key={recipe.id} className="flex flex-col justify-between p-5">
              <div>
                <Pill tone={recipe.tone}>{recipe.badge}</Pill>
                <h3 className="font-display mt-2.5 text-base font-bold text-slate-950">
                  {recipe.title}
                </h3>
                <p className="mt-1 text-xs leading-relaxed text-slate-600">
                  <strong className="text-slate-800">Outcome:</strong> {recipe.outcome}
                </p>
                <ol className="mt-3.5 space-y-2.5">
                  {recipe.steps.map((st, idx) => (
                    <li
                      key={st.instruction}
                      className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2.5 text-xs"
                    >
                      <span className="flex min-w-0 flex-1 items-start gap-2 text-slate-800">
                        <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-slate-900 text-[10px] font-bold text-white">
                          {idx + 1}
                        </span>
                        <span>{st.instruction}</span>
                      </span>
                      <Link
                        to={st.to}
                        className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-emerald-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-emerald-800 hover:bg-emerald-50"
                      >
                        {st.cta} <ArrowRight className="h-3 w-3" />
                      </Link>
                    </li>
                  ))}
                </ol>
              </div>
            </Card>
          ))}
        </div>
      </section>

      {/* Architecture Map Pill Legend + Plain-English Glossary */}
      <div className="grid gap-5 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-7">
          <div className="mb-3 flex items-center gap-2">
            <ShieldCheck className="h-4 w-4 text-emerald-700" />
            <h2 className="font-display text-base font-bold text-slate-950">
              What Overview Architecture Map Badges Mean
            </h2>
          </div>
          <div className="space-y-2.5">
            {LANDSCAPE_PILL_LEGEND.map((row) => (
              <div
                key={row.badge}
                className="rounded-xl border border-slate-200 bg-slate-50/70 p-3 text-xs"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <Pill tone={row.tone}>{row.badge}</Pill>
                  <span className="text-[11px] font-semibold text-slate-500">{row.stage}</span>
                </div>
                <p className="mt-1.5 leading-relaxed text-slate-700">{row.meaning}</p>
              </div>
            ))}
          </div>
        </Card>

        <Card className="p-5 lg:col-span-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Plain-English Terms ({filteredGlossary.length})
          </h2>
          <dl className="space-y-3 text-xs">
            {filteredGlossary.map((item) => (
              <div key={item.term} className="border-b border-slate-100 pb-2.5 last:border-b-0 last:pb-0">
                <dt className="font-bold text-slate-950">{item.term}</dt>
                <dd className="mt-0.5 leading-relaxed text-slate-600">{item.desc}</dd>
              </div>
            ))}
          </dl>
        </Card>
      </div>

      {/* Complete Route-by-Route Screen Directory */}
      <Card className="p-5">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-display text-base font-bold text-slate-950">
              Every Workspace Screen &amp; Instructions ({screenList.length})
            </h2>
            <p className="text-xs text-slate-600">
              Every route below also powers the contextual topbar Quick Guide drawer.
            </p>
          </div>
          <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter screens by category">
            {CATEGORIES.map((cat) => (
              <button
                key={cat}
                type="button"
                onClick={() => setCategory(cat)}
                className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold transition ${
                  category === cat
                    ? 'bg-slate-950 text-white'
                    : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
                }`}
              >
                {cat}
              </button>
            ))}
          </div>
        </div>

        <div className="grid gap-3 md:grid-cols-2">
          {screenList.map((g) => {
            const isDynamic = g.path.includes(':');
            return (
              <div
                key={g.path}
                className="flex flex-col justify-between rounded-xl border border-slate-200 bg-white p-4"
              >
                <div>
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-mono-code rounded bg-slate-100 px-1.5 py-0.5 text-[11px] font-semibold text-slate-700">
                      {g.path}
                    </span>
                    <span className="text-[10px] font-bold tracking-wider text-emerald-700 uppercase">
                      {g.category}
                    </span>
                  </div>
                  <h3 className="mt-2 text-sm font-bold text-slate-950">{g.title}</h3>
                  <p className="mt-1 text-xs leading-relaxed text-slate-600">{g.meaning}</p>
                  <ul className="mt-2.5 space-y-1">
                    {g.steps.map((s) => (
                      <li key={s} className="flex items-start gap-1.5 text-[11px] text-slate-700">
                        <CheckCircle2 className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-600" />
                        <span>{s}</span>
                      </li>
                    ))}
                  </ul>
                </div>
                <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-2.5 text-xs">
                  {!isDynamic ? (
                    <Link to={g.path} className="font-semibold text-emerald-700 hover:underline">
                      Open {g.path} →
                    </Link>
                  ) : (
                    <span className="text-[11px] text-slate-500">Opened from parent list</span>
                  )}
                  <Link to={g.nextTo} className="text-[11px] font-semibold text-slate-600 hover:text-slate-950">
                    Next: {g.nextLabel}
                  </Link>
                </div>
              </div>
            );
          })}
        </div>
      </Card>
    </div>
  );
}
