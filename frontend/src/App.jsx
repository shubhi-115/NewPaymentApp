import { Fragment, useCallback, useEffect, useState } from "react";

const API = import.meta.env.VITE_API_URL || `${import.meta.env.BASE_URL.replace(/\/$/, "")}/api`;
const TEAMS = ["IBS", "MBS", "IMPS", "UPI", "CBDC", "RRB"];
const PREVIEWABLE_FILE = /\.(pdf|png|jpe?g)$/i;

async function request(path, token, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (options.body && !(options.body instanceof FormData)) headers["Content-Type"] = "application/json";
  const response = await fetch(`${API}${path}`, { ...options, headers });
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    const message = response.status === 401 && token
      ? "Your sign-in session is no longer valid. Please sign in again."
      : body.detail || body.message || body.error || `Request failed (${response.status})`;
    if (response.status === 401 && token) {
      window.dispatchEvent(new Event("payment-session-expired"));
    }
    throw new Error(message);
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
  const [pfNumber, setPfNumber] = useState("");
  const [expanded, setExpanded] = useState(null);
  const [showEntry, setShowEntry] = useState(false);
  const [showImport, setShowImport] = useState(false);
  const [showAdminUsers, setShowAdminUsers] = useState(false);
  const [editingRecord, setEditingRecord] = useState(null);
  const [importing, setImporting] = useState(false);
  const [previewFile, setPreviewFile] = useState(null);
  const [selectedTeam, setSelectedTeam] = useState("ALL");
  const [selectedType, setSelectedType] = useState("ALL");
  const [searchTerm, setSearchTerm] = useState("");

  useEffect(() => {
    if (!previewFile) return undefined;
    return () => URL.revokeObjectURL(previewFile.url);
  }, [previewFile]);

  useEffect(() => {
    function expireSession() {
      localStorage.removeItem("payment-session");
      setSession(null);
      setRecords([]);
      setError("Your sign-in session is no longer valid. Please sign in again.");
    }
    window.addEventListener("payment-session-expired", expireSession);
    return () => window.removeEventListener("payment-session-expired", expireSession);
  }, []);

  const loadRecords = useCallback(async () => {
    if (!session) return;
    setBusy(true);
    setError("");
    const teamFilter = session.role === "ADMIN" && selectedTeam !== "ALL"
      ? `?team=${encodeURIComponent(selectedTeam)}` : "";
    try { setRecords(await request(`/payments${teamFilter}`, session.token)); }
    catch (err) { setError(err.message); }
    finally { setBusy(false); }
  }, [session, selectedTeam]);

  useEffect(() => { loadRecords(); }, [loadRecords]);

  function signOut() {
    localStorage.removeItem("payment-session");
    setSession(null);
    setRecords([]);
  }

  async function authenticate(event) {
    event.preventDefault();
    setError("");
    if (!/^[0-9]{7}$/.test(pfNumber)) {
      setError("PF number must contain exactly 7 digits.");
      return;
    }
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
    if (form.get("submittedDate") >= localDateString(new Date())) {
      setError("Date submitted must be before today.");
      return;
    }
    try {
      await request("/payments", session.token, { method: "POST", body: form });
      formElement.reset();
      setShowEntry(false);
      setNotice("Payment note added.");
      await loadRecords();
    } catch (err) { setError(err.message); }
  }

  async function updateRecord(event, recordId) {
    event.preventDefault();
    setError("");
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    if (form.get("submittedDate") >= localDateString(new Date())) {
      setError("Date submitted must be before today.");
      return;
    }
    try {
      await request(`/payments/${recordId}`, session.token, { method: "PUT", body: form });
      setEditingRecord(null);
      setNotice("Payment note updated.");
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
    if (form.get("invoiceDate") < form.get("submittedDate")) {
      setError("Invoice date must be on or after the payment submitted date.");
      return;
    }
    try {
      await request(`/payments/${recordId}/invoices`, session.token, {
        method: "POST", body: form,
      });
      formElement.reset();
      const invoices = await request(`/payments/${recordId}/invoices`, session.token);
      setRecords((current) => current.map((item) => item.id === recordId ? { ...item, invoices } : item));
      setNotice("Invoice added.");
      setError("");
    } catch (err) { setError(err.message); }
  }

  async function updateInvoice(event, recordId, invoiceId, submittedDate) {
    event.preventDefault();
    setError("");
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    if (form.get("invoiceDate") < submittedDate) {
      setError("Invoice date must be on or after the payment submitted date.");
      return false;
    }
    try {
      await request(`/payments/${recordId}/invoices/${invoiceId}`, session.token, {
        method: "PUT", body: form,
      });
      const invoices = await request(`/payments/${recordId}/invoices`, session.token);
      setRecords((current) => current.map((item) => item.id === recordId ? { ...item, invoices } : item));
      setNotice("Invoice updated.");
      setError("");
      return true;
    } catch (err) { setError(err.message); }
    return false;
  }

  async function importPayments(event) {
    event.preventDefault();
    const formElement = event.currentTarget;
    setError("");
    setImporting(true);
    try {
      const result = await request("/payments/import", session.token, {
        method: "POST", body: new FormData(formElement),
      });
      formElement.reset();
      setShowImport(false);
      setNotice(`${result.importedCount} payment note${result.importedCount === 1 ? "" : "s"} imported.`);
      await loadRecords();
    } catch (err) { setError(err.message); }
    finally { setImporting(false); }
  }

  async function importInvoices(event, recordId) {
    event.preventDefault();
    const formElement = event.currentTarget;
    setError("");
    setImporting(true);
    try {
      const result = await request(`/payments/${recordId}/invoices/import`, session.token, {
        method: "POST", body: new FormData(formElement),
      });
      formElement.reset();
      const invoices = await request(`/payments/${recordId}/invoices`, session.token);
      setRecords((current) => current.map((item) => item.id === recordId ? { ...item, invoices } : item));
      setNotice(`${result.importedCount} invoice${result.importedCount === 1 ? "" : "s"} imported.`);
    } catch (err) { setError(err.message); }
    finally { setImporting(false); }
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
            <label>PF Number<input name="pfNumber" type="text" required inputMode="numeric" pattern="[0-9]{7}"
              maxLength="7" minLength="7" title="Enter exactly 7 digits" autoComplete="username"
              value={pfNumber} onChange={(event) => setPfNumber(event.target.value.replace(/[^0-9]/g, "").slice(0, 7))} /></label>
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
  const normalizedSearch = searchTerm.trim().toLowerCase();
  const visibleRecords = records.filter((record) => {
    if (selectedType !== "ALL" && record.type !== selectedType) return false;
    if (!normalizedSearch) return true;
    const searchable = [
      record.team, record.createdBy, record.submittedDate, record.type, record.details,
      record.poNumber, record.noteFileName,
      ...(record.invoices || []).flatMap((invoice) => [
        invoice.invoiceNumber, invoice.invoiceDate, invoice.utrNumber, invoice.invoiceFileName,
      ]),
    ].filter(Boolean).join(" ").toLowerCase();
    return searchable.includes(normalizedSearch);
  });
  const revenueCount = records.filter((record) => record.type === "REVENUE").length;
  const expenditureCount = records.filter((record) => record.type === "EXPENDITURE").length;
  const visibleTeamCount = new Set(records.map((record) => record.team)).size;
  return (
    <main className="app-shell">
      <header className="topbar">
        <a className="brand" href="#"><span className="brand-mark small">PD</span><span>Payment Desk</span></a>
        <div className="user-area">
          <span className="user-chip">{isAdmin ? "Administrator · All teams" : `${session.team} team`}</span>
          <span className="username">PF {session.pfNumber}</span>
          <button className="button quiet" onClick={signOut}>Sign out</button>
        </div>
      </header>
      <section className="content">
        <div className="page-heading">
          <div>
            <p className="eyebrow">{isAdmin ? "ADMIN CONTROL CENTER" : "PAYMENT REGISTER"}</p>
            <h1>{showAdminUsers ? "User management" : isAdmin ? "Team overview" : "Payment notes"}</h1>
            <p className="muted">{showAdminUsers
              ? "View accounts, reset passwords, and deactivate or reactivate users."
              : isAdmin ? "View payment notes across all teams or select a specific team."
                : `Records for the ${session.team} team. Add notes and keep invoice references together.`}</p>
          </div>
          <div className="heading-actions">
            {isAdmin && <button className="button secondary" onClick={() => setShowAdminUsers((value) => !value)}>
              {showAdminUsers ? "Payment register" : "Manage users"}
            </button>}
            {!showAdminUsers && <>
              <button className="button secondary" onClick={() => setShowImport((value) => !value)}>Import Excel</button>
              <button className="button primary" onClick={() => setShowEntry((value) => !value)}>
                <span aria-hidden="true">＋</span> New payment note
              </button>
            </>}
          </div>
        </div>

        {error && <p className="alert page-alert">{error}</p>}
        {notice && <p className="success page-alert" role="status">{notice}<button onClick={() => setNotice("")}>×</button></p>}

        {showAdminUsers && isAdmin ? (
          <AdminUsersPage session={session} setError={setError} setNotice={setNotice} />
        ) : (
        <>
        {isAdmin && (
          <section className="admin-summary" aria-label="Payment register overview">
            <div><span>Payment notes</span><strong>{records.length}</strong></div>
            <div><span>Teams represented</span><strong>{visibleTeamCount} <small>/ {TEAMS.length}</small></strong></div>
            <div><span>Revenue</span><strong>{revenueCount}</strong></div>
            <div><span>Expenditure</span><strong>{expenditureCount}</strong></div>
          </section>
        )}

        {showEntry && (
          <form className="entry-card" onSubmit={createRecord}>
            <div className="section-title"><div><h2>Payment note details</h2><p className="muted">Fields marked with * are required.</p></div><button type="button" className="icon-button" onClick={() => setShowEntry(false)} aria-label="Close">×</button></div>
            <div className="form-grid">
              <label>Date submitted *<input name="submittedDate" type="date" max={previousDateString()} required /></label>
              <label>Type *<select name="type" required defaultValue=""><option value="" disabled>Select type</option><option value="REVENUE">Revenue</option><option value="EXPENDITURE">Expenditure</option></select></label>
              {isAdmin && <label>Team *<select name="team" required defaultValue=""><option value="" disabled>Select team</option>{TEAMS.map((team) => <option key={team}>{team}</option>)}</select></label>}
              <label>PO number<input name="poNumber" maxLength="120" placeholder="e.g. PO/2025/001" /></label>
              <label className="full">Details *<textarea name="details" required maxLength="2000" rows="3" placeholder="Describe this payment" /></label>
              <label className="full">Payment note file *<input name="paymentNote" type="file" accept=".pdf,application/pdf" required /><span className="field-hint">PDF · Maximum file size: 15 MB</span></label>
            </div>
            <div className="form-actions"><button type="button" className="button quiet" onClick={() => setShowEntry(false)}>Cancel</button><button className="button primary">Save payment note</button></div>
          </form>
        )}

        {editingRecord && (
          <form className="entry-card" onSubmit={(event) => updateRecord(event, editingRecord.id)}>
            <div className="section-title">
              <div><h2>Edit payment note</h2><p className="muted">Leave the file empty to keep the current attachment.</p></div>
              <button type="button" className="icon-button" onClick={() => setEditingRecord(null)} aria-label="Close">×</button>
            </div>
            <div className="form-grid">
              <label>Date submitted *<input name="submittedDate" type="date" max={previousDateString()} required defaultValue={editingRecord.submittedDate} /></label>
              <label>Type *<select name="type" required defaultValue={editingRecord.type}>
                <option value="REVENUE">Revenue</option><option value="EXPENDITURE">Expenditure</option>
              </select></label>
              {isAdmin && <label>Team *<select name="team" required defaultValue={editingRecord.team}>
                {TEAMS.map((team) => <option key={team}>{team}</option>)}
              </select></label>}
              <label>PO number<input name="poNumber" maxLength="120" defaultValue={editingRecord.poNumber || ""} /></label>
              <label className="full">Details *<textarea name="details" required maxLength="2000" rows="3" defaultValue={editingRecord.details} /></label>
              <label className="full">Replace payment note file<input name="paymentNote" type="file" accept=".pdf,application/pdf" />
                <span className="field-hint">Current file: {editingRecord.noteFileName} · Optional · PDF · Maximum 15 MB</span></label>
            </div>
            <div className="form-actions">
              <button type="button" className="button quiet" onClick={() => setEditingRecord(null)}>Cancel</button>
              <button className="button primary">Save changes</button>
            </div>
          </form>
        )}

        {showImport && (
          <form className="entry-card import-card" onSubmit={importPayments}>
            <div className="section-title"><div><h2>Import payment notes</h2><p className="muted">Upload an .xlsx workbook. Every row must be valid; otherwise nothing is imported.</p></div><button type="button" className="icon-button" onClick={() => setShowImport(false)} aria-label="Close">×</button></div>
            <div className="form-grid">
              {isAdmin && <label>Team for imported rows *<select name="team" required defaultValue=""><option value="" disabled>Select team</option>{TEAMS.map((team) => <option key={team}>{team}</option>)}</select></label>}
              <label className={isAdmin ? "" : "full"}>Excel workbook *<input name="workbook" type="file" accept=".xlsx" required /><span className="field-hint">Up to 5,000 rows. File paths must point inside the backend import folder.</span></label>
            </div>
            <p className="field-hint import-columns">Required columns: Date submitted, Type, Details, PO Number, Payment Note (local directory path).</p>
            <div className="form-actions"><button type="button" className="button quiet" onClick={() => setShowImport(false)}>Cancel</button><button className="button primary" disabled={importing}>{importing ? "Importing…" : "Import payment notes"}</button></div>
          </form>
        )}

        <section className="table-card">
          <div className="table-heading"><div><h2>{isAdmin ? "All team payment notes" : "All payment notes"}</h2><p className="muted">{visibleRecords.length}{normalizedSearch || selectedType !== "ALL" ? ` of ${records.length}` : ""} {visibleRecords.length === 1 ? "record" : "records"}</p></div>
            <div className="table-tools">
              {isAdmin && <label className="team-filter">Team
                <select value={selectedTeam} onChange={(event) => setSelectedTeam(event.target.value)}>
                  <option value="ALL">All teams</option>
                  {TEAMS.map((team) => <option key={team} value={team}>{team}</option>)}
                </select>
              </label>}
              <label className="team-filter">Type
                <select value={selectedType} onChange={(event) => setSelectedType(event.target.value)}>
                  <option value="ALL">All types</option>
                  <option value="REVENUE">Revenue</option>
                  <option value="EXPENDITURE">Expenditure</option>
                </select>
              </label>
              <label className="search-filter">Search
                <input type="search" value={searchTerm} onChange={(event) => setSearchTerm(event.target.value)}
                  placeholder="PO, details, invoice, UTR…" />
              </label>
              <button className="button quiet" onClick={loadRecords}>Refresh</button>
            </div>
          </div>
          {busy ? <div className="empty-state">Loading records…</div> : visibleRecords.length === 0 ? (
            <div className="empty-state"><div className="empty-icon">↗</div><h3>{records.length ? "No matching payment notes" : "No payment notes yet"}</h3><p>{records.length ? "Try another search or filter." : "Create a payment note to start your register."}</p>{!records.length && <button className="button secondary" onClick={() => setShowEntry(true)}>Add first note</button>}</div>
          ) : (
            <div className="table-scroll"><table>
              <thead><tr><th>Date submitted</th>{isAdmin && <th>Team</th>}<th>Type</th><th>Details</th><th>PO number</th><th>Payment note</th><th>Actions</th><th>Created at</th><th>Modified at</th></tr></thead>
              <tbody>{visibleRecords.map((record) => (
                <FragmentRow key={record.id} record={record} isAdmin={isAdmin} session={session}
                  expanded={expanded === record.id} onToggle={() => openInvoices(record)}
                  onEditPayment={() => setEditingRecord(record)}
                  importing={importing} onAddInvoice={addInvoice} onImportInvoices={importInvoices}
                  onEditInvoice={updateInvoice}
                  onError={setError} onPreview={setPreviewFile} />
              ))}</tbody>
            </table></div>
          )}
        </section>
        </>
        )}
      </section>
      {previewFile && (
        <div className="preview-backdrop" onMouseDown={(event) => {
          if (event.target === event.currentTarget) setPreviewFile(null);
        }}>
          <section className="preview-dialog" role="dialog" aria-modal="true" aria-labelledby="preview-title">
            <header className="preview-header">
              <div><h2 id="preview-title">Document preview</h2><p className="muted">{previewFile.name}</p></div>
              <button className="icon-button" onClick={() => setPreviewFile(null)} aria-label="Close preview">×</button>
            </header>
            <iframe className="document-preview" src={previewFile.url} title={`Document preview: ${previewFile.name}`} />
          </section>
        </div>
      )}
    </main>
  );
}

function FragmentRow({ record, isAdmin, session, expanded, onToggle, onEditPayment, onAddInvoice,
                       importing, onImportInvoices, onEditInvoice, onError, onPreview }) {
  const [editingInvoiceId, setEditingInvoiceId] = useState(null);

  async function fetchFile(path) {
    const response = await fetch(`${API}${path}`, {
      headers: { Authorization: "Bearer " + session.token },
    });
    if (!response.ok) throw new Error("Unable to retrieve file.");
    return response.blob();
  }

  async function previewFile(path, name) {
    onError("");
    try {
      const blob = await fetchFile(path);
      onPreview({ url: URL.createObjectURL(blob), name });
    } catch (error) { onError(error.message); }
  }

  async function downloadFile(path, name) {
    onError("");
    try {
      const blob = await fetchFile(`${path}?download=true`);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = name;
      anchor.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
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
        <td><div className="file-actions">
          <span className="file-name">{record.noteFileName}</span>
          {record.noteFileName.toLowerCase().endsWith(".pdf") && <button className="file-link preview-button" onClick={() => previewFile(`/payments/${record.id}/payment-note`, record.noteFileName)}>Preview</button>}
          <button className="download-button" title="Download payment note" aria-label="Download payment note" onClick={() => downloadFile(`/payments/${record.id}/payment-note`, record.noteFileName)}>↓</button>
        </div></td>
        <td><div className="row-actions">
          <button className="invoice-toggle" onClick={onToggle}>{expanded ? "Hide" : `View ${record.invoices?.length ? `(${record.invoices.length})` : ""}`} invoices</button>
          <button className="file-link" onClick={onEditPayment}>Edit note</button>
        </div></td>
        <td className="nowrap">{formatTimestamp(record.createdAt)}</td>
        <td className="nowrap">{formatTimestamp(record.updatedAt)}</td>
      </tr>
      {expanded && <tr className="invoice-row"><td colSpan={isAdmin ? 9 : 8}>
        <div className="invoice-panel">
          <div className="invoice-panel-heading"><div><h3>Invoices</h3><p className="muted">Invoice numbers, dates and UTR references for this payment.</p></div></div>
          {record.invoices?.length ? <div className="table-scroll"><table className="invoice-table">
            <thead><tr><th>Invoice no.</th><th>Invoice date</th><th>UTR no.</th><th>Invoice file</th><th>Actions</th><th>Created at</th><th>Modified at</th></tr></thead>
            <tbody>{record.invoices.map((invoice) => (
              <Fragment key={invoice.id}>
                <tr>
                  <td>{invoice.invoiceNumber}</td><td>{invoice.invoiceDate}</td><td>{invoice.utrNumber || "—"}</td>
                  <td>{invoice.invoiceFileName ? <div className="file-actions"><span className="file-name">{invoice.invoiceFileName}</span>
                    {PREVIEWABLE_FILE.test(invoice.invoiceFileName) && <button className="file-link preview-button" onClick={() => previewFile(`/payments/${record.id}/invoices/${invoice.id}/file`, invoice.invoiceFileName)}>Preview</button>}
                    <button className="download-button" title="Download invoice" aria-label="Download invoice" onClick={() => downloadFile(`/payments/${record.id}/invoices/${invoice.id}/file`, invoice.invoiceFileName)}>↓</button>
                  </div> : "—"}</td>
                  <td><button type="button" className="file-link" onClick={() => setEditingInvoiceId(
                    editingInvoiceId === invoice.id ? null : invoice.id,
                  )}>{editingInvoiceId === invoice.id ? "Cancel" : "Edit"}</button></td>
                  <td className="nowrap">{formatTimestamp(invoice.createdAt)}</td>
                  <td className="nowrap">{formatTimestamp(invoice.updatedAt)}</td>
                </tr>
                {editingInvoiceId === invoice.id && <tr>
                  <td colSpan="7">
                    <form className="invoice-edit-form" onSubmit={async (event) => {
                      const updated = await onEditInvoice(event, record.id, invoice.id, record.submittedDate);
                      if (updated) setEditingInvoiceId(null);
                    }}>
                      <label>Invoice no.<input name="invoiceNumber" required maxLength="120" defaultValue={invoice.invoiceNumber} /></label>
                      <label>Invoice date<input name="invoiceDate" type="date" min={record.submittedDate} required defaultValue={invoice.invoiceDate} /></label>
                      <label>UTR no.<input name="utrNumber" maxLength="120" defaultValue={invoice.utrNumber || ""} /></label>
                      <label>Replace invoice file<input name="invoiceFile" type="file" accept=".pdf,.png,.jpg,.jpeg" />
                        <span className="field-hint">{invoice.invoiceFileName ? `Current file: ${invoice.invoiceFileName}` : "Optional · PDF or image"}</span></label>
                      <button className="button secondary">Save invoice</button>
                    </form>
                  </td>
                </tr>}
              </Fragment>
            ))}</tbody>
          </table></div> : <p className="muted no-invoices">No invoices added yet.</p>}
          <form className="invoice-import-form" onSubmit={(event) => onImportInvoices(event, record.id)}>
            <label>Import invoice rows from Excel<input name="workbook" type="file" accept=".xlsx" required /><span className="field-hint">Required columns: invoice_no, invoice_date, UTR_no, invoice file (local directory path). Paths must be inside the backend import folder.</span></label>
            <button className="button secondary" disabled={importing}>{importing ? "Importing…" : "Import invoices"}</button>
          </form>
          <form className="invoice-form" onSubmit={(event) => onAddInvoice(event, record.id)}>
            <input type="hidden" name="submittedDate" value={record.submittedDate} />
            <label>Invoice no.<input name="invoiceNumber" required maxLength="120" /></label>
            <label>Invoice date<input name="invoiceDate" type="date" min={record.submittedDate} required /></label>
            <label>UTR no.<input name="utrNumber" maxLength="120" /></label>
            <label>Upload invoice<input name="invoiceFile" type="file" accept=".pdf,.png,.jpg,.jpeg" /><span className="field-hint">Optional · PDF or image</span></label>
            <button className="button secondary">Add invoice</button>
          </form>
        </div>
      </td></tr>}
    </>
  );
}

function AdminUsersPage({ session, setError, setNotice }) {
  const [users, setUsers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [resettingUserId, setResettingUserId] = useState(null);

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError("");
    try { setUsers(await request("/admin/users", session.token)); }
    catch (err) { setError(err.message); }
    finally { setLoading(false); }
  }, [session.token, setError]);

  useEffect(() => { loadUsers(); }, [loadUsers]);

  async function resetPassword(event, user) {
    event.preventDefault();
    setError("");
    const formElement = event.currentTarget;
    const password = new FormData(formElement).get("password");
    try {
      await request(`/admin/users/${user.id}/password`, session.token, {
        method: "PUT",
        body: JSON.stringify({ password }),
      });
      formElement.reset();
      setResettingUserId(null);
      setNotice(`Password reset for PF ${user.pfNumber}. Share the new password securely.`);
      await loadUsers();
    } catch (err) { setError(err.message); }
  }

  async function toggleActive(user) {
    const active = !user.active;
    if (!active && !window.confirm(
      `Deactivate PF ${user.pfNumber}? They will no longer be able to sign in.`,
    )) return;
    setError("");
    try {
      await request(`/admin/users/${user.id}/status`, session.token, {
        method: "PUT",
        body: JSON.stringify({ active }),
      });
      setNotice(`PF ${user.pfNumber} is now ${active ? "active" : "inactive"}.`);
      await loadUsers();
    } catch (err) { setError(err.message); }
  }

  return (
    <section className="table-card admin-users-card">
      <div className="table-heading">
        <div><h2>All users</h2><p className="muted">Password resets do not delete users or their payment history.</p></div>
        <button className="button quiet" onClick={loadUsers} disabled={loading}>Refresh</button>
      </div>
      {loading ? <div className="empty-state">Loading users…</div> : users.length === 0 ? (
        <div className="empty-state">No users found.</div>
      ) : (
        <div className="table-scroll"><table className="users-table">
          <thead><tr><th>PF number</th><th>Team</th><th>Role</th><th>Status</th><th>Created at</th><th>Modified at</th><th>Actions</th></tr></thead>
          <tbody>{users.map((user) => (
            <tr key={user.id}>
              <td className="nowrap">{user.pfNumber}</td>
              <td>{user.team || "—"}</td>
              <td>{user.role}</td>
              <td><span className={`status-badge ${user.active ? "active" : "inactive"}`}>
                {user.active ? "Active" : "Inactive"}
              </span></td>
              <td className="nowrap">{formatTimestamp(user.createdAt)}</td>
              <td className="nowrap">{formatTimestamp(user.updatedAt)}</td>
              <td className="user-actions-cell">
                <div className="row-actions">
                  <button className="file-link" onClick={() => setResettingUserId(
                    resettingUserId === user.id ? null : user.id,
                  )}>{resettingUserId === user.id ? "Cancel reset" : "Reset password"}</button>
                  <button className="file-link" disabled={user.pfNumber === session.pfNumber && user.active}
                    onClick={() => toggleActive(user)}>{user.active ? "Deactivate" : "Activate"}</button>
                </div>
                {resettingUserId === user.id && (
                  <form className="password-reset-form" onSubmit={(event) => resetPassword(event, user)}>
                    <label>Temporary password<input name="password" type="password" required minLength="8" maxLength="72" autoComplete="new-password" /></label>
                    <button className="button secondary">Set password</button>
                  </form>
                )}
              </td>
            </tr>
          ))}</tbody>
        </table></div>
      )}
    </section>
  );
}

function localDateString(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function formatTimestamp(value) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString(undefined, {
    dateStyle: "medium",
    timeStyle: "medium",
  });
}

function previousDateString() {
  const yesterday = new Date();
  yesterday.setDate(yesterday.getDate() - 1);
  return localDateString(yesterday);
}

export default App;
