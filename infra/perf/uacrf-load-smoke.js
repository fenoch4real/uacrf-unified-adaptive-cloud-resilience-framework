import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  vus: 5,
  duration: '30s',
  thresholds: {
    // NFR-PRF-001: telemetry normalization + rule evaluation p95 <= 10s
    'http_req_duration{endpoint:telemetry_ingest}': ['p(95)<2000'],
    // NFR-PRF-002: interactive portal / API p95 <= 2s
    'http_req_duration{endpoint:portal_or_api}': ['p(95)<2000'],
    http_req_failed: ['rate<0.01']
  }
};

const EDGE_URL = __ENV.UACRF_EDGE_URL || 'http://localhost:8080';
const UX_URL = __ENV.UACRF_UX_URL || 'http://localhost:8081';
const TENANT_ID = '11111111-1111-7111-8111-111111111111';
const ENV_ID = '22222222-2222-7222-8222-222222222222';

export default function () {
  const telemetryRes = http.post(
    `${EDGE_URL}/v1/telemetry/events`,
    JSON.stringify({
      tenantId: TENANT_ID,
      environmentId: ENV_ID,
      subjectCanonicalId: 'urn:uacrf:svc:checkout',
      provider: 'OTEL',
      signalType: 'RUNTIME_METRIC',
      metricName: 'http.server.latency_p95_ms',
      value: 142.5,
      unit: 'ms',
      threshold: 250.0,
      severity: 'INFO',
      telemetrySource: 'OTEL_STREAM',
      dimensions: { region: 'us-east-1' }
    }),
    {
      headers: { 'Content-Type': 'application/json' },
      tags: { endpoint: 'telemetry_ingest' }
    }
  );
  check(telemetryRes, { 'telemetry ingested (200/202)': (r) => r.status === 200 || r.status === 202 });

  const uiRes = http.get(`${UX_URL}/settings/connections`, { tags: { endpoint: 'portal_or_api' } });
  check(uiRes, { 'portal page rendered (200)': (r) => r.status === 200 });

  sleep(0.5);
}
