export interface BootstrapData {
  tenantId: string;
  environmentId: string;
  actorId: string;
  actorName: string;
  oidcAuthenticated: boolean;
  oidcEnabled: boolean;
  oidcRoles: string[];
  sandboxFlushEnabled: boolean;
  chaosSandboxUrl?: string | null;
  environments: Array<Record<string, any>>;
  activeEnvironment: Record<string, any>;
  actors: Array<Record<string, any>>;
}

function getCookie(name: string): string | null {
  const prefix = `${name}=`;
  const parts = document.cookie.split(';');
  for (const part of parts) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.slice(prefix.length));
    }
  }
  return null;
}

async function ensureCsrfToken(): Promise<string | null> {
  let token = getCookie('XSRF-TOKEN');
  if (!token) {
    await fetch('/api/bootstrap', { credentials: 'same-origin' });
    token = getCookie('XSRF-TOKEN');
  }
  return token;
}

async function requestJson<T = any>(
  url: string,
  options: RequestInit = {},
): Promise<{ ok: boolean; status: number; data: T; error?: string }> {
  const method = (options.method || 'GET').toUpperCase();
  const headers = new Headers(options.headers || {});
  if (!headers.has('Accept')) {
    headers.set('Accept', 'application/json');
  }
  if (method !== 'GET' && method !== 'HEAD') {
    const csrf = await ensureCsrfToken();
    if (csrf) {
      headers.set('X-XSRF-TOKEN', csrf);
    }
    if (!headers.has('Content-Type') && options.body) {
      headers.set('Content-Type', 'application/json');
    }
  }

  const res = await fetch(url, { ...options, headers, credentials: 'same-origin' });
  const text = await res.text();
  let parsed: any = {};
  if (text) {
    try {
      parsed = JSON.parse(text);
    } catch {
      parsed = { raw: text };
    }
  }
  if (!res.ok) {
    const msg = parsed?.message || parsed?.error || parsed?.raw || `HTTP ${res.status}`;
    return { ok: false, status: res.status, data: parsed, error: String(msg) };
  }
  return { ok: true, status: res.status, data: parsed };
}

export async function getBootstrap(): Promise<BootstrapData> {
  const res = await requestJson<BootstrapData>('/api/bootstrap');
  if (!res.ok || !res.data || !res.data.tenantId) {
    throw new Error(res.error || 'Failed to load control plane bootstrap session');
  }
  return res.data;
}

export async function getPageData(
  page: string,
  params: Record<string, string | undefined> = {},
): Promise<{ data: Record<string, any>; error?: string }> {
  const qs = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v) qs.set(k, v);
  }
  const suffix = qs.toString() ? `?${qs.toString()}` : '';
  const res = await requestJson<Record<string, any>>(`/api/pages/${encodeURIComponent(page)}${suffix}`);
  if (!res.ok) {
    return { data: {}, error: res.error || `Failed to load ${page} data (${res.status})` };
  }
  return { data: res.data || {} };
}

export async function postContextEnvironment(environmentId: string) {
  return requestJson<BootstrapData>('/api/context/environment', {
    method: 'POST',
    body: JSON.stringify({ environmentId }),
  });
}

export async function postContextActor(actorId: string, actorName: string) {
  return requestJson<BootstrapData>('/api/context/actor', {
    method: 'POST',
    body: JSON.stringify({ actorId, actorName }),
  });
}

export async function postLogout() {
  return requestJson<{ logoutUrl?: string }>('/logout', {
    method: 'POST',
  });
}

