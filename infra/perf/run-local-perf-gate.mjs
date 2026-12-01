// NFR-PRF-001 / NFR-PRF-002 Local Concurrent Load Gate Runner (Node 20+ native fetch)
// Verifies interactive portal latency p95 < 2000ms and error rate < 1% under concurrent load.

const TARGET_URL = process.env.UACRF_UX_URL || 'http://localhost:18081';
const CONCURRENCY = Number(process.env.CONCURRENCY || 10);
const TOTAL_REQUESTS = Number(process.env.TOTAL_REQUESTS || 100);
const ROUTES = ['/', '/control', '/settings/connections', '/settings/webhooks', '/experiments', '/dependencies'];

async function main() {
  const latencies = [];
  let errors = 0;
  let nextIdx = 0;

  async function worker() {
    while (true) {
      const i = nextIdx++;
      if (i >= TOTAL_REQUESTS) break;
      const route = ROUTES[i % ROUTES.length];
      const t0 = performance.now();
      try {
        const res = await fetch(`${TARGET_URL}${route}`);
        await res.arrayBuffer();
        if (res.status !== 200) errors++;
      } catch {
        errors++;
      }
      latencies.push(performance.now() - t0);
    }
  }

  const start = performance.now();
  await Promise.all(Array.from({ length: CONCURRENCY }, () => worker()));
  const totalMs = performance.now() - start;

  latencies.sort((a, b) => a - b);
  const p50 = latencies[Math.floor(latencies.length * 0.50)] || 0;
  const p95 = latencies[Math.floor(latencies.length * 0.95)] || 0;
  const p99 = latencies[Math.floor(latencies.length * 0.99)] || 0;
  const errorRate = errors / TOTAL_REQUESTS;

  const summary = {
    targetUrl: TARGET_URL,
    totalRequests: TOTAL_REQUESTS,
    concurrency: CONCURRENCY,
    totalWallMs: Number(totalMs.toFixed(1)),
    p50Ms: Number(p50.toFixed(2)),
    p95Ms: Number(p95.toFixed(2)),
    p99Ms: Number(p99.toFixed(2)),
    errorRate: Number(errorRate.toFixed(4)),
    nfrPrf002ThresholdMs: 2000,
    passed: p95 < 2000 && errorRate < 0.01
  };
  console.log(JSON.stringify(summary, null, 2));
  if (!summary.passed) process.exit(1);
}

main();
