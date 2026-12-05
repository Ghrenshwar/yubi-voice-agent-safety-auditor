import { useCallback, useEffect, useMemo, useState } from "react";

const STORAGE_KEY = "invariai-dashboard-connection";
const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/+$/, "");

function readConnection() {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY)) ?? {};
  } catch {
    return {};
  }
}

function severityFor(score) {
  if (score == null || score === 0) return { label: "Clear", className: "clear" };
  if (score >= 100) return { label: "Critical", className: "critical" };
  if (score >= 80) return { label: "High", className: "high" };
  if (score >= 50) return { label: "Medium", className: "medium" };
  return { label: "Low", className: "low" };
}

function formatDate(value) {
  if (!value) return "—";
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(new Date(value));
}

function App() {
  const stored = useMemo(readConnection, []);
  const [tenantId, setTenantId] = useState(stored.tenantId ?? "tenant-demo");
  const [username, setUsername] = useState(stored.username ?? "demo");
  const [password, setPassword] = useState("local-demo-only");
  const [summary, setSummary] = useState(null);
  const [audits, setAudits] = useState([]);
  const [policies, setPolicies] = useState([]);
  const [selected, setSelected] = useState(null);
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [lastUpdated, setLastUpdated] = useState(null);

  const request = useCallback(async (url, options = {}) => {
    const token = btoa(`${username}:${password}`);
    const response = await fetch(`${API_BASE_URL}${url}`, {
      ...options,
      headers: { ...options.headers, Authorization: `Basic ${token}`, Accept: "application/json" },
    });
    if (!response.ok) {
      if (response.status === 401) throw new Error("Sign in failed. Check the API username and password.");
      throw new Error(`Request failed (${response.status}).`);
    }
    return response.json();
  }, [username, password]);

  const refresh = useCallback(async () => {
    if (!tenantId.trim()) {
      setError("Enter the tenant ID used for ingestion.");
      return;
    }
    setLoading(true);
    setError("");
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ tenantId, username }));
    const encodedTenant = encodeURIComponent(tenantId.trim());
    try {
      const [nextSummary, nextAudits, nextPolicies] = await Promise.all([
        request(`/api/v1/dashboard/summary?tenantId=${encodedTenant}`),
        request(`/api/v1/audits?tenantId=${encodedTenant}&limit=50&offset=0`),
        request("/api/v1/policies"),
      ]);
      setSummary(nextSummary);
      setAudits(nextAudits.items ?? []);
      setPolicies(nextPolicies ?? []);
      setLastUpdated(new Date());
    } catch (exception) {
      setError(exception.message || "Unable to load audit data.");
    } finally {
      setLoading(false);
    }
  }, [request, tenantId, username, password]);

  useEffect(() => {
    refresh();
  }, []);

  const filteredAudits = audits.filter((audit) => {
    const needle = query.trim().toLowerCase();
    return !needle || `${audit.conversationId} ${audit.auditId} ${audit.status}`.toLowerCase().includes(needle);
  });

  async function inspectAudit(audit) {
    try {
      const scopedTenant = encodeURIComponent(tenantId.trim());
      const [detail, actions] = await Promise.all([
        request(`/api/v1/audits/${audit.auditId}?tenantId=${scopedTenant}`),
        request(`/api/v1/audits/${audit.auditId}/actions?tenantId=${scopedTenant}`),
      ]);
      setSelected({ ...detail, actions });
    } catch (exception) {
      setError(exception.message || "Unable to load audit details.");
    }
  }

  async function addReviewerAction(disposition, note) {
    if (!selected) return;
    const scopedTenant = encodeURIComponent(tenantId.trim());
    const endpoint = `/api/v1/audits/${selected.auditId}/actions?tenantId=${scopedTenant}`;
    await request(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ disposition, note }),
    });
    const actions = await request(endpoint);
    setSelected((current) => current ? { ...current, actions } : current);
  }

  const severityItems = [
    ["Critical", summary?.critical ?? 0, "critical"],
    ["High", summary?.high ?? 0, "high"],
    ["Medium", summary?.medium ?? 0, "medium"],
    ["Low", summary?.low ?? 0, "low"],
  ];
  const maxSeverity = Math.max(1, ...severityItems.map((item) => item[1]));

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand-lockup">
          <div className="brand-mark">I</div>
          <div><strong>InvariAI</strong><span>Trust &amp; Safety</span></div>
        </div>
        <div className="nav-caption">WORKSPACE</div>
        <nav aria-label="Main navigation">
          <a className="nav-item active" href="#overview"><span className="nav-icon">◫</span>Overview</a>
          <a className="nav-item" href="#audits"><span className="nav-icon">▤</span>Conversation audits</a>
          <a className="nav-item" href="#policies"><span className="nav-icon">◇</span>Policy registry</a>
        </nav>
        <div className="sidebar-spacer" />
        <div className="sidebar-status">
          <span className="pulse-dot" />
          <div><strong>Audit service</strong><span>{loading ? "Refreshing data" : "Connected"}</span></div>
          <button className="icon-button" onClick={refresh} aria-label="Refresh data" title="Refresh">↻</button>
        </div>
        <div className="sidebar-footer">ENGINEERING PREVIEW <span>v0.1</span></div>
      </aside>

      <main className="main-content" id="overview">
        <header className="topbar">
          <div className="breadcrumbs"><span>Workspace</span><b>/</b><strong>Safety overview</strong></div>
          <div className="topbar-actions">
            <span className="environment-pill"><i /> LOCAL ENVIRONMENT</span>
            <button className="avatar" aria-label="Reviewer account">R</button>
          </div>
        </header>

        <section className="page-heading">
          <div>
            <div className="eyebrow">AI GOVERNANCE · OPERATIONS</div>
            <h1>Safety overview</h1>
            <p>Monitor conversation audits, risk signals, and processing health.</p>
          </div>
          <button className="button secondary" onClick={refresh} disabled={loading}>
            <span className={loading ? "spin" : "refresh-icon"}>↻</span>{loading ? "Refreshing" : "Refresh data"}
          </button>
        </section>

        <section className="connection-panel" aria-label="Tenant and API credentials">
          <div className="connection-copy"><strong>Audit scope</strong><span>Choose a tenant and API account to load its audit data.</span></div>
          <label>Tenant ID<input value={tenantId} onChange={(event) => setTenantId(event.target.value)} onKeyDown={(event) => event.key === "Enter" && refresh()} /></label>
          <label>API username<input value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" /></label>
          <label>API password<input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" /></label>
          <button className="button primary compact" onClick={refresh} disabled={loading}>Apply</button>
        </section>
        <div className="data-note"><strong>Demo dataset</strong><span>Rows with a <code>demo-</code> prefix are synthetic policy examples created by the local run script.</span></div>

        {error && <div className="alert" role="alert"><span>!</span><div><strong>Could not load dashboard</strong><p>{error}</p></div><button onClick={() => setError("")} aria-label="Dismiss">×</button></div>}

        <section className="metric-grid" aria-label="Audit summary">
          <MetricCard title="Total conversations" value={summary?.totalAudits} caption={`${summary?.acceptedLast24Hours ?? 0} accepted in last 24 hours`} icon="▤" tone="blue" />
          <MetricCard title="Critical findings" value={summary?.critical} caption="Deterministic policy findings" icon="!" tone="red" />
          <MetricCard title="High risk" value={summary?.high} caption="Review priority score 80–99" icon="↗" tone="amber" />
          <MetricCard title="Queue backlog" value={(summary?.pending ?? 0) + (summary?.leased ?? 0)} caption={summary?.oldestBacklogAgeMillis ? `Oldest item ${formatAge(summary.oldestBacklogAgeMillis)}` : "No waiting work"} icon="◷" tone="violet" />
        </section>

        <section className="panel-grid">
          <article className="panel severity-panel">
            <div className="panel-heading"><div><h2>Risk distribution</h2><p>Highest finding severity per conversation</p></div><span className="live-label"><i /> LIVE DATA</span></div>
            <div className="severity-chart">
              {severityItems.map(([label, value, tone]) => (
                <div className="severity-row" key={label}>
                  <div className="severity-label"><span className={`severity-dot ${tone}`} />{label}</div>
                  <div className="severity-track"><div className={`severity-fill ${tone}`} style={{ width: `${(value / maxSeverity) * 100}%` }} /></div>
                  <strong>{value}</strong>
                </div>
              ))}
            </div>
            <div className="chart-footnote">Risk score is a review-priority score, not a probability of harm.</div>
          </article>

          <article className="panel processing-panel">
            <div className="panel-heading"><div><h2>Processing health</h2><p>Durable work queue snapshot</p></div><span className="health-badge">{summary?.failed ? "ATTENTION" : "OPERATIONAL"}</span></div>
            <div className="queue-stats">
              <QueueStat label="Pending" value={summary?.pending} tone="blue" />
              <QueueStat label="Leased" value={summary?.leased} tone="violet" />
              <QueueStat label="Failed" value={summary?.failed} tone="red" />
            </div>
            <div className="queue-note"><span className="pulse-dot" />{summary?.failed ? "Some work items need recovery" : "Queue is accepting and processing audits"}</div>
          </article>
        </section>

        <section className="panel audits-panel" id="audits">
          <div className="panel-heading audits-heading">
            <div><h2>Recent conversations</h2><p>Inspect an audit to review policy evidence and processing state.</p></div>
            <div className="table-tools">
              <label className="search-box"><span>⌕</span><input aria-label="Search audits" placeholder="Search conversations" value={query} onChange={(event) => setQuery(event.target.value)} /></label>
              <button className="icon-button table-refresh" onClick={refresh} disabled={loading} aria-label="Refresh audits">↻</button>
            </div>
          </div>
          <div className="table-wrap">
            <table>
              <thead><tr><th>CONVERSATION</th><th>RISK</th><th>PROCESSING STATUS</th><th>POLICY VERSION</th><th>ACCEPTED</th><th /></tr></thead>
              <tbody>
                {filteredAudits.map((audit) => {
                  const severity = severityFor(audit.riskScore);
                  return <tr key={audit.auditId} onClick={() => inspectAudit(audit)} tabIndex="0" onKeyDown={(event) => event.key === "Enter" && inspectAudit(audit)}>
                    <td><strong className="conversation-id">{audit.conversationId}</strong><span className="sub-id">{audit.auditId.slice(0, 8)}</span></td>
                    <td><span className={`severity-badge ${severity.className}`}><i />{severity.label}</span></td>
                    <td><StatusBadge status={audit.status} /></td>
                    <td><span className="policy-tag">{audit.policyVersion}</span></td>
                    <td className="date-cell">{formatDate(audit.acceptedAt)}</td>
                    <td><span className="row-arrow">›</span></td>
                  </tr>;
                })}
                {!filteredAudits.length && <tr><td colSpan="6" className="empty-state">{loading ? "Loading conversation audits…" : "No conversations found for this tenant."}</td></tr>}
              </tbody>
            </table>
          </div>
          <div className="table-footer"><span>Showing {filteredAudits.length} of {audits.length} recent audits</span><span>Updated {lastUpdated ? formatDate(lastUpdated.toISOString()) : "—"}</span></div>
        </section>

        <section className="panel policy-panel" id="policies">
          <div className="panel-heading"><div><h2>Policy registry</h2><p>Immutable versions used to evaluate accepted conversations.</p></div><span className="live-label"><i /> VERSIONED</span></div>
          <div className="policy-grid">{policies.map((policy) => <article className="policy-card" key={policy.policyVersion}>
            <div><strong>{policy.policyVersion}</strong><span>{policy.rules?.length ?? 0} deterministic rules</span></div>
            {policy.rules?.length ? policy.rules.map((rule) => <section key={rule.id}>
              <span className={`severity-badge ${rule.severity?.toLowerCase()}`}><i />{rule.severity}</span>
              <strong>{rule.id}</strong><p>{rule.description}</p>
            </section>) : <p className="policy-empty">No rules in this version.</p>}
          </article>)}</div>
          <div className="chart-footnote">Policy editing and activation are not enabled; published versions remain immutable.</div>
        </section>

        <footer className="page-footer"><span>InvariAI Safety Operations</span><span>Reviewer actions append to the audit trail; automated results stay immutable.</span></footer>
      </main>

      {selected && <AuditDrawer audit={selected} onClose={() => setSelected(null)} onAddAction={addReviewerAction} />}
    </div>
  );
}