export async function createEnvironment(payload: { name: string; slug?: string; envClass: string }) {
  return requestJson('/api/environments', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function purgeSandboxWorkspace() {
  return requestJson('/api/sandbox/purge', {
    method: 'POST',
    body: JSON.stringify({}),
  });
}

export async function edgeGet<T = any>(v1Path: string) {
  return requestJson<T>(`/api${v1Path}`);
}

export async function edgePost<T = any>(v1Path: string, body: any = {}, idempotencyKey?: string) {
  const headers: Record<string, string> = {};
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  return requestJson<T>(`/api${v1Path}`, {
    method: 'POST',
    headers,
    body: JSON.stringify(body),
  });
}

export async function edgePut<T = any>(v1Path: string, body: any = {}) {
  return requestJson<T>(`/api${v1Path}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export function formatIso(val?: string | null): string {
  if (!val) return '--';
  const d = new Date(val);
  if (Number.isNaN(d.getTime())) return String(val);
  return d.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function riskTone(state?: string | null): 'emerald' | 'amber' | 'rose' | 'slate' | 'cobalt' {
  const s = (state || '').toUpperCase();
  if (
    s === 'NORMAL' ||
    s === 'INDEPENDENT' ||
    s === 'CERTIFIED' ||
    s === 'QUALIFIED' ||
    s === 'ALLOW' ||
    s === 'PREAUTHORIZED' ||
    s === 'PAID' ||
    s === 'COMPLETED' ||
    s === 'ACTIVE' ||
    s === 'CONNECTED' ||
    s === 'APPROVED' ||
    s === 'ISSUED' ||
    s === 'VERIFIED' ||
    s === 'VERIFIED_READ_ONLY' ||
    s === 'PROJECTED' ||
    s === 'GOVERNED' ||
    s === 'HUMAN_CONFIRMED_VERIFIED' ||
    s === 'KEEP_FOR_REVIEW'
  ) {
    return 'emerald';
  }
  if (
    s === 'WARNING' ||
    s === 'AT_RISK' ||
    s === 'DEGRADED' ||
    s === 'ELEVATED' ||
    s === 'GUARDED' ||
    s === 'UNKNOWN' ||
    s === 'UNASSESSED' ||
    s === 'APPROVAL_REQUIRED' ||
    s === 'PENDING_APPROVAL' ||
    s === 'PENDING' ||
    s === 'PROVISIONAL' ||
    s === 'DRY_RUN_SIMULATED' ||
    s === 'PROPOSED_AWAITING_HUMAN' ||
    s === 'AWAITING_HITL' ||
    s === 'SUBMITTED' ||
    s === 'DRAFT' ||
    s === 'EDIT_DRAFT' ||
    s === 'PROPOSED'
  ) {
    return 'amber';
  }
  if (
    s === 'CRITICAL' ||
    s === 'DENY' ||
    s === 'BLOCKED' ||
    s === 'BLOCK' ||
    s === 'NOT_INDEPENDENT' ||
    s === 'NON_INDEPENDENT' ||
    s === 'WIDENING' ||
    s === 'BREAKING' ||
    s === 'ROLLED_BACK' ||
    s === 'FAILED' ||
    s === 'REJECTED' ||
    s === 'REJECT_DRAFT' ||
    s === 'EXPIRED' ||
    s === 'DRIFTED' ||
    s === 'DISQUALIFIED' ||
    s === 'TAMPER_DETECTED' ||
    s === 'ABORTED' ||
    s === 'CHANGES_REQUESTED' ||
    s === 'CANCELLED' ||
    s === 'HIGH'
  ) {
    return 'rose';
  }
  if (s === 'LIVE_ENABLED' || s === 'PRODUCTION' || s === 'REGULATED' || s === 'SHARED') {
    return 'cobalt';
  }
  return 'slate';
}

export function shortUrn(id?: string | null): string {
  if (!id) return '--';
  const raw = String(id).trim();
  const idx = raw.lastIndexOf(':');
  return idx >= 0 && idx + 1 < raw.length ? raw.slice(idx + 1) : raw;
}

export function formatEnumLabel(val?: string | null): string {
  if (!val) return '--';
  const s = String(val).trim();
  if (!s) return '--';
  if (s.length <= 4 && s === s.toUpperCase()) return s;
  return s
    .toLowerCase()
    .replace(/_/g, ' ')
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

export function formatUsd(val?: number | string | null): string {
  const num = typeof val === 'number' ? val : Number(val);
  if (!Number.isFinite(num)) return '$0.00';
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(num);
}

export function plural(count: number, singular: string, pluralWord?: string): string {
  return count === 1 ? `${count} ${singular}` : `${count} ${pluralWord || `${singular}s`}`;
}
