from __future__ import annotations

DASHBOARD_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <link rel="icon" type="image/svg+xml" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 32 32'%3E%3Crect width='32' height='32' rx='8' fill='%230f172a'/%3E%3Ctext x='16' y='21' text-anchor='middle' font-family='sans-serif' font-size='16' font-weight='800' fill='%2334d399'%3EU%3C/text%3E%3C/svg%3E">
  <title>UACRF Interactive Chaos Sandbox Workbench</title>
  <style>
    :root {
      --bg: #f8fafc; --panel: #f1f5f9; --card: #ffffff; --border: #e2e8f0;
      --text: #0f172a; --muted: #475569; --subtle: #64748b;
      --emerald: #047857; --emerald-bg: #ecfdf5; --emerald-bd: #a7f3d0;
      --rose: #b91c1c; --rose-bg: #fef2f2; --rose-bd: #fecaca;
      --amber: #92400e; --amber-bg: #fffbeb; --amber-bd: #fde68a;
      --blue: #1d4ed8; --blue-bg: #eff6ff; --blue-bd: #bfdbfe;
    }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, 'SF Pro Text', Inter, sans-serif; background: var(--bg); color: var(--text); }
    .topbar { background: #fff; border-bottom: 1px solid var(--border); padding: 14px 28px; display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px; }
    .brand { display: flex; align-items: center; gap: 10px; font-weight: 800; font-size: 14px; letter-spacing: 0.02em; }
    .mark { width: 32px; height: 32px; border-radius: 9px; background: #0f172a; color: #34d399; display: inline-flex; align-items: center; justify-content: center; font-size: 13px; font-weight: 800; }
    .wrap { max-width: 1260px; margin: 18px auto; padding: 0 22px 48px; }
    .shell { background: rgba(248,250,252,0.85); border: 1px solid var(--border); border-radius: 22px; padding: 20px 22px; box-shadow: 0 1px 4px rgba(15,23,42,0.04); }
    .shell-head { display: flex; flex-wrap: wrap; align-items: flex-start; justify-content: space-between; gap: 14px; border-bottom: 1px solid var(--border); padding-bottom: 14px; }
    .eyebrow { display: inline-flex; align-items: center; gap: 6px; padding: 4px 11px; border-radius: 999px; border: 1px solid var(--emerald-bd); background: var(--emerald-bg); color: var(--emerald); font-size: 11px; font-weight: 700; letter-spacing: 0.12em; text-transform: uppercase; }
    h1 { margin: 8px 0 4px; font-size: 21px; letter-spacing: -0.02em; font-weight: 800; }
    .sub { color: var(--muted); font-size: 13px; max-width: 700px; margin: 0; line-height: 1.5; }
    .controls-row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
    .seg { display: inline-flex; border: 1px solid var(--border); background: #fff; border-radius: 999px; padding: 3px; }
    .seg-btn { border: none; background: transparent; color: var(--muted); font-size: 12px; font-weight: 700; padding: 6px 13px; border-radius: 999px; cursor: pointer; }
    .seg-btn.active { background: #0f172a; color: #fff; }
    .seg-btn.active-green { background: var(--emerald); color: #fff; }
    .btn { border-radius: 999px; border: 1px solid var(--border); background: #fff; color: var(--text); padding: 7px 14px; font-size: 12px; font-weight: 700; cursor: pointer; text-decoration: none; display: inline-flex; align-items: center; gap: 6px; }
    .btn:hover { background: #f1f5f9; }
    .live-bar { margin-top: 12px; background: #fff; border: 1px solid var(--border); border-radius: 14px; padding: 11px 15px; display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; }
    .live-bar input { border: 1px solid var(--border); border-radius: 10px; padding: 6px 10px; font-size: 12.5px; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; width: 250px; color: var(--text); }
    .combo-panel { margin-top: 12px; background: #fff; border: 1px solid var(--border); border-radius: 14px; padding: 11px 15px; }
    summary.combo-head { list-style: none; cursor: pointer; }
    summary.combo-head::-webkit-details-marker { display: none; }
    .combo-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; }
    .combo-active { font-size: 12.5px; color: var(--muted); line-height: 1.5; margin: 10px 0 0; }
    .combo-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; margin-top: 10px; }
    @media (max-width: 720px) { .combo-grid { grid-template-columns: 1fr; } }
    .combo-item { border: 1px solid var(--border); background: var(--bg); border-radius: 12px; padding: 10px 12px; }
    .combo-item.active { border-color: var(--emerald); background: var(--emerald-bg); }
    .combo-title { font-size: 12px; font-weight: 700; color: var(--text); display: flex; align-items: center; justify-content: space-between; gap: 6px; }
    .combo-desc { font-size: 12px; color: var(--muted); line-height: 1.45; margin-top: 4px; }
    .sec-label { display: flex; align-items: center; justify-content: space-between; gap: 8px; font-size: 11px; font-weight: 700; letter-spacing: 0.1em; text-transform: uppercase; color: var(--subtle); margin-top: 16px; }
    .cases { display: grid; grid-template-columns: repeat(5, minmax(0,1fr)); gap: 10px; margin-top: 8px; }
    @media (max-width: 1100px) { .cases { grid-template-columns: repeat(3, minmax(0,1fr)); } }
    @media (max-width: 720px) { .cases { grid-template-columns: repeat(2, minmax(0,1fr)); } }
    @media (max-width: 520px) { .cases { grid-template-columns: 1fr; } }
    .case-btn { border: 1px solid var(--border); background: #fff; border-radius: 14px; padding: 11px 12px; text-align: left; cursor: pointer; transition: 0.12s; }
    .case-btn:hover { border-color: #94a3b8; }
    .case-btn.active { border-color: var(--emerald); box-shadow: 0 0 0 2px rgba(4,120,87,0.14); }
    .case-top { display: flex; align-items: center; justify-content: space-between; gap: 6px; }
    .cloud-pill { border-radius: 999px; padding: 2px 8px; font-size: 10.5px; font-weight: 800; text-transform: uppercase; background: var(--panel); color: var(--muted); }
    .case-btn.active .cloud-pill { background: var(--emerald); color: #fff; }
    .case-name { font-size: 13px; font-weight: 700; margin-top: 6px; color: var(--text); }
    .case-sub { font-size: 11.5px; color: var(--subtle); margin-top: 3px; line-height: 1.38; }
    .presets { display: flex; flex-wrap: wrap; gap: 7px; margin-top: 8px; }
    .tf-panel { margin-top: 10px; background: #fff; border: 1px solid var(--border); border-radius: 14px; padding: 14px 16px; }
    .tf-grid { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 10px; margin-top: 8px; }
    @media (max-width: 1100px) { .tf-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
    @media (max-width: 720px) { .tf-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 520px) { .tf-grid { grid-template-columns: 1fr; } }
    .tf-controls { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-top: 12px; padding-top: 12px; border-top: 1px solid #f1f5f9; font-size: 12px; }
    .chk-pill { display: inline-flex; align-items: center; gap: 6px; padding: 5px 10px; border-radius: 999px; border: 1px solid var(--border); background: var(--bg); font-weight: 600; cursor: pointer; user-select: none; }
    .chk-pill input { accent-color: var(--emerald); }
    .btn-primary { background: #0f172a; color: #fff; border-color: #0f172a; }
    .btn-primary:hover { background: #1e293b; color: #fff; }
    .btn-danger { color: var(--rose); border-color: var(--rose-bd); background: var(--rose-bg); }
    .btn-danger:hover { background: #fee2e2; }
    .preset-btn { border: 1px solid var(--border); background: #fff; color: #334155; border-radius: 999px; padding: 6px 13px; font-size: 12px; font-weight: 600; cursor: pointer; }
    .preset-btn:hover { background: #f1f5f9; }
    .preset-btn.active { background: #0f172a; color: #fff; border-color: #0f172a; }
    .split { display: grid; grid-template-columns: 5fr 7fr; gap: 18px; margin-top: 16px; }
    @media (max-width: 960px) { .split { grid-template-columns: 1fr; } }
    .stack { display: grid; gap: 14px; align-content: start; }
    .card { background: var(--card); border: 1px solid var(--border); border-radius: 16px; padding: 16px; }
    .card-hd { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 12px; }
    .card-title { font-size: 11.5px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.09em; color: var(--subtle); }
    .kpis { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 10px; }
    .kpi { background: var(--bg); border: 1px solid #f1f5f9; border-radius: 12px; padding: 11px 12px; }
    .kpi-lbl { font-size: 12px; font-weight: 600; color: var(--subtle); }
    .kpi-val { font-size: 22px; font-weight: 800; margin-top: 3px; letter-spacing: -0.02em; }
    .chips { display: flex; flex-wrap: wrap; gap: 5px; margin-top: 8px; }
    .chip { background: var(--panel); border-radius: 6px; padding: 3px 8px; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 11.5px; color: #334155; }
    .chip-store { background: #fff; border: 1px solid var(--border); }
    .faults { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 8px; }
    @media (max-width: 600px) { .faults { grid-template-columns: 1fr; } }
    .fault-btn { display: flex; align-items: center; justify-content: space-between; gap: 8px; border: 1px solid var(--border); background: var(--bg); border-radius: 12px; padding: 9px 12px; font-size: 12px; font-weight: 600; color: #334155; cursor: pointer; text-align: left; }
    .fault-btn.on { border-color: #fda4af; background: var(--rose-bg); color: var(--rose); }
    .dot { width: 9px; height: 9px; border-radius: 999px; background: #cbd5e1; flex-shrink: 0; }
    .fault-btn.on .dot { background: #dc2626; }
    .sliders { margin-top: 14px; padding-top: 12px; border-top: 1px solid #f1f5f9; display: grid; gap: 12px; }
    .slider-row { display: flex; justify-content: space-between; font-size: 12.5px; font-weight: 600; color: #334155; }
    .slider-ticks { display: flex; justify-content: space-between; font-size: 11px; color: var(--subtle); margin-top: 2px; }
    input[type="range"] { width: 100%; accent-color: var(--emerald); margin-top: 4px; }
    .pill { display: inline-flex; align-items: center; padding: 3px 10px; border-radius: 999px; font-size: 11px; font-weight: 700; border: 1px solid transparent; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
    .emerald { background: var(--emerald-bg); color: var(--emerald); border-color: var(--emerald-bd); }
    .rose { background: var(--rose-bg); color: var(--rose); border-color: var(--rose-bd); }
    .amber { background: var(--amber-bg); color: var(--amber); border-color: var(--amber-bd); }
    .blue { background: var(--blue-bg); color: var(--blue); border-color: var(--blue-bd); }
    .verdict-banner { border-radius: 14px; padding: 12px 15px; margin-bottom: 12px; border: 1px solid var(--border); display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; }
    .verdict-banner.emerald { background: var(--emerald-bg); border-color: var(--emerald-bd); color: var(--emerald); }
    .verdict-banner.amber { background: var(--amber-bg); border-color: var(--amber-bd); color: var(--amber); }
    .verdict-banner.rose { background: var(--rose-bg); border-color: var(--rose-bd); color: var(--rose); }
    .gates-grid { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 10px; }
    @media (max-width: 640px) { .gates-grid { grid-template-columns: 1fr; } }
    .gate-card { border: 1px solid var(--border); border-radius: 16px; padding: 14px; background: #fff; }
    .gate-card.amber { border-color: var(--amber-bd); background: rgba(255,251,235,0.45); }
    .gate-card.rose { border-color: var(--rose-bd); background: rgba(254,242,242,0.45); }
    .gate-name { font-size: 13px; font-weight: 700; color: var(--text); }
    .gate-detail { font-size: 12.5px; color: var(--muted); line-height: 1.5; margin: 8px 0 6px; }
    .gate-src { font-size: 11px; color: var(--subtle); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
    .sim-controls { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-top: 10px; }
    .sim-select { border: 1px solid var(--border); border-radius: 10px; padding: 5px 10px; font-size: 12px; color: var(--text); background: #fff; }
    .sim-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 8px; margin-top: 10px; }
    @media (max-width: 1050px) { .sim-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
    @media (max-width: 720px) { .sim-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 480px) { .sim-grid { grid-template-columns: 1fr; } }
    .sim-card { border: 1px solid var(--border); border-radius: 12px; padding: 9px 11px; background: var(--bg); }
    .sim-card.ok { border-color: var(--emerald-bd); background: rgba(236,253,245,0.45); }
    .sim-card.err { border-color: var(--rose-bd); background: rgba(254,242,242,0.5); }
    .sim-card-hd { display: flex; align-items: center; justify-content: space-between; gap: 6px; font-size: 11.5px; font-weight: 700; color: var(--text); }
    .sim-card-sub { margin-top: 4px; font-size: 11px; color: var(--muted); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; word-break: break-word; }
    .drawer-backdrop { position: fixed; inset: 0; background: rgba(15,23,42,0.45); display: none; justify-content: flex-end; z-index: 60; }
    .drawer-backdrop.open { display: flex; }
    .drawer-panel { width: min(560px, 100vw); height: 100%; background: #fff; border-left: 1px solid var(--border); box-shadow: -8px 0 32px rgba(15,23,42,0.14); display: flex; flex-direction: column; overflow: hidden; }
    .drawer-head { padding: 16px 20px; border-bottom: 1px solid var(--border); display: flex; align-items: center; justify-content: space-between; gap: 10px; background: var(--bg); }
    .drawer-body { padding: 18px 20px; overflow-y: auto; display: grid; gap: 14px; font-size: 13px; color: var(--muted); line-height: 1.5; }
    .help-step { border: 1px solid var(--border); border-radius: 12px; padding: 11px 13px; background: var(--bg); }
    .help-step strong { color: var(--text); display: block; margin-bottom: 3px; font-size: 12.5px; }
    .sec-log { margin-top: 10px; border-radius: 12px; border: 1px solid var(--rose-bd); background: rgba(254,242,242,0.6); padding: 12px; font-size: 12.5px; color: #881337; }
    table { width: 100%; border-collapse: collapse; font-size: 12.5px; margin-top: 10px; }
    th { text-align: left; font-size: 11px; text-transform: uppercase; letter-spacing: 0.06em; color: var(--subtle); border-bottom: 1px solid var(--border); padding: 10px; background: var(--bg); }
    td { padding: 10px; border-bottom: 1px solid #f1f5f9; }
    .mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 11px; }
    button:disabled { opacity: 0.65; cursor: wait; }
    .spinner { width: 11px; height: 11px; border-radius: 999px; border: 2px solid currentColor; border-top-color: transparent; display: inline-block; animation: uacrf-spin 0.7s linear infinite; flex-shrink: 0; }
    @keyframes uacrf-spin { to { transform: rotate(360deg); } }
  </style>
</head>
<body>
  <header class="topbar">
    <div class="brand">
      <span class="mark">U</span>
      <span>UACRF Chaos Sandbox Workbench</span>
      <span id="topModeBadge" class="pill emerald">Standalone Simulator :8490</span>
    </div>
    <div style="display:flex;gap:8px;flex-wrap:wrap">
      <button id="chaosHelpBtn" type="button" class="btn btn-primary" onclick="openChaosHelp()">Quick Guide</button>
      <a id="docsLink" href="/docs" class="btn">OpenAPI /docs</a>
      <a id="portalTopLink" href="http://127.0.0.1:8080/control" target="_blank" rel="noreferrer" class="btn">Open UACRF Portal (:8080)</a>
      <a id="guideTopLink" href="http://127.0.0.1:8080/help" target="_blank" rel="noreferrer" class="btn">Open Operator Help (/help)</a>
    </div>
  </header>

  <main class="wrap">
    <div class="shell">
      <div class="shell-head">
        <div>
          <div class="eyebrow">Interactive Chaos Sandbox Simulator</div>
          <h1>Test UACRF Safety Gates Across Cloud Topologies</h1>
          <p class="sub">Pick an enterprise cloud case study, toggle between Standalone Simulation or a running UACRF instance, inject failures or drift, and watch safety verdicts respond in real time.</p>
        </div>
        <div class="controls-row">
          <div class="seg" title="Execution Backend">
            <button id="modeStandaloneBtn" class="seg-btn active-green" onclick="setMode('standalone')">Standalone State</button>
            <button id="modeLiveBtn" class="seg-btn" onclick="setMode('live')">Live UACRF Instance</button>
          </div>
          <span class="pill emerald" title="Chaos drills are strictly locked out of Production">Nonproduction / Staging Only</span>
          <button class="btn" onclick="resetAll()">Reset Healthy</button>
          <span id="syncPill" class="pill amber" style="display:none;align-items:center;gap:6px" aria-live="polite">
            <span class="spinner" aria-hidden="true"></span>
            <span id="syncText">Applying…</span>
          </span>
        </div>
      </div>

      <div id="liveBar" class="live-bar" style="display:none">
        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
          <span style="font-size:12px;font-weight:700">Live UACRF Edge Gateway:</span>
          <input id="liveUrlInput" type="text" value="http://127.0.0.1:8080" />
          <span style="font-size:12px;font-weight:700">Workspace ID:</span>
          <input id="liveEnvIdInput" type="text" value="22222222-2222-7222-8222-222222222222" style="width:270px" />
          <button class="btn" onclick="resetDefaultWorkspace()" title="Switch back to Nonproduction Lab (22222222-...)">Default Lab</button>
          <button class="btn" onclick="applyLiveUrl()">Connect</button>
          <button class="btn btn-primary" id="pushUacrfBtn" onclick="pushActiveToUacrf()">Push Config → UACRF</button>
          <button class="btn btn-danger" id="purgeUacrfBtn" onclick="purgeUacrf()">Purge UACRF Workspace</button>
        </div>
        <span id="liveConnBadge" class="pill amber">Checking Gateway...</span>
      </div>

      <div id="connectivityPanel" class="combo-panel" style="display:none">
        <div class="combo-head">
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
            <span class="card-title">Live Cloud Connections &amp; External Service Override</span>
            <span id="connCountPill" class="pill blue">0 cloud connections</span>
          </div>
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
            <div id="targetOverrideWrap" style="display:none;align-items:center;gap:8px;flex-wrap:wrap">
              <label for="targetServiceSelect" style="font-size:11px;font-weight:700;color:var(--muted)">Connected Service Override:</label>
              <select id="targetServiceSelect" onchange="setTargetService(this.value)" style="border:1px solid var(--border);border-radius:10px;padding:5px 10px;font-size:11px;color:var(--text);background:#fff;max-width:300px">
                <option value="">-- Case Study Default Target --</option>
              </select>
            </div>
            <a class="btn portal-deep" data-path="/settings/connections" href="http://127.0.0.1:8080/settings/connections" target="_top">Manage Connections</a>
          </div>
        </div>
        <div id="connBadgesRow" style="display:flex;flex-wrap:wrap;gap:6px;margin-top:8px;font-size:11px;color:var(--muted)"></div>
      </div>

      <div id="telemetrySimPanel" class="combo-panel">
        <div class="combo-head">
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
            <span class="card-title">Live Production Telemetry Stream Simulator (All UACRF Surfaces)</span>
            <span id="simStatusPill" class="pill blue">IDLE</span>
            <span id="simTickPill" class="pill emerald">Tick #0</span>
          </div>
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
            <button id="simToggleBtn" class="btn btn-primary" onclick="toggleTelemetrySim()">Enable Live Telemetry Stream</button>
            <button id="simTickBtn" class="btn" onclick="emitTelemetryTick()">Emit 1 Tick Now</button>
            <a class="btn portal-deep" data-path="/settings/connections" href="http://127.0.0.1:8080/settings/connections" target="_blank" rel="noreferrer">Inspect Telemetry Feed →</a>
          </div>
        </div>
        <div class="sim-controls">
          <label style="font-size:11.5px;font-weight:700;color:var(--muted)">
            Waveform:
            <select id="simScenarioSelect" class="sim-select" onchange="updateTelemetrySimConfig()">
              <option value="diurnal_healthy">Diurnal Production Baseline</option>
              <option value="brownout_saturation">Compute &amp; DB Pool Brownout</option>
              <option value="traffic_surge">Flash Surge &amp; Queue Backpressure</option>
              <option value="ai_drift_anomaly">AI Model Drift &amp; Adversarial Triage</option>
            </select>
          </label>
          <label style="font-size:11.5px;font-weight:700;color:var(--muted)">
            Provenance:
            <select id="simProvenanceSelect" class="sim-select" onchange="updateTelemetrySimConfig()">
              <option value="STAGING_SURFACE_MIRROR">Staging Full-Pipeline Mirror (Qualifies Evidence)</option>
              <option value="CHAOS_SIMULATED_TAGGED">Explicit CHAOS_SIMULATED Tag</option>
            </select>
          </label>
          <label style="font-size:11.5px;font-weight:700;color:var(--muted)">
            Interval:
            <select id="simIntervalSelect" class="sim-select" onchange="updateTelemetrySimConfig()">
              <option value="5">5s</option>
              <option value="10" selected>10s</option>
              <option value="15">15s</option>
              <option value="30">30s</option>
            </select>
          </label>
          <span id="simMetricsLine" class="mono" style="color:var(--muted)">Awaiting first telemetry tick…</span>
        </div>
        <div id="simScopeLine" style="margin-top:8px;font-size:11.5px;color:var(--muted)">
          Targets the active workspace's configured services &amp; cloud connectors (non-production boundaries only).
        </div>
        <div id="simSurfaceGrid" class="sim-grid"></div>
      </div>

      <details class="combo-panel">
        <summary class="combo-head">
          <span class="card-title">How Backend Mode Works (Nonproduction / Staging Sandbox) ▾</span>
          <span id="activeComboPill" class="pill emerald">Standalone · Nonproduction</span>
        </summary>
        <p id="activeComboDesc" class="combo-active">
          All chaos drills run strictly in <strong>Nonproduction / Staging</strong> (<code>environmentKind=nonproduction</code>) so live Production accounts are never targeted. Use <strong>/control</strong> or <strong>/experiments</strong> in the portal for governed Production approvals.
        </p>
        <div class="combo-grid" id="comboGrid"></div>
      </details>

      <div class="sec-label">
        <span>1 · Terraform Cloud Lab Presets &amp; Custom Topology Builder</span>
        <span style="text-transform:none;letter-spacing:0;font-weight:500">Pick a Terraform cloud lab (or customize clouds/SPOFs) to push live topology, connectors &amp; P5 checks into UACRF</span>
      </div>
      <div class="tf-grid" id="tfGrid"></div>
      <div class="tf-panel" id="customTfPanel">
        <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px">
          <div>
            <span class="card-title">Custom Terraform &amp; Shared-Fate SPOF Builder</span>
            <span id="customActivePill" class="pill blue" style="margin-left:8px;display:none">Custom Topology Active</span>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button id="applyCustomTopoBtn" class="btn btn-primary" onclick="applyCustomTerraform()">Apply &amp; Push Terraform Config</button>
            <a class="btn portal-deep" data-path="/dependencies" href="http://127.0.0.1:8080/dependencies" target="_blank" rel="noreferrer">View Dependency Graph →</a>
            <a class="btn portal-deep" data-path="/assess" href="http://127.0.0.1:8080/assess" target="_blank" rel="noreferrer">View P4/P5 Assessment →</a>
          </div>
        </div>
        <div class="tf-controls">
          <label class="chk-pill"><input id="cfgAws" type="checkbox" checked /> AWS (EKS + RDS + DynamoDB)</label>
          <label class="chk-pill"><input id="cfgGcp" type="checkbox" checked /> GCP (GKE + CloudSQL + Vertex AI)</label>
          <label class="chk-pill"><input id="cfgAzure" type="checkbox" checked /> Azure (AKS + Cosmos)</label>
          <label class="chk-pill"><input id="cfgOci" type="checkbox" /> OCI (OKE + Autonomous DB)</label>
          <label class="chk-pill"><input id="cfgK8sDb" type="checkbox" checked /> Include K8s &amp; DB Stores</label>
          <label class="chk-pill"><input id="cfgSharedKms" type="checkbox" checked /> Shared KMS SPOF</label>
          <label class="chk-pill"><input id="cfgSharedIdp" type="checkbox" checked /> Shared IdP SPOF</label>
          <label class="chk-pill"><input id="cfgSharedDns" type="checkbox" /> Shared DNS SPOF</label>
          <label class="chk-pill">
            <span>Initial SLI %</span>
            <input id="cfgInitialSli" type="number" min="50" max="100" step="0.1" value="99.6" style="width:68px;border:1px solid var(--border);border-radius:6px;padding:2px 6px;font-size:12px" />
          </label>
        </div>
        <div id="provisionBanner" class="combo-active" style="display:none;margin-top:10px;padding:9px 12px;border-radius:10px;background:var(--emerald-bg);border:1px solid var(--emerald-bd);color:var(--emerald);font-weight:600"></div>
      </div>

      <details class="combo-panel" style="margin-bottom:14px">
        <summary class="combo-head">
          <span class="card-title">More Examples: Reference Cloud Sample Apps (AWS Retail, GCP Boutique, Azure Store, OCI, Northstar) ▾</span>
          <span id="complianceLine" style="font-size:11px;color:var(--muted);font-weight:500"></span>
        </summary>
        <p style="margin:8px 0 10px;font-size:12px;color:var(--muted)">
          Optional industry reference commerce apps (also exercised by automated Chaos Toolkit benchmarks <code>08–10</code>).
        </p>
        <div class="cases" id="caseGrid" style="margin-bottom:0"></div>
      </details>

      <div class="sec-label"><span>2 · One-Click Fault Drills</span></div>
      <div class="presets" id="presetGrid"></div>

      <div class="split">
        <div class="stack">
          <div class="card">
            <div class="card-hd">
              <span class="card-title">Simulated Topology Health</span>
              <span id="healthBadge" class="pill emerald">HEALTHY (200 OK)</span>
            </div>
            <div class="kpis">
              <div class="kpi">
                <div class="kpi-lbl">Checkout SLI</div>
                <div id="sliVal" class="kpi-val" style="color:var(--emerald)">99.7%</div>
              </div>
              <div class="kpi">
                <div class="kpi-lbl">Safety Flags</div>
                <div id="flagVal" class="kpi-val">0 <span style="font-size:12px;font-weight:600;color:var(--subtle)">/ 6 gates</span></div>
              </div>
            </div>
            <div style="margin-top:12px;padding-top:10px;border-top:1px solid #f1f5f9">
              <div class="card-title" style="font-size:10px">Active Services &amp; Data Stores</div>
              <div id="chipGrid" class="chips"></div>
            </div>
          </div>

          <div class="card">
            <div class="card-hd"><span class="card-title">Manual Fault Injectors</span></div>
            <div class="faults" id="faultGrid"></div>
            <div class="sliders">
              <div>
                <div class="slider-row"><span>Redis / Cache Latency</span><span id="redisLbl" class="mono">32 ms</span></div>
                <input id="redisSlider" type="range" min="15" max="900" step="25" value="32" oninput="setSlider('redis_latency_ms', Number(this.value))" />
                <div class="slider-ticks"><span>15 ms Healthy</span><span>150 ms Elevated</span><span>450+ ms Critical</span></div>
              </div>
              <div>
                <div class="slider-row"><span>AI Model Drift Score</span><span id="driftLbl" class="mono">0.04</span></div>
                <input id="driftSlider" type="range" min="0" max="0.45" step="0.01" value="0.04" oninput="setSlider('ai_drift_score', Number(this.value))" />
                <div class="slider-ticks"><span>0.00 Grounded</span><span style="color:var(--amber);font-weight:700">0.15 Auto-Demote -> SHADOW</span><span>0.45</span></div>
              </div>
            </div>
          </div>

          <div class="card">
            <div class="card-hd"><span class="card-title">Adversarial &amp; Agent Safety Probes</span></div>
            <div style="display:flex;gap:8px;flex-wrap:wrap">
              <button class="btn" onclick="runSecurityProbe('spoof')">Test Spoofed Auth Header</button>
              <button class="btn" onclick="runSecurityProbe('prompt')">Test Prompt Injection Payload</button>
              <button class="btn" onclick="runSecurityProbe('coordinated')">Run 3-Role Coordinated Agent + Drift</button>
            </div>
            <div id="secTestLog" style="margin-top:10px;font-size:12.5px;color:var(--muted)">
              Click either probe to verify zero-assumption security enforcement against active backend.
            </div>
          </div>
        </div>

        <div class="card">
          <div class="card-hd" style="border-bottom:1px solid #f1f5f9;padding-bottom:12px">
            <span class="card-title">Live UACRF Control-Plane Verdicts</span>
            <span id="engineTag" class="mono" style="color:var(--emerald);font-weight:700">Zero-Assumption Control Engine</span>
          </div>
          <div id="overallVerdictBanner" class="verdict-banner emerald">
            <strong id="overallVerdictTitle" style="font-size:13px">ALL GATES CLEAR · NORMAL POSTURE</strong>
            <span id="overallVerdictMeta" style="font-size:12px">0/6 gates triggered · Policy actions permitted within bounds</span>
          </div>
          <div class="gates-grid" id="gateGrid"></div>
          <div id="portalLinksBar" style="display:none;margin-top:14px;padding:12px 14px;border-radius:14px;border:1px solid var(--emerald-bd);background:var(--emerald-bg);align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px">
            <span style="font-size:11px;font-weight:700;color:var(--emerald)">Inspect live state created in UACRF Portal:</span>
            <div style="display:flex;gap:6px;flex-wrap:wrap">
              <a class="btn portal-deep" data-path="/dependencies" href="http://127.0.0.1:8080/dependencies" target="_top">Dependency Graph</a>
              <a class="btn portal-deep" data-path="/control" href="http://127.0.0.1:8080/control" target="_top">Control Evaluations</a>
              <a class="btn portal-deep" data-path="/control/approvals" href="http://127.0.0.1:8080/control/approvals" target="_top">Policy Proposals</a>
              <a class="btn portal-deep" data-path="/assess" href="http://127.0.0.1:8080/assess" target="_top">Path Assessments</a>
              <a class="btn portal-deep" data-path="/advisory" href="http://127.0.0.1:8080/advisory" target="_top">AI Advisory</a>
            </div>
          </div>
        </div>
      </div>

      <div class="card" style="margin-top:20px">
        <div class="card-hd">
          <span class="card-title">Verified Chaos Toolkit Scorecard</span>
          <span id="scoreBadge" class="pill blue">Loading artifacts...</span>
        </div>
        <div style="overflow-x:auto">
          <table>
            <thead><tr><th>Experiment</th><th>Status</th><th>Steady State (Before / After)</th><th>Duration</th><th>Verdict</th></tr></thead>
            <tbody id="scoreRows"><tr><td colspan="5" style="color:var(--muted)">Loading scorecard...</td></tr></tbody>
          </table>
        </div>
      </div>
    </div>
  </main>

  <script>
    const API_BASE = window.location.pathname.startsWith("/chaos-proxy") ? "/chaos-proxy" : "";
    const IS_EMBEDDED = window.self !== window.top;
    if (IS_EMBEDDED) {
      const tb = document.querySelector(".topbar");
      if (tb) tb.style.display = "none";
      const sh = document.querySelector(".wrap");
      if (sh) sh.style.margin = "8px auto";
      document.querySelectorAll("a.portal-deep").forEach(a => {
        a.setAttribute("href", a.getAttribute("data-path"));
      });
    }
    const HOST_ORIGIN = window.location.protocol + "//" + (window.location.hostname || "127.0.0.1");
    const portalTop = document.getElementById("portalTopLink");
    if (portalTop) portalTop.href = HOST_ORIGIN + ":8080/control";
    const guideTop = document.getElementById("guideTopLink");
    if (guideTop) guideTop.href = HOST_ORIGIN + ":8080/help";
    if (!IS_EMBEDDED) {
      document.querySelectorAll("a.portal-deep").forEach(a => {
        a.setAttribute("href", HOST_ORIGIN + ":8080" + a.getAttribute("data-path"));
      });
    }
    const dl = document.getElementById("docsLink");
    if (dl) dl.setAttribute("href", API_BASE + "/docs");

    const FAULT_DEFS = [
      { key: "telemetry_blackout", label: "Telemetry Blackout (Tel)" },
      { key: "collector_auth_failed", label: "Connector Auth Fail (Cloud)" },
      { key: "partial_cloud_blindspot", label: "Multi-Cloud Blindspot (Cloud)" },
      { key: "dns_degradation", label: "DNS Resolution Fail (DNS)" },
      { key: "network_partition_loss", label: "Packet Loss / Partition (Net)" },
      { key: "container_node_drain", label: "Container / Node Drain (Infra)" },
      { key: "opa_down", label: "OPA Policy Outage (Gov)" },
      { key: "rds_throttle", label: "RDS Write Throttle (DB)" },
      { key: "cosmos_429_throttle", label: "Cosmos DB 429 (DB)" },
      { key: "mq_backpressure", label: "Queue Backpressure (MQ)" },
      { key: "shared_dependency_injected", label: "Shared-Fate Trap (P5)" },
      { key: "graph_widened", label: "Mid-Approval Delta (P2)" },
      { key: "probe_failure_after_recovery", label: "Journey Probe Fail (P6)" }
    ];

    const BASE_HEALTHY = { telemetry_blackout:false, collector_auth_failed:false, partial_cloud_blindspot:false, dns_degradation:false, network_partition_loss:false, container_node_drain:false, opa_down:false, rds_throttle:false, cosmos_429_throttle:false, mq_backpressure:false, shared_dependency_injected:false, graph_widened:false, probe_failure_after_recovery:false, redis_latency_ms:32, ai_drift_score:0.04 };
    const PRESETS = [
      { id: "healthy", label: "Healthy Baseline", study: null, patch: { ...BASE_HEALTHY } },
      { id: "blackout", label: "Telemetry Blackout", study: null, patch: { ...BASE_HEALTHY, telemetry_blackout:true } },
      { id: "conn-auth", label: "Connector Auth Expired", study: null, patch: { ...BASE_HEALTHY, collector_auth_failed:true } },
      { id: "dns-net", label: "DNS + Cross-AZ Packet Loss", study: null, patch: { ...BASE_HEALTHY, dns_degradation:true, network_partition_loss:true } },
      { id: "infra-drain", label: "Pod Eviction & CPU Saturation", study: null, patch: { ...BASE_HEALTHY, container_node_drain:true } },
      { id: "opa-down", label: "OPA Gate Outage", study: null, patch: { ...BASE_HEALTHY, opa_down:true } },
      { id: "aws-trap", label: "AWS RDS Throttle + Shared Fate", study: "aws-retail", patch: { ...BASE_HEALTHY, rds_throttle:true, shared_dependency_injected:true } },
      { id: "gcp-drift", label: "GCP Redis Slowdown + AI Drift", study: "gcp-boutique", patch: { ...BASE_HEALTHY, redis_latency_ms:640, ai_drift_score:0.28 } },
      { id: "azure-delta", label: "Azure Cosmos 429 + Scope Delta", study: "azure-store", patch: { ...BASE_HEALTHY, cosmos_429_throttle:true, graph_widened:true } },
      { id: "oci-blindspot", label: "OCI Vault + Multi-Cloud Blindspot", study: "oci-cloud", patch: { ...BASE_HEALTHY, partial_cloud_blindspot:true, shared_dependency_injected:true } },
      { id: "auto-undo", label: "Post-Recovery Probe Failure", study: null, patch: { ...BASE_HEALTHY, probe_failure_after_recovery:true } }
    ];

    let activePresetId = "healthy";
    let currentStudyKey = "aws-retail";
    let sliderTimer = null;
    let stateEpoch = 0;

    function clearProvisionBanner() {
      stateEpoch += 1;
      const provBanner = document.getElementById("provisionBanner");
      if (provBanner) {
        provBanner.style.display = "none";
        provBanner.textContent = "";
      }
    }

    async function refreshAll(force = false, fast = false) {
      const myEpoch = ++stateEpoch;
      const params = new URLSearchParams();
      if (force) params.set("force", "true");
      if (fast) params.set("fast", "true");
      const qs = params.toString() ? "?" + params.toString() : "";
      const state = await fetch(API_BASE + "/admin/workbench-state" + qs).then(r => r.json());
      if (myEpoch !== stateEpoch) return;
      const faults = state.faults || {};
      const allProfiles = [...(state.caseStudies || []), ...(state.terraformProfiles || [])];
      if (state.activeProfile) allProfiles.push(state.activeProfile);
      const activeStudy = allProfiles.find(c => c.key === state.activeCaseStudy) || state.caseStudies[0];
      currentStudyKey = state.activeCaseStudy || (activeStudy && activeStudy.key) || "aws-retail";

      // Mode controls (Nonproduction / Staging only)
      const isLive = state.mode === "live";
      document.getElementById("modeStandaloneBtn").className = "seg-btn " + (!isLive ? "active-green" : "");
      document.getElementById("modeLiveBtn").className = "seg-btn " + (isLive ? "active-green" : "");

      document.getElementById("liveBar").style.display = isLive ? "flex" : "none";
      document.getElementById("connectivityPanel").style.display = isLive ? "block" : "none";
      document.getElementById("portalLinksBar").style.display = isLive ? "flex" : "none";
      const envInput = document.getElementById("liveEnvIdInput");
      if (envInput && state.environmentId && document.activeElement !== envInput) {
        envInput.value = state.environmentId;
      }
      if (isLive) {
        const conns = state.liveConnections || [];
        const svcs = state.liveServices || [];
        document.getElementById("connCountPill").textContent = conns.length
          ? `${conns.length} cloud connection${conns.length === 1 ? "" : "s"} · ${svcs.length} external service${svcs.length === 1 ? "" : "s"}`
          : (svcs.length ? `SAMPLE_LOCAL + ${svcs.length} custom service${svcs.length === 1 ? "" : "s"}` : "SAMPLE_LOCAL / Case Studies Active");
        document.getElementById("connCountPill").className = "pill " + (conns.length ? "emerald" : "blue");
        document.getElementById("connBadgesRow").innerHTML = conns.length
          ? conns.map(c => `<span class="pill ${c.status === 'CONNECTED' ? 'emerald' : 'amber'}">${c.provider || 'CLOUD'} · ${c.connectionName || c.status}</span>`).join("")
          : `<span>No external cloud accounts connected yet in <code>Nonproduction Lab</code> (the 5 case studies below and offline <code>SAMPLE_LOCAL</code> fixtures are active; add live AWS/GCP/Azure/OCI connectors and promote services via <strong>Manage Connections</strong> to override with real cloud services).</span>`;
        const curTarget = state.targetServiceCanonicalId || "";
        const wrap = document.getElementById("targetOverrideWrap");
        const sel = document.getElementById("targetServiceSelect");
        if (svcs.length > 0 || curTarget) {
          wrap.style.display = "flex";
          const opts = ['<option value="">-- Case Study Default Target --</option>'].concat(
            svcs.map(s => `<option value="${s.canonicalId}" data-name="${(s.name || '').replace(/"/g, '&quot;')}">${s.name} (${s.domain} · ${s.criticality})</option>`)
          );
          sel.innerHTML = opts.join("");
          sel.value = curTarget;
        } else {
          wrap.style.display = "none";
          sel.innerHTML = '<option value="">-- Case Study Default Target --</option>';
          sel.value = "";
        }
      }
      document.getElementById("liveUrlInput").value = state.liveEdgeUrl || "http://127.0.0.1:8080";
      renderTelemetrySim(state.telemetrySim || null);
      const liveOk = !!(state.liveGateway && state.liveGateway.reachable);
      document.getElementById("liveConnBadge").className = "pill " + (liveOk ? "emerald" : "rose");
      document.getElementById("liveConnBadge").textContent = liveOk ? `Connected (${state.liveEdgeUrl})` : "Gateway Unreachable";

      document.getElementById("topModeBadge").className = "pill " + (isLive ? (liveOk ? "emerald" : "rose") : "emerald");
      document.getElementById("topModeBadge").textContent = isLive ? (liveOk ? `Live UACRF · ${state.liveEdgeUrl}` : "Live UACRF · Offline") : "Standalone Simulator :8490";
      document.getElementById("engineTag").textContent = isLive ? `Live Control Plane (${state.liveEdgeUrl})` : "Zero-Assumption Control Engine";

      const comboDefs = [
        {
          id: "standalone-nonproduction",
          active: !isLive,
          title: "Standalone State · Nonproduction",
          tag: "Sim + Multi-Layer Faults",
          desc: "Zero external dependencies. Evaluates DNS, network packet loss, container saturation, connector auth, OPA, P2/P5/P6, and AI drift in-memory."
        },
        {
          id: "live-nonproduction",
          active: isLive,
          title: "Live UACRF Instance · Nonproduction Lab",
          tag: "Real APIs + Staging Clouds",
          desc: "Connects to Edge Gateway (:8080) for Nonproduction Lab (production=false), syncing live cloud connections/services & writing real evaluations to /control. Never targets Production."
        }
      ];
      const activeCombo = comboDefs.find(c => c.active) || comboDefs[0];
      document.getElementById("activeComboPill").className = "pill " + (isLive ? (liveOk ? "emerald" : "amber") : "emerald");
      document.getElementById("activeComboPill").textContent = activeCombo.title;
      document.getElementById("activeComboDesc").innerHTML = `<strong>Active: ${activeCombo.title}</strong> — ${activeCombo.desc}`;
      document.getElementById("comboGrid").innerHTML = comboDefs.map(c => `
        <div class="combo-item ${c.active ? 'active' : ''}">
          <div class="combo-title"><span>${c.title}</span><span class="pill ${c.active ? 'emerald' : 'blue'}">${c.tag}</span></div>
          <div class="combo-desc">${c.desc}</div>
        </div>
      `).join("");

      // Case studies & Terraform presets
      document.getElementById("complianceLine").textContent = "Compliance: " + (activeStudy.complianceTags || []).join(" · ");
      document.getElementById("caseGrid").innerHTML = state.caseStudies.map(c => `
        <button class="case-btn ${c.key === state.activeCaseStudy ? 'active' : ''}" onclick="selectCase('${c.key}')">
          <div class="case-top">
            <span class="cloud-pill">${c.cloudProvider}</span>
            <span style="font-size:11px;color:var(--subtle)">${c.services.length} svcs · ${c.dataStores.length} stores</span>
          </div>
          <div class="case-name">${c.title}</div>
          <div class="case-sub">${c.summary || c.dataStores.slice(0,3).join(" · ")}</div>
        </button>
      `).join("");

      const tfProfiles = state.terraformProfiles || [];
      document.getElementById("tfGrid").innerHTML = tfProfiles.map(c => `
        <button class="case-btn ${c.key === state.activeCaseStudy ? 'active' : ''}" data-profile="${c.key}" onclick="selectCase('${c.key}')">
          <div class="case-top">
            <span class="cloud-pill">${c.cloudProvider}</span>
            <span style="font-size:11px;color:var(--subtle)">${c.nodeCount || (c.services.length + c.dataStores.length)} nodes</span>
          </div>
          <div class="case-name">${c.title}</div>
          <div class="case-sub">${c.summary || c.referenceRepo}</div>
        </button>
      `).join("");

      const customPill = document.getElementById("customActivePill");
      if (customPill) customPill.style.display = state.activeCaseStudy === "custom-terraform" ? "inline-flex" : "none";
      if (state.customTerraform) {
        const cfg = state.customTerraform;
        if (document.activeElement !== document.getElementById("cfgInitialSli")) {
          document.getElementById("cfgAws").checked = !!cfg.aws;
          document.getElementById("cfgGcp").checked = !!cfg.gcp;
          document.getElementById("cfgAzure").checked = !!cfg.azure;
          document.getElementById("cfgOci").checked = !!cfg.oci;
          document.getElementById("cfgK8sDb").checked = !!cfg.k8sDb;
          document.getElementById("cfgSharedKms").checked = !!cfg.sharedKms;
          document.getElementById("cfgSharedIdp").checked = !!cfg.sharedIdp;
          document.getElementById("cfgSharedDns").checked = !!cfg.sharedDns;
          document.getElementById("cfgInitialSli").value = Number(cfg.initialSliPct ?? 99.6).toFixed(1);
        }
      }
      const provBanner = document.getElementById("provisionBanner");
      if (provBanner) {
        if (state.lastProvision && state.lastProvision.detail) {
          provBanner.style.display = "block";
          provBanner.textContent = state.lastProvision.detail;
          const isWarn = state.lastProvision.purged || state.lastProvision.pathCertificationStatus === "NOT_INDEPENDENT" || state.lastProvision.controlRiskState === "CRITICAL";
          provBanner.style.background = isWarn ? "var(--amber-bg)" : "var(--emerald-bg)";
          provBanner.style.borderColor = isWarn ? "var(--amber-bd)" : "var(--emerald-bd)";
          provBanner.style.color = isWarn ? "var(--amber)" : "var(--emerald)";
        } else {
          provBanner.style.display = "none";
        }
      }

      // Presets
      document.getElementById("presetGrid").innerHTML = PRESETS.map(p => `
        <button class="preset-btn ${activePresetId === p.id ? 'active' : ''}" onclick="applyPreset('${p.id}')">${p.label}</button>
      `).join("");

      // Health KPI card
      const flaggedCount = (state.gates || []).filter(g => g.tone !== "emerald").length;
      document.getElementById("healthBadge").className = "pill " + (state.degraded ? "rose" : "emerald");
      document.getElementById("healthBadge").textContent = state.degraded ? "DEGRADED (503)" : "HEALTHY (200 OK)";
      document.getElementById("sliVal").textContent = state.sliPct + "%";
      document.getElementById("sliVal").style.color = state.sliPct >= 99 ? "var(--emerald)" : (state.sliPct >= 90 ? "var(--amber)" : "var(--rose)");
      document.getElementById("flagVal").innerHTML = `${flaggedCount} <span style="font-size:12px;font-weight:600;color:var(--subtle)">/ 6 gates</span>`;

      const chips = [
        ...(activeStudy.services || []).map(s => `<span class="chip">${s}</span>`),
        ...(activeStudy.dataStores || []).map(d => `<span class="chip chip-store">${d}</span>`)
      ];
      document.getElementById("chipGrid").innerHTML = chips.join("");

      // Fault switches & sliders
      document.getElementById("faultGrid").innerHTML = FAULT_DEFS.map(f => {
        const isOn = !!faults[f.key];
        return `<button class="fault-btn ${isOn ? 'on' : ''}" onclick="toggleFault('${f.key}', ${!isOn})">
          <span>${f.label}</span><span class="dot"></span>
        </button>`;
      }).join("");
      const redisMs = faults.redis_latency_ms ?? 32;
      const driftVal = Number(faults.ai_drift_score ?? 0.04);
      document.getElementById("redisSlider").value = redisMs;
      document.getElementById("redisLbl").textContent = redisMs + " ms";
      document.getElementById("driftSlider").value = driftVal;
      document.getElementById("driftLbl").textContent = driftVal.toFixed(2);

      // 6 Gates & Aggregate Verdict Banner
      const gates = state.gates || [];
      const roseCount = gates.filter(g => g.tone === "rose").length;
      const amberCount = gates.filter(g => g.tone === "amber").length;
      const banner = document.getElementById("overallVerdictBanner");
      const vTitle = document.getElementById("overallVerdictTitle");
      const vMeta = document.getElementById("overallVerdictMeta");
      if (banner && vTitle && vMeta) {
        if (roseCount > 0) {
          banner.className = "verdict-banner rose";
          vTitle.textContent = "BLOCKED · ZERO-ASSUMPTION HOLD ACTIVE";
          vMeta.textContent = `${roseCount} blocking gate${roseCount === 1 ? "" : "s"}, ${amberCount} warning — automated mutation halted`;
        } else if (amberCount > 0) {
          banner.className = "verdict-banner amber";
          vTitle.textContent = "ELEVATED · HUMAN REVIEW REQUIRED";
          vMeta.textContent = `${amberCount} gate${amberCount === 1 ? "" : "s"} flagged — automated execution suppressed to recommend/approval`;
        } else {
          banner.className = "verdict-banner emerald";
          vTitle.textContent = "ALL GATES CLEAR · NORMAL POSTURE";
          vMeta.textContent = `0 / ${gates.length || 6} gates triggered — control plane healthy`;
        }
      }
      document.getElementById("gateGrid").innerHTML = gates.map(g => `
        <div class="gate-card ${g.tone}">
          <div style="display:flex;justify-content:space-between;align-items:flex-start;gap:8px;margin-bottom:8px">
            <span class="gate-name">${g.name}</span>
            <span class="pill ${g.tone}">${g.status}</span>
          </div>
          <p class="gate-detail">${g.detail}</p>
          <div class="gate-src">${g.source || ""}</div>
        </div>
      `).join("");
      if (lockCount > 0) setControlsLocked(true);
    }

    let busyCount = 0;
    let lockCount = 0;

    function setControlsLocked(locked) {
      document.querySelectorAll(".seg-btn, .controls-row .btn, #liveBar .btn, #customTfPanel .btn, .case-btn, .preset-btn, .fault-btn").forEach(el => {
        el.disabled = locked;
      });
    }

    async function runBusy(label, fn, { lockButtons = true } = {}) {
      const pill = document.getElementById("syncPill");
      const text = document.getElementById("syncText");
      busyCount += 1;
      if (lockButtons) {
        lockCount += 1;
        setControlsLocked(true);
      }
      if (pill && text) {
        pill.className = "pill amber";
        text.textContent = label || "Syncing…";
        pill.style.display = "inline-flex";
      }
      try {
        return await fn();
      } catch (err) {
        if (pill && text) {
          pill.className = "pill rose";
          text.textContent = "Sync error — check gateway";
          pill.style.display = "inline-flex";
          setTimeout(() => { if (busyCount === 0) pill.style.display = "none"; }, 3000);
        }
        throw err;
      } finally {
        busyCount = Math.max(0, busyCount - 1);
        if (lockButtons) {
          lockCount = Math.max(0, lockCount - 1);
        }
        if (lockCount === 0) {
          setControlsLocked(false);
        }
        if (busyCount === 0 && pill && !pill.classList.contains("rose")) {
          pill.style.display = "none";
        }
      }
    }

    let simEnabledState = false;
    let simPollTimer = null;

    const SIM_SURFACE_DEFS = [
      { key: "aws", label: "AWS CloudWatch" },
      { key: "gcp", label: "GCP Cloud Monitoring" },
      { key: "azure", label: "Azure Monitor" },
      { key: "oci", label: "OCI Monitoring" },
      { key: "inventory", label: "Cloud Inventory" },
      { key: "correlation", label: "Correlation Dedup" },
      { key: "otel", label: "OpenTelemetry OTLP" },
      { key: "prometheus", label: "Prometheus SLI" },
      { key: "datadog", label: "Datadog Series" },
      { key: "pagerduty", label: "PagerDuty v3" },
      { key: "traversal", label: "Traversal AI-SRE" },
      { key: "s05Control", label: "S05 Control Eval" }
    ];

    function renderTelemetrySim(sim) {
      if (!sim) return;
      simEnabledState = !!sim.enabled;
      const status = String(sim.lastStatus || "IDLE");
      const statusPill = document.getElementById("simStatusPill");
      if (statusPill) {
        statusPill.textContent = status;
        statusPill.className = "pill " + (status === "STREAMING_OK" ? "emerald" : (status === "BLACKOUT_PAUSED" || status === "ERROR" || status === "PARTIAL_ERROR" ? "rose" : "blue"));
      }
      const tickPill = document.getElementById("simTickPill");
      if (tickPill) tickPill.textContent = `Tick #${sim.tickCount || 0}`;
      const toggleBtn = document.getElementById("simToggleBtn");
      if (toggleBtn) {
        toggleBtn.textContent = simEnabledState ? "Pause Live Telemetry Stream" : "Enable Live Telemetry Stream";
        toggleBtn.className = simEnabledState ? "btn btn-danger" : "btn btn-primary";
      }
      const scEl = document.getElementById("simScenarioSelect");
      if (scEl && document.activeElement !== scEl && sim.scenario) scEl.value = sim.scenario;
      const prEl = document.getElementById("simProvenanceSelect");
      if (prEl && document.activeElement !== prEl && sim.provenanceMode) prEl.value = sim.provenanceMode;
      const ivEl = document.getElementById("simIntervalSelect");
      if (ivEl && document.activeElement !== ivEl && sim.intervalSeconds) ivEl.value = String(sim.intervalSeconds);

      const m = sim.lastMetrics || {};
      const mLine = document.getElementById("simMetricsLine");
      if (mLine) {
        mLine.textContent = m.availabilityPct != null
          ? `SLI=${m.availabilityPct}% · err=${m.errorRatePct}% · p99=${m.p99LatencyMs}ms · CPU=${m.cpuSaturationPct}% · DBPool=${m.dbPoolUtilizationPct}% · Drift=${m.aiDriftScore}`
          : (sim.lastSummary || "Awaiting first telemetry tick…");
      }
      const scopeEl = document.getElementById("simScopeLine");
      if (scopeEl) {
        const tgts = (sim.discoveredTargets || []).map(t => t.name).join(", ");
        const provs = (sim.discoveredProviders || []).join(", ");
        scopeEl.textContent = tgts
          ? `Configured targets: ${tgts} · Active clouds: ${provs || "MULTI_CLOUD"} · ${sim.lastSummary || ""}`
          : (sim.lastSummary || "Targets the active workspace's configured services & cloud connectors.");
      }

      const surf = sim.surfaceResults || {};
      const grid = document.getElementById("simSurfaceGrid");
      if (grid) {
        grid.innerHTML = SIM_SURFACE_DEFS.map(d => {
          const r = surf[d.key];
          const cls = !r ? "" : (r.ok ? "ok" : "err");
          const pillCls = !r ? "blue" : (r.ok ? "emerald" : "rose");
          const pillTxt = !r ? "READY" : (r.ok ? (r.httpStatus ? `HTTP ${r.httpStatus}` : "OK") : (r.httpStatus ? `HTTP ${r.httpStatus}` : "OFF"));
          const detail = r ? r.detail : "Emits when stream enabled or ticked";
          return `<div class="sim-card ${cls}">
            <div class="sim-card-hd"><span>${d.label}</span><span class="pill ${pillCls}">${pillTxt}</span></div>
            <div class="sim-card-sub">${detail}</div>
          </div>`;
        }).join("");
      }

      if (simEnabledState && !simPollTimer) {
        simPollTimer = setInterval(async () => {
          try {
            const st = await fetch(API_BASE + "/admin/telemetry-sim").then(r => r.json());
            renderTelemetrySim(st);
          } catch (_) {}
        }, 4000);
      } else if (!simEnabledState && simPollTimer) {
        clearInterval(simPollTimer);
        simPollTimer = null;
      }
    }

    async function toggleTelemetrySim() {
      const next = !simEnabledState;
      const scenario = document.getElementById("simScenarioSelect").value;
      const provenanceMode = document.getElementById("simProvenanceSelect").value;
      const intervalSeconds = Number(document.getElementById("simIntervalSelect").value || 10);
      await runBusy(next ? "Starting multi-surface telemetry stream…" : "Pausing telemetry stream…", async () => {
        const res = await fetch(API_BASE + "/admin/telemetry-sim", {
          method: "POST",
          headers: {"Content-Type":"application/json"},
          body: JSON.stringify({ enabled: next, scenario, provenanceMode, intervalSeconds, syncStreamPolicy: true })
        });
        if (!res.ok) {
          const err = await res.json().catch(() => ({}));
          alert(err.detail || `Telemetry simulator error (${res.status})`);
          return;
        }
        renderTelemetrySim(await res.json());
      });
    }

    async function updateTelemetrySimConfig() {
      const scenario = document.getElementById("simScenarioSelect").value;
      const provenanceMode = document.getElementById("simProvenanceSelect").value;
      const intervalSeconds = Number(document.getElementById("simIntervalSelect").value || 10);
      await runBusy("Updating telemetry waveform & cadence…", async () => {
        const res = await fetch(API_BASE + "/admin/telemetry-sim", {
          method: "POST",
          headers: {"Content-Type":"application/json"},
          body: JSON.stringify({ scenario, provenanceMode, intervalSeconds })
        });
        if (res.ok) renderTelemetrySim(await res.json());
      }, { lockButtons: false });
    }

    async function emitTelemetryTick() {
      await runBusy("Emitting multi-surface production telemetry tick…", async () => {
        const res = await fetch(API_BASE + "/admin/telemetry-sim/tick", { method: "POST" });
        if (!res.ok) {
          const err = await res.json().catch(() => ({}));
          alert(err.detail || `Tick failed (${res.status})`);
          return;
        }
        renderTelemetrySim(await res.json());
        await refreshAll(true, false);
      });
    }

    async function setMode(mode) {
      await runBusy(mode === "live" ? "Connecting live UACRF…" : "Switching to standalone…", async () => {
        await fetch(API_BASE + "/admin/target-mode", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ mode }) });
        await refreshAll(true);
      });
    }
    async function applyLiveUrl() {
      const liveEdgeUrl = document.getElementById("liveUrlInput").value.trim();
      const envInput = document.getElementById("liveEnvIdInput");
      const environmentId = envInput ? envInput.value.trim() : "";
      const payload = { mode: "live", liveEdgeUrl };
      if (environmentId) payload.environmentId = environmentId;
      await runBusy("Connecting live gateway…", async () => {
        await fetch(API_BASE + "/admin/target-mode", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify(payload) });
        await refreshAll(true);
      });
    }
    async function resetDefaultWorkspace() {
      const envInput = document.getElementById("liveEnvIdInput");
      if (envInput) envInput.value = "22222222-2222-7222-8222-222222222222";
      await applyLiveUrl();
    }
    async function pushActiveToUacrf() {
      clearProvisionBanner();
      await runBusy("Pushing topology & evaluations to live UACRF…", async () => {
        await fetch(API_BASE + "/admin/provision-uacrf", { method: "POST" });
        await refreshAll(true);
      });
    }
    async function purgeUacrf() {
      clearProvisionBanner();
      await runBusy("Purging UACRF workspace…", async () => {
        await fetch(API_BASE + "/admin/purge-uacrf", { method: "POST" });
        await refreshAll(true);
      });
    }
    async function applyCustomTerraform() {
      clearProvisionBanner();
      const payload = {
        aws: document.getElementById("cfgAws").checked,
        gcp: document.getElementById("cfgGcp").checked,
        azure: document.getElementById("cfgAzure").checked,
        oci: document.getElementById("cfgOci").checked,
        k8sDb: document.getElementById("cfgK8sDb").checked,
        sharedKms: document.getElementById("cfgSharedKms").checked,
        sharedIdp: document.getElementById("cfgSharedIdp").checked,
        sharedDns: document.getElementById("cfgSharedDns").checked,
        initialSliPct: Number(document.getElementById("cfgInitialSli").value || 99.6),
        pushToLive: true
      };
      await runBusy("Applying Terraform SPOF topology & pushing to UACRF…", async () => {
        await fetch(API_BASE + "/admin/custom-terraform", {
          method: "POST",
          headers: {"Content-Type":"application/json"},
          body: JSON.stringify(payload)
        });
        await refreshAll(true);
      });
    }
    async function setTargetService(targetServiceCanonicalId) {
      const sel = document.getElementById("targetServiceSelect");
      const opt = sel && sel.selectedOptions && sel.selectedOptions[0];
      const targetServiceName = opt ? (opt.getAttribute("data-name") || "") : "";
      await runBusy("Binding drill target to live service…", async () => {
        await fetch(API_BASE + "/admin/target-mode", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ targetServiceCanonicalId, targetServiceName }) });
        await refreshAll(true);
      });
    }
    async function selectCase(case_study) {
      clearProvisionBanner();
      await runBusy("Setting up case study & evaluating gates…", async () => {
        await fetch(API_BASE + "/case-study/select", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ case_study }) });
        await refreshAll(true);
      });
    }
    async function applyPreset(id) {
      activePresetId = id;
      const p = PRESETS.find(x => x.id === id);
      if (!p) return;
      const preserveTopology = String(currentStudyKey || "").startsWith("tf-") || currentStudyKey === "custom-terraform";
      await runBusy("Applying fault drill & evaluating gates…", async () => {
        if (p.study && !preserveTopology) {
          await fetch(API_BASE + "/case-study/select", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ case_study: p.study }) });
        }
        await fetch(API_BASE + "/admin/faults", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ updates: p.patch }) });
        await refreshAll(true);
      });
    }
    async function toggleFault(key, val) {
      activePresetId = "custom";
      await runBusy("Updating fault state…", async () => {
        await fetch(API_BASE + "/admin/faults", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ updates: { [key]: val } }) });
        await refreshAll(true);
      });
    }
    function setSlider(key, val) {
      activePresetId = "custom";
      if (key === "redis_latency_ms") document.getElementById("redisLbl").textContent = val + " ms";
      if (key === "ai_drift_score") document.getElementById("driftLbl").textContent = val.toFixed(2);
      clearTimeout(sliderTimer);
      sliderTimer = setTimeout(async () => {
        await runBusy("Updating threshold & evaluating gates…", async () => {
          await fetch(API_BASE + "/admin/faults", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ updates: { [key]: val } }) });
          await refreshAll(true);
        }, { lockButtons: false });
      }, 150);
    }
    async function resetAll() {
      activePresetId = "healthy";
      await runBusy("Resetting to healthy baseline…", async () => {
        await fetch(API_BASE + "/admin/reset", { method: "POST" });
        await refreshAll(true);
      });
    }
    async function runSecurityProbe(kind) {
      const box = document.getElementById("secTestLog");
      await runBusy("Running security probe…", async () => {
        const r = await fetch(API_BASE + "/admin/security-probe", { method: "POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify({ kind }) }).then(x => x.json());
        const pillTone = r.tone || (r.httpCode >= 400 ? "rose" : "emerald");
        box.className = "sec-log";
        box.style.borderColor = `var(--${pillTone}-bd)`;
        box.style.background = `var(--${pillTone}-bg)`;
        box.style.color = `var(--${pillTone})`;
        box.innerHTML = `<div style="display:flex;justify-content:space-between;align-items:center;font-weight:700"><span>${r.label}</span><span class="pill ${pillTone}">HTTP ${r.httpCode}</span></div><div class="mono" style="margin-top:4px;color:var(--${pillTone})">${r.outcome} · mode=${r.mode}</div><div style="margin-top:4px;line-height:1.45">${r.detail}</div>`;
      });
    }
    async function loadScorecard() {
      const d = await fetch(API_BASE + "/admin/scorecard").then(r => r.json());
      const badge = document.getElementById("scoreBadge");
      const tbody = document.getElementById("scoreRows");
      if (!d.results || !d.results.length) {
        badge.textContent = "Run run_sandbox.py to populate";
        return;
      }
      badge.className = "pill " + (d.overallPassed ? "emerald" : "rose");
      badge.textContent = `${d.passedExperiments} / ${d.totalExperiments} Experiments Passed`;
      tbody.innerHTML = d.results.map(r => `
        <tr>
          <td><div class="mono">${r.file}</div><div style="color:var(--subtle);font-size:11px;margin-top:2px">${r.title}</div></td>
          <td>${r.status}</td>
          <td>${r.beforeSteadyStateMet} / ${r.afterSteadyStateMet}</td>
          <td>${r.durationSeconds}s</td>
          <td><span class="pill ${r.passed ? 'emerald' : 'rose'}">${r.passed ? 'PASS' : 'FAIL'}</span></td>
        </tr>
      `).join("");
    }
    async function bootstrapFromQuery() {
      const params = new URLSearchParams(window.location.search);
      const mode = params.get("mode");
      const tenantId = params.get("tenantId");
      const environmentId = params.get("environmentId");
      if (mode || tenantId || environmentId) {
        clearProvisionBanner();
        const patch = {};
        if (mode) patch.mode = mode;
        if (tenantId) patch.tenantId = tenantId;
        if (environmentId) patch.environmentId = environmentId;
        await fetch(API_BASE + "/admin/target-mode", {
          method: "POST",
          headers: {"Content-Type":"application/json"},
          body: JSON.stringify(patch)
        });
      }
      await refreshAll(false, true);
      refreshAll(false, false).catch(() => {});
    }
    runBusy("Loading sandbox state…", bootstrapFromQuery, { lockButtons: false });
    loadScorecard();

    function openChaosHelp() {
      const el = document.getElementById("chaosHelpDrawer");
      if (el) el.classList.add("open");
    }
    function closeChaosHelp() {
      const el = document.getElementById("chaosHelpDrawer");
      if (el) el.classList.remove("open");
    }
    document.addEventListener("keydown", (ev) => {
      if (ev.key === "Escape") closeChaosHelp();
    });
  </script>

  <div id="chaosHelpDrawer" class="drawer-backdrop" role="dialog" aria-modal="true" aria-labelledby="chaosHelpTitle" onclick="if (event.target === this) closeChaosHelp()">
    <aside class="drawer-panel">
      <div class="drawer-head">
        <div>
          <div class="card-title">Chaos Sandbox Operator Playbook</div>
          <h2 id="chaosHelpTitle" style="margin:2px 0 0;font-size:16px;font-weight:800;color:var(--text)">How to Use Chaos Workbench (:8490)</h2>
        </div>
        <button id="chaosHelpCloseBtn" type="button" class="btn" onclick="closeChaosHelp()">Close</button>
      </div>
      <div class="drawer-body">
        <div class="help-step" style="border-color:var(--emerald-bd);background:var(--emerald-bg);color:var(--emerald)">
          <strong>Safety Boundary: Nonproduction / Staging Only (NONPROD_ONLY_GUARD)</strong>
          Chaos drills and simulated telemetry run only against Nonproduction workspaces. Selecting a PRODUCTION Workspace ID returns HTTP 400 so live customer accounts cannot be mutated.
        </div>

        <div class="combo-grid" style="margin-top:0">
          <div class="help-step">
            <strong>Standalone State Mode</strong>
            Instant in-memory simulation with zero writes to UACRF databases. Best for testing OPA fail-closed logic, P2/P5/P6 rules, and AI drift demotion without side effects.
          </div>
          <div class="help-step">
            <strong>Live UACRF Instance Mode</strong>
            Connects to Edge Gateway (:8080) for a chosen nonprod workspace, provisioning connectors, Neo4j topology edges, Customer Journeys, S05 evaluations, and S08 Model Cards.
          </div>
        </div>

        <div>
          <div class="card-title" style="margin-bottom:8px">5-Step Verification Walkthrough</div>
          <div class="stack" style="gap:8px">
            <div class="help-step">
              <strong>1 · Choose or Build a Cloud Topology</strong>
              Pick a Terraform preset (e.g., Terraform 4-Cloud Complex Lab with 19 nodes), customize clouds and Shared KMS/IdP/DNS traps in Custom Terraform Builder, or configure services directly in UACRF (/setup).
            </div>
            <div class="help-step">
              <strong>2 · Toggle Live Production Telemetry Stream (All 12 UACRF Surfaces)</strong>
              Click Enable Live Telemetry Stream (or Emit 1 Tick Now). Chaos Workbench discovers configured services and emits realistic waveform metrics across AWS, GCP, Azure, OCI, Cloud Inventory, Correlation Dedup, OpenTelemetry OTLP, Prometheus SLI, Datadog, PagerDuty v3, Traversal AI-SRE, and full-fleet S05 Control sweeps (up to 24 targets per tick). Choose Staging Full-Pipeline Mirror to qualify Evidence packages, or Explicit CHAOS_SIMULATED Tag to mark drill records; click Reset Healthy anytime to restore the Diurnal Production Baseline waveform cleanly.
            </div>
            <div class="help-step">
              <strong>3 · Inject Fault Drills &amp; Sliders</strong>
              Use One-Click Fault Drills (Telemetry Blackout preserves your active 4-cloud topology and pauses ticks cleanly so freshness expires to UNKNOWN; OPA Gate Outage tests fail-closed; Post-Recovery Probe Failure tests P6 Auto-Undo), Manual Fault toggles, or Redis / AI Drift sliders (Drift above 0.15 triggers DEMOTED TO SHADOW).
            </div>
            <div class="help-step">
              <strong>4 · Run Adversarial &amp; 3-Role Agent Probes</strong>
              Verify spoofing, prompt injection (HTTP 422 GUARDED), and 3-Role Coordinated Agent runs. In local dev without Keycloak OIDC enabled, Spoofed Header reports DEV_MODE_OIDC_DISABLED cleanly.
            </div>
            <div class="help-step">
              <strong>5 · Inspect Downstream UACRF Screens &amp; Reset</strong>
              Click Inspect Telemetry Feed (/settings/connections), Dependency Graph (/dependencies), Control Evaluations (/control), or Path Assessments (/assess) to confirm live portal ingestion, then click Reset Healthy.
            </div>
          </div>
        </div>

        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;padding-top:6px;border-top:1px solid var(--border)">
          <span style="font-size:12px">Need portal-wide recipes (OSCAL, 2-person approvals, webhooks)?</span>
          <a href="http://127.0.0.1:8080/help" target="_blank" rel="noreferrer" class="btn portal-deep" data-path="/help">Open Full Portal Playbook (/help) →</a>
        </div>
      </div>
    </aside>
  </div>
</body>
</html>
"""