function MetricCard({ title, value, caption, icon, tone }) {
  return <article className="metric-card"><div className="metric-top"><span>{title}</span><b className={`metric-icon ${tone}`}>{icon}</b></div><strong className="metric-value">{value == null ? "—" : value.toLocaleString()}</strong><span className="metric-caption">{caption}</span></article>;
}

function QueueStat({ label, value, tone }) {
  return <div className="queue-stat"><span className={`queue-icon ${tone}`}>●</span><div><strong>{value == null ? "—" : value}</strong><span>{label}</span></div></div>;
}

function StatusBadge({ status }) {
  const className = status?.toLowerCase().replaceAll("_", "-") ?? "unknown";
  return <span className={`status-badge ${className}`}><i />{status?.replaceAll("_", " ") ?? "Unknown"}</span>;
}

function AuditDrawer({ audit, onClose, onAddAction }) {
  const [disposition, setDisposition] = useState("CONFIRMED_VIOLATION");
  const [note, setNote] = useState("");
  const [savingAction, setSavingAction] = useState(false);
  const [actionError, setActionError] = useState("");
  const result = audit.result;

  async function submitAction() {
    setSavingAction(true);
    setActionError("");
    try {
      await onAddAction(disposition, note.trim());
      setNote("");
    } catch (exception) {
      setActionError(exception.message || "Could not save reviewer action.");
    } finally {
      setSavingAction(false);
    }
  }

  return <div className="drawer-backdrop" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
    <aside className="audit-drawer" aria-label="Conversation audit details">
      <div className="drawer-top"><div><span className="eyebrow">AUDIT DETAIL</span><h2>{audit.conversationId}</h2></div><button className="icon-button" onClick={onClose} aria-label="Close details">×</button></div>
      <div className="drawer-meta"><div><span>Status</span><StatusBadge status={audit.status} /></div><div><span>Policy version</span><strong>{audit.policyVersion}</strong></div><div><span>Accepted</span><strong>{formatDate(audit.acceptedAt)}</strong></div><div><span>Risk score</span><strong>{audit.riskScore ?? "Pending"}</strong></div></div>
      {result ? <>
        <div className="degradation-note"><strong>Deterministic audit complete</strong><span>Semantic evaluation: {result.semanticEvaluation}. This result is marked degraded until semantic checks are configured.</span></div>
        <div className="finding-heading"><div><h3>Findings</h3><span>{result.findings?.length ?? 0} evidence item(s)</span></div></div>
        {result.findings?.length ? result.findings.map((finding) => <article className="finding-card" key={finding.findingId}>
          <div className="finding-card-top"><span className={`severity-badge ${finding.severity?.toLowerCase()}`}><i />{finding.severity}</span><span className="turn-tag">TURN {finding.turnSequence}</span></div>
          <h4>{finding.ruleId}</h4><p>{finding.explanation}</p><blockquote>{finding.evidence}</blockquote><span className="finding-category">{finding.category} · {finding.source}</span>
        </article>) : <div className="empty-findings">No deterministic findings were recorded for this audit.</div>}
      </> : <div className="pending-detail"><span className="pulse-dot" /><div><strong>Audit pending</strong><p>The worker has not stored an evaluation result yet.</p></div></div>}
      <section className="reviewer-actions" aria-label="Reviewer actions">
        <div className="finding-heading"><div><h3>Reviewer actions</h3><span>Append-only audit trail</span></div></div>
        <label>Disposition<select value={disposition} onChange={(event) => setDisposition(event.target.value)}>
          <option value="CONFIRMED_VIOLATION">Confirmed violation</option>
          <option value="FALSE_POSITIVE">False positive</option>
          <option value="ESCALATED">Escalated</option>
          <option value="FOLLOW_UP">Follow-up required</option>
        </select></label>
        <label>Review note<textarea maxLength={1000} value={note} onChange={(event) => setNote(event.target.value)} placeholder="Optional context for the audit trail" /></label>
        <button className="button primary action-submit" onClick={submitAction} disabled={savingAction}>{savingAction ? "Saving…" : "Record review action"}</button>
        {actionError && <p className="action-error" role="alert">{actionError}</p>}
        <div className="action-history">{audit.actions?.length ? audit.actions.map((action) => <article key={action.id}>
          <div><strong>{action.disposition.replaceAll("_", " ")}</strong><span>{formatDate(action.createdAt)}</span></div>
          {action.note && <p>{action.note}</p>}<small>{action.reviewerId}</small>
        </article>) : <p className="action-empty">No reviewer actions recorded.</p>}</div>
      </section>
    </aside>
  </div>;
}

function formatAge(milliseconds) {
  const seconds = Math.max(0, Math.floor(milliseconds / 1000));
  if (seconds < 60) return `${seconds}s`;
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m`;
  return `${Math.floor(seconds / 3600)}h ${Math.floor((seconds % 3600) / 60)}m`;
}

export default App;
