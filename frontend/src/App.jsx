import { useCallback, useEffect, useState } from "react";

const API = import.meta.env.VITE_API_URL || `${import.meta.env.BASE_URL.replace(/\/$/, "")}/api`;
const TEAMS = ["IBS", "MBS", "IMPS", "UPI", "CBDC"];

async function request(path, token, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (options.body && !(options.body instanceof FormData)) headers["Content-Type"] = "application/json";
  const response = await fetch(`${API}${path}`, { ...options, headers });
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    throw new Error(body.message || body.error || `Request failed (${response.status})`);
  }
  if (response.status === 204) return null;
  return response.json();
}

function App() {
  const [session, setSession] = useState(() => {
    try { return JSON.parse(localStorage.getItem("payment-session") || "null"); }
    catch { return null; }
  });
  const [records, setRecords] = useState([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [authMode, setAuthMode] = useState("login");
  const [expanded, setExpanded] = useState(null);
  const [showEntry, setShowEntry] = useState(false);
  const [previewFile, setPreviewFile] = useState(null);

  useEffect(() => {
    if (!previewFile) return undefined;
    return () => URL.revokeObjectURL(previewFile.url);
  }, [previewFile]);

  const loadRecords = useCallback(async () => {
    if (!session) return;
    setBusy(true);
    setError("");
    try { setRecords(await request("/payments", session.token)); }
    catch (err) { setError(err.message); }
    finally { setBusy(false); }
  }, [session]);

  useEffect(() => { loadRecords(); }, [loadRecords]);

  function signOut() {
    localStorage.removeItem("payment-session");
    setSession(null);
    setRecords([]);
  }

  async function authenticate(event) {
    event.preventDefault();
    setError("");
    const form = new FormData(event.currentTarget);
    const values = Object.fromEntries(form.entries());
    try {
      const result = await request(`/auth/${authMode}`, null, {
        method: "POST",
        body: JSON.stringify(values),
      });
      localStorage.setItem("payment-session", JSON.stringify(result));
      setSession(result);
    } catch (err) { setError(err.message); }
  }

  async function createRecord(event) {
    event.preventDefault();
    setError("");
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    try {
      await request("/payments", session.token, { method: "POST", body: form });
      formElement.reset();
      setShowEntry(false);
      setNotice("Payment note added.");
      await loadRecords();
    } catch (err) { setError(err.message); }
  }

  async function openInvoices(record) {
    if (expanded === record.id) {
      setExpanded(null);
      return;
    }
    setExpanded(record.id);
    try {
      const invoices = await request(`/payments/${record.id}/invoices`, session.token);
      setRecords((current) => current.map((item) => item.id === record.id ? { ...item, invoices } : item));
    } catch (err) { setError(err.message); }
  }

  async function addInvoice(event, recordId) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    const payload = Object.fromEntries(form.entries());
    try {
      await request(`/payments/${recordId}/invoices`, session.token, {
        method: "POST", body: JSON.stringify(payload),
      });
      formElement.reset();
      const invoices = await request(`/payments/${recordId}/invoices`, session.token);
      setRecords((current) => current.map((item) => item.id === recordId ? { ...item, invoices } : item));
      setNotice("Invoice added.");
      setError("");
    } catch (err) { setError(err.message); }
  }

  if (!session) {
    return (
      <main className="auth-page">
        <section className="auth-card">
          <div className="brand-mark">PD</div>
          <p className="eyebrow">PAYMENT OPERATIONS</p>
          <h1>{authMode === "login" ? "Welcome back" : "Create your account"}</h1>
          <p className="muted">Keep payment notes and invoice references in one place.</p>
          <form onSubmit={authenticate} className="form-stack">
            <label>Username<input name="username" required autoComplete="username" /></label>
            <label>Password<input name="password" type="password" required minLength={authMode === "signup" ? 8 : undefined} autoComplete={authMode === "login" ? "current-password" : "new-password"} /></label>
            {authMode === "signup" && (
              <label>Team
                <select name="team" required defaultValue="">
                  <option value="" disabled>Select your team</option>
                  {TEAMS.map((team) => <option key={team}>{team}</option>)}
                </select>
              </label>
            )}
            {error && <p className="alert">{error}</p>}
            <button className="button primary wide">{authMode === "login" ? "Sign in" : "Create account"}</button>
          </form>
          <p className="switch-auth">
            {authMode === "login" ? "New to Payment Desk?" : "Already have an account?"}{" "}
            <button className="text-button" onClick={() => { setError(""); setAuthMode(authMode === "login" ? "signup" : "login"); }}>
              {authMode === "login" ? "Create account" : "Sign in"}
            </button>
          </p>
        </section>
      </main>
    );
  }

  const isAdmin = session.role === "ADMIN";
  return (
    <main className="app-shell">
      <header className="topbar">
        <a className="brand" href="#"><span className="brand-mark small">PD</span><span>Payment Desk</span></a>
        <div className="user-area">
          <span className="user-chip">{isAdmin ? "Administrator · All teams" : `${session.team} team`}</span>
          <span className="username">{session.username}</span>
          <button className="button quiet" onClick={signOut}>Sign out</button>
        </div>
      </header>
      <section className="content">
        <div className="page-heading">
          <div>
            <p className="eyebrow">PAYMENT REGISTER</p>
            <h1>Payment notes</h1>
            <p className="muted">{isAdmin ? "All teams in one view." : `Records for the ${session.team} team.`} Add notes and keep invoice references together.</p>
          </div>
          <button className="button primary" onClick={() => setShowEntry((value) => !value)}>
            <span aria-hidden="true">＋</span> New payment note
          </button>
        </div>

        {error && <p className="alert page-alert">{error}</p>}
        {notice && <p className="success page-alert" role="status">{notice}<button onClick={() => setNotice("")}>×</button></p>}

        {showEntry && (
          <form className="entry-card" onSubmit={createRecord}>
            <div className="section-title"><div><h2>Payment note details</h2><p className="muted">Fields marked with * are required.</p></div><button type="button" className="icon-button" onClick={() => setShowEntry(false)} aria-label="Close">×</button></div>
            <div className="form-grid">
              <label>Date submitted *<input name="submittedDate" type="date" required /></label>
              <label>Type *<select name="type" required defaultValue=""><option value="" disabled>Select type</option><option value="REVENUE">Revenue</option><option value="EXPENDITURE">Expenditure</option></select></label>
              {isAdmin && <label>Team *<select name="team" required defaultValue=""><option value="" disabled>Select team</option>{TEAMS.map((team) => <option key={team}>{team}</option>)}</select></label>}
              <label>PO number<input name="poNumber" maxLength="120" placeholder="e.g. PO/2025/001" /></label>
              <label className="full">Details *<textarea name="details" required maxLength="2000" rows="3" placeholder="Describe this payment" /></label>
              <label className="full">Payment note file *<input name="paymentNote" type="file" required /><span className="field-hint">Maximum file size: 15 MB</span></label>
            </div>
            <div className="form-actions"><button type="button" className="button quiet" onClick={() => setShowEntry(false)}>Cancel</button><button className="button primary">Save payment note</button></div>
          </form>
        )}

        <section className="table-card">
          <div className="table-heading"><div><h2>All payment notes</h2><p className="muted">{records.length} {records.length === 1 ? "record" : "records"}</p></div><button className="button quiet" onClick={loadRecords}>Refresh</button></div>
          {busy ? <div className="empty-state">Loading records…</div> : records.length === 0 ? (
            <div className="empty-state"><div className="empty-icon">↗</div><h3>No payment notes yet</h3><p>Create a payment note to start your register.</p><button className="button secondary" onClick={() => setShowEntry(true)}>Add first note</button></div>
          ) : (
            <div className="table-scroll"><table>
              <thead><tr><th>Date submitted</th>{isAdmin && <th>Team</th>}<th>Type</th><th>Details</th><th>PO number</th><th>Payment note</th><th>Invoices</th></tr></thead>
              <tbody>{records.map((record) => (
                <FragmentRow key={record.id} record={record} isAdmin={isAdmin} session={session}
                  expanded={expanded === record.id} onToggle={() => openInvoices(record)}
                  onAddInvoice={addInvoice} onError={setError} onPreview={setPreviewFile} />
              ))}</tbody>
            </table></div>
          )}
        </section>
      </section>
      {previewFile && (
        <div className="preview-backdrop" onMouseDown={(event) => {
          if (event.target === event.currentTarget) setPreviewFile(null);
        }}>
          <section className="preview-dialog" role="dialog" aria-modal="true" aria-labelledby="preview-title">
            <header className="preview-header">
              <div><h2 id="preview-title">Payment note preview</h2><p className="muted">{previewFile.name}</p></div>
              <button className="icon-button" onClick={() => setPreviewFile(null)} aria-label="Close preview">×</button>
            </header>
            <iframe className="pdf-preview" src={previewFile.url} title={`PDF preview: ${previewFile.name}`} />
          </section>
        </div>
      )}
    </main>
  );
}

function FragmentRow({ record, isAdmin, session, expanded, onToggle, onAddInvoice, onError, onPreview }) {
  async function fetchNote() {
    const response = await fetch(`${API}/payments/${record.id}/payment-note`, {
      headers: { Authorization: "Bearer " + session.token },
    });
    if (!response.ok) throw new Error("Unable to retrieve payment note.");
    return response.blob();
  }

  async function previewNote() {
    onError("");
    try {
      const blob = await fetchNote();
      onPreview({ url: URL.createObjectURL(blob), name: record.noteFileName });
    } catch (error) { onError(error.message); }
  }

  async function downloadNote() {
    onError("");
    try {
      const blob = await fetchNote();
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = record.noteFileName;
      anchor.click();
      URL.revokeObjectURL(url);
    } catch (error) { onError(error.message); }
  }

  return (
    <>
      <tr>
        <td className="nowrap">{record.submittedDate}</td>
        {isAdmin && <td><span className="team-badge">{record.team}</span></td>}
        <td><span className={`type-badge ${record.type.toLowerCase()}`}>{record.type === "REVENUE" ? "Revenue" : "Expenditure"}</span></td>
        <td className="details-cell">{record.details}</td>
        <td>{record.poNumber || "—"}</td>
        <td><a className="file-link" href={`${API}/payments/${record.id}/payment-note`} onClick={async (event) => {
          event.preventDefault();
          onError("");
          try {
            const response = await fetch(`${API}/payments/${record.id}/payment-note`, {
              headers: { Authorization: `Bearer ${session.token}` },
            });
            if (!response.ok) throw new Error("Unable to download payment note.");
            const blob = await response.blob();
            const url = URL.createObjectURL(blob);
            const anchor = document.createElement("a");
            anchor.href = url;
            anchor.download = record.noteFileName;
            anchor.click();
            URL.revokeObjectURL(url);
          } catch (error) { onError(error.message); }
        }}>↓ {record.noteFileName}</a>
          {record.noteFileName.toLowerCase().endsWith(".pdf") && <button className="file-link preview-button" onClick={previewNote}>Preview PDF</button>}
        </td>
        <td><button className="invoice-toggle" onClick={onToggle}>{expanded ? "Hide" : `View ${record.invoices?.length ? `(${record.invoices.length})` : ""}`} invoices</button></td>
      </tr>
      {expanded && <tr className="invoice-row"><td colSpan={isAdmin ? 7 : 6}>
        <div className="invoice-panel">
          <div className="invoice-panel-heading"><div><h3>Invoices</h3><p className="muted">Invoice numbers, dates and UTR references for this payment.</p></div></div>
          {record.invoices?.length ? <div className="table-scroll"><table className="invoice-table"><thead><tr><th>Invoice no.</th><th>Invoice date</th><th>UTR no.</th></tr></thead><tbody>{record.invoices.map((invoice) => <tr key={invoice.id}><td>{invoice.invoiceNumber}</td><td>{invoice.invoiceDate}</td><td>{invoice.utrNumber || "—"}</td></tr>)}</tbody></table></div> : <p className="muted no-invoices">No invoices added yet.</p>}
          <form className="invoice-form" onSubmit={(event) => onAddInvoice(event, record.id)}>
            <label>Invoice no.<input name="invoiceNumber" required maxLength="120" /></label>
            <label>Invoice date<input name="invoiceDate" type="date" required /></label>
            <label>UTR no.<input name="utrNumber" maxLength="120" /></label>
            <button className="button secondary">Add invoice</button>
          </form>
        </div>
      </td></tr>}
    </>
  );
}

export default App;
