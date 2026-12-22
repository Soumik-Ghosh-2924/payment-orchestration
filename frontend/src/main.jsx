import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import {
  Activity, ArrowDownRight, ArrowRight, Check, CheckCircle2, CircleAlert,
  Clock3, Copy, CreditCard, ExternalLink, Fingerprint, Gauge, KeyRound,
  Layers3, LoaderCircle, Plus, RefreshCw, Server, ShieldCheck, Sparkles,
  Terminal, WalletCards, XCircle, Zap,
} from 'lucide-react';
import './styles.css';

const API_BASE = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '');
const HISTORY_KEY = 'payflow-demo-history-v1';
const TERMINAL = new Set(['SUCCESS', 'FAILED']);
const money = (amount, currency = 'INR') => {
  try { return new Intl.NumberFormat('en-IN', { style: 'currency', currency, maximumFractionDigits: 0 }).format(amount); }
  catch { return `${currency} ${amount}`; }
};
const newKey = () => `demo-${crypto.randomUUID()}`;
const readHistory = () => {
  try { return JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]'); }
  catch { return []; }
};

function App() {
  const [form, setForm] = useState({ userId: 'demo-user-001', amount: '1499', currency: 'INR', receiverContactNumber: '9876543210', idempotencyKey: newKey() });
  const [history, setHistory] = useState(readHistory);
  const [selectedId, setSelectedId] = useState(readHistory()[0]?.paymentId || '');
  const [busy, setBusy] = useState(false);
  const [polling, setPolling] = useState(false);
  const [notice, setNotice] = useState(null);
  const [lastHttp, setLastHttp] = useState(null);
  const [showPayload, setShowPayload] = useState(false);
  const pollTimer = useRef(null);
  const selected = history.find((item) => item.paymentId === selectedId) || null;

  useEffect(() => () => clearTimeout(pollTimer.current), []);
  useEffect(() => { localStorage.setItem(HISTORY_KEY, JSON.stringify(history.slice(0, 30))); }, [history]);

  const updateRecord = useCallback((paymentId, patch) => {
    setHistory((items) => items.map((item) => item.paymentId === paymentId ? { ...item, ...patch, updatedAt: new Date().toISOString() } : item));
  }, []);

  const requestStatus = useCallback(async (paymentId, silent = false) => {
    try {
      const response = await fetch(`${API_BASE}/payment/${encodeURIComponent(paymentId)}`);
      const data = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(data.message || `Status request failed (${response.status})`);
      updateRecord(paymentId, { status: data.status || 'UNKNOWN' });
      if (TERMINAL.has(data.status)) {
        setPolling(false);
        clearTimeout(pollTimer.current);
        if (!silent) setNotice({ type: data.status === 'SUCCESS' ? 'success' : 'error', text: `Payment reached ${data.status}.` });
        return data;
      }
      return data;
    } catch (error) {
      if (!silent) setNotice({ type: 'error', text: error.message || 'Unable to reach Payment Service.' });
      return null;
    }
  }, [updateRecord]);

  const startPolling = useCallback((paymentId) => {
    clearTimeout(pollTimer.current);
    setPolling(true);
    let attempts = 0;
    const tick = async () => {
      attempts += 1;
      const result = await requestStatus(paymentId, true);
      if (result && TERMINAL.has(result.status)) return;
      if (attempts >= 45) {
        setPolling(false);
        setNotice({ type: 'info', text: 'Polling paused after 90 seconds. Use Refresh status to check again.' });
        return;
      }
      pollTimer.current = setTimeout(tick, 2000);
    };
    tick();
  }, [requestStatus]);

  const payload = useMemo(() => ({
    userId: form.userId.trim(),
    amount: Number(form.amount),
    receiverContactNumber: Number(form.receiverContactNumber),
    idempotencyKey: form.idempotencyKey.trim(),
    currency: form.currency,
  }), [form]);

  const submitPayment = async (mode = 'normal', payloadOverride = null) => {
    if (busy) return;
    const requestPayload = payloadOverride || payload;
    if (!requestPayload.userId || !requestPayload.idempotencyKey || !Number.isSafeInteger(requestPayload.amount) || requestPayload.amount <= 0 || !Number.isSafeInteger(requestPayload.receiverContactNumber)) {
      setNotice({ type: 'error', text: 'Enter a user ID, positive whole-number amount, valid contact number and idempotency key.' });
      return;
    }
    setBusy(true); setNotice(null); setLastHttp(null);
    try {
      const response = await fetch(`${API_BASE}/payment`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(requestPayload),
      });
      const data = await response.json().catch(() => ({}));
      setLastHttp(response.status);
      if (response.status === 409) {
        setNotice({ type: 'error', text: 'HTTP 409 — this idempotency key was already used with a different request payload.' });
        return;
      }
      if (!response.ok) throw new Error(data.message || data.error || `Payment request failed (${response.status})`);
      if (!data.paymentId) throw new Error('Payment Service response did not contain a paymentId.');
      const record = {
        paymentId: data.paymentId, status: data.status || 'PROCESSING', amount: data.amount ?? requestPayload.amount,
        currency: requestPayload.currency, userId: requestPayload.userId, idempotencyKey: requestPayload.idempotencyKey,
        createdAt: new Date().toISOString(), updatedAt: new Date().toISOString(), httpStatus: response.status,
      };
      setHistory((items) => [record, ...items.filter((item) => item.paymentId !== record.paymentId)].slice(0, 30));
      setSelectedId(record.paymentId);
      setNotice({ type: 'success', text: mode === 'replay' ? `HTTP ${response.status} — existing payment returned: ${record.paymentId}` : `Payment accepted: ${record.paymentId}` });
      if (!TERMINAL.has(record.status)) startPolling(record.paymentId);
      else setPolling(false);
    } catch (error) {
      setNotice({ type: 'error', text: error.message || 'Unable to create payment. Check that the backend is running.' });
    } finally { setBusy(false); }
  };

  const refreshSelected = async () => {
    if (!selected) return;
    const result = await requestStatus(selected.paymentId);
    if (result && !TERMINAL.has(result.status)) startPolling(selected.paymentId);
  };

  const replaySame = () => submitPayment('replay');
  const replayDifferent = () => {
    const nextAmount = Number(form.amount) + 1;
    setForm((current) => ({ ...current, amount: String(nextAmount) }));
    submitPayment('conflict', { ...payload, amount: nextAmount });
  };

  const copy = async (value) => {
    try { await navigator.clipboard.writeText(value); setNotice({ type: 'success', text: 'Copied to clipboard.' }); }
    catch { setNotice({ type: 'info', text: value }); }
  };

  const statusClass = (status = 'UNKNOWN') => `status status-${status.toLowerCase()}`;
  const formatTime = (value) => value ? new Date(value).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' }) : '—';

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><div className="brand-mark"><WalletCards size={21} /></div><div><strong>payflow<span>.</span></strong><small>ORCHESTRATOR CONSOLE</small></div></div>
      <div className="side-label">WORKSPACE</div>
      <div className="nav-item active"><Gauge size={17} /> Overview <span className="nav-dot" /></div>
      <div className="nav-item"><CreditCard size={17} /> Payments</div>
      <div className="nav-item"><Layers3 size={17} /> Architecture</div>
      <div className="sidebar-bottom">
        <div className="env-card"><div className="env-top"><span className="pulse" /> LOCAL ENVIRONMENT</div><strong>Payment Service</strong><small>localhost:8085</small><div className="env-divider"/><div className="env-service"><span className="service-dot green"/> Transaction Service <span className="port">:8081</span></div><div className="env-service"><span className="service-dot green"/> Kafka <span className="port">:9092</span></div><div className="env-service"><span className="service-dot green"/> Redis <span className="port">:6379</span></div></div>
        <div className="sidebar-foot">DEMO BUILD <span>v1.0.0</span></div>
      </div>
    </aside>

    <main className="main-content">
      <header className="topbar"><div className="breadcrumb">Workspace <span>/</span> <b>Overview</b></div><div className="topbar-right"><span className="live-label"><i/> API CONSOLE</span><div className="avatar">PO</div></div></header>
      <section className="page-heading"><div><div className="eyebrow"><Sparkles size={13}/> EVENT-DRIVEN PAYMENTS</div><h1>Payment orchestration</h1><p>Submit a payment and watch it move through the distributed workflow.</p></div><div className="heading-chip"><Activity size={15}/> Interactive demo</div></section>

      <section className="metrics-grid">
        <div className="metric-card"><div className="metric-icon violet"><CreditCard size={18}/></div><div className="metric-label">SESSION PAYMENTS</div><strong>{history.length}</strong><small>Tracked in this browser</small></div>
        <div className="metric-card"><div className="metric-icon amber"><Clock3 size={18}/></div><div className="metric-label">PROCESSING</div><strong>{history.filter(x => x.status === 'PROCESSING' || x.status === 'CREATED').length}</strong><small>Awaiting provider result</small></div>
        <div className="metric-card"><div className="metric-icon green"><CheckCircle2 size={18}/></div><div className="metric-label">SUCCESSFUL</div><strong>{history.filter(x => x.status === 'SUCCESS').length}</strong><small>Terminal payments</small></div>
        <div className="metric-card"><div className="metric-icon blue"><ShieldCheck size={18}/></div><div className="metric-label">IDEMPOTENCY</div><strong>ON</strong><small>Database-backed protection</small></div>
      </section>

      <div className="content-grid">
        <section className="panel create-panel">
          <div className="panel-header"><div><div className="section-kicker">01 / PAYMENT REQUEST</div><h2>Create a payment</h2><p>Send a request to the Payment Service API.</p></div><div className="panel-icon"><Plus size={18}/></div></div>
          <form onSubmit={(e) => { e.preventDefault(); submitPayment(); }}>
            <div className="field-row"><label className="field"><span>USER ID</span><input value={form.userId} onChange={e => setForm({...form, userId:e.target.value})} placeholder="demo-user-001"/></label><label className="field amount-field"><span>AMOUNT</span><div className="amount-input"><b>₹</b><input type="number" min="1" step="1" value={form.amount} onChange={e => setForm({...form, amount:e.target.value})}/></div></label></div>
            <div className="field-row"><label className="field"><span>CURRENCY</span><select value={form.currency} onChange={e => setForm({...form, currency:e.target.value})}><option value="INR">INR — Indian Rupee</option><option value="USD">USD — US Dollar</option><option value="EUR">EUR — Euro</option><option value="GBP">GBP — Pound Sterling</option></select></label><label className="field"><span>RECEIVER CONTACT</span><input type="number" value={form.receiverContactNumber} onChange={e => setForm({...form, receiverContactNumber:e.target.value})} placeholder="9876543210"/></label></div>
            <label className="field"><span className="label-with-icon"><KeyRound size={13}/> IDEMPOTENCY KEY</span><div className="key-input"><input value={form.idempotencyKey} onChange={e => setForm({...form, idempotencyKey:e.target.value})}/><button type="button" className="icon-button" title="Generate new key" onClick={() => setForm({...form, idempotencyKey:newKey()})}><RefreshCw size={15}/></button></div><small className="field-hint">Reuse this key to test duplicate-request protection.</small></label>
            <button className="primary-button" type="submit" disabled={busy}>{busy ? <LoaderCircle className="spin" size={17}/> : <Zap size={16}/>} {busy ? 'Submitting…' : 'Submit payment'} <ArrowRight size={16}/></button>
          </form>
          {notice && <div className={`notice ${notice.type}`}><span>{notice.type === 'error' ? <CircleAlert size={16}/> : notice.type === 'success' ? <CheckCircle2 size={16}/> : <Activity size={16}/>}</span><p>{notice.text}</p><button onClick={() => setNotice(null)} aria-label="Dismiss"><XCircle size={15}/></button></div>}
          {lastHttp && <div className="http-result"><span>LAST RESPONSE</span><b className={lastHttp === 409 ? 'http-conflict' : 'http-ok'}>HTTP {lastHttp}</b></div>}
          <div className="payload-toggle"><button type="button" onClick={() => setShowPayload(!showPayload)}><Terminal size={14}/>{showPayload ? 'Hide' : 'View'} request payload <span>{showPayload ? '−' : '+'}</span></button></div>
          {showPayload && <pre className="payload"><code>{JSON.stringify(payload, null, 2)}</code></pre>}
        </section>

        <section className="panel idempotency-panel">
          <div className="panel-header"><div><div className="section-kicker">02 / RESILIENCE TEST</div><h2>Idempotency playground</h2><p>Demonstrate safe retries and key conflicts.</p></div><div className="panel-icon shield"><Fingerprint size={19}/></div></div>
          <div className="test-step"><div className="step-number">A</div><div className="step-copy"><strong>Same key + same payload</strong><small>Expect the original payment and payment ID.</small></div><span className="expected success-text">HTTP 200</span></div>
          <button className="secondary-button" onClick={replaySame} disabled={busy}><RefreshCw size={15}/> Replay identical request</button>
          <div className="test-step"><div className="step-number">B</div><div className="step-copy"><strong>Same key + changed payload</strong><small>Increase amount by ₹1, then submit with the same key.</small></div><span className="expected danger-text">HTTP 409</span></div>
          <button className="secondary-button" onClick={replayDifferent} disabled={busy}><ArrowDownRight size={15}/> Submit changed payload (expect 409)</button>
          <div className="test-tip"><ShieldCheck size={16}/><p>PostgreSQL's unique idempotency constraint remains the final safeguard; Redis is an optional cache.</p></div>
        </section>
      </div>

      <section className="panel tracker-panel">
        <div className="panel-header tracker-heading"><div><div className="section-kicker">03 / LIFECYCLE OBSERVABILITY</div><h2>Payment tracker</h2><p>Select a payment to inspect its current lifecycle state.</p></div><button className="refresh-button" onClick={refreshSelected} disabled={!selected}><RefreshCw size={15}/> Refresh status</button></div>
        {history.length === 0 ? <div className="empty-state"><div className="empty-icon"><WalletCards size={23}/></div><strong>No payments yet</strong><p>Create a payment to see its status and request history here.</p></div> : <div className="tracker-layout"><div className="payment-list"><div className="list-head"><span>PAYMENT</span><span>STATUS</span></div>{history.map(item => <button key={item.paymentId} className={`payment-row ${selectedId === item.paymentId ? 'selected' : ''}`} onClick={() => setSelectedId(item.paymentId)}><div className="payment-row-main"><span className="payment-glyph"><CreditCard size={15}/></span><span><b>{item.paymentId.slice(0, 13)}…</b><small>{formatTime(item.createdAt)} · {money(item.amount, item.currency)}</small></span></div><span className={statusClass(item.status)}>{item.status}</span></button>)}</div>
          <div className="payment-detail">{selected ? <><div className="detail-top"><div><span className="detail-caption">SELECTED PAYMENT</span><div className="detail-id">{selected.paymentId}<button className="copy-button" onClick={() => copy(selected.paymentId)} title="Copy payment ID"><Copy size={14}/></button></div></div><span className={statusClass(selected.status)}>{selected.status}</span></div><div className="detail-stats"><div><small>AMOUNT</small><strong>{money(selected.amount, selected.currency)}</strong></div><div><small>HTTP RESPONSE</small><strong>{selected.httpStatus || '—'}</strong></div><div><small>LAST UPDATED</small><strong>{formatTime(selected.updatedAt)}</strong></div></div><div className="lifecycle"><div className="lifecycle-title"><span>PAYMENT LIFECYCLE</span>{polling && selectedId === selected.paymentId && <em><i/> AUTO-POLLING</em>}</div><div className="lifecycle-track"><div className="life-node done"><span><Check size={12}/></span><small>REQUEST</small></div><div className={`life-line ${selected.status !== 'CREATED' ? 'done' : ''}`}/><div className={`life-node ${['PROCESSING','SUCCESS','FAILED'].includes(selected.status) ? 'done' : ''}`}><span>{['SUCCESS','FAILED'].includes(selected.status) ? <Check size={12}/> : <LoaderCircle size={12}/>}</span><small>PROCESSING</small></div><div className={`life-line ${TERMINAL.has(selected.status) ? 'done' : ''}`}/><div className={`life-node ${TERMINAL.has(selected.status) ? 'done terminal' : ''}`}><span>{TERMINAL.has(selected.status) ? <Check size={12}/> : <Clock3 size={12}/>}</span><small>RESULT</small></div></div></div><div className="provider-note"><div className="provider-note-icon"><Server size={16}/></div><p><b>Provider execution details</b><span>The Transaction Service persists provider name, provider transaction ID and response in MongoDB. This project version does not expose a transaction-read API yet, so those fields are not displayed here.</span></p></div></> : <div className="empty-detail">Select a payment from the list.</div>}</div></div>}
      </section>

      <section className="architecture-strip"><div className="arch-title"><span className="section-kicker">UNDER THE HOOD</span><strong>One request. Two services. Event-driven execution.</strong></div><div className="arch-flow"><div className="arch-node"><span className="arch-symbol purple"><CreditCard size={15}/></span><b>Payment API</b><small>Spring Boot · 8085</small></div><ArrowRight className="arch-arrow" size={17}/><div className="arch-node"><span className="arch-symbol orange"><Zap size={15}/></span><b>Kafka</b><small>Async events</small></div><ArrowRight className="arch-arrow" size={17}/><div className="arch-node"><span className="arch-symbol blue"><Layers3 size={15}/></span><b>Transaction</b><small>Spring Boot · 8081</small></div><ArrowRight className="arch-arrow" size={17}/><div className="arch-node"><span className="arch-symbol green"><CheckCircle2 size={15}/></span><b>Final status</b><small>PostgreSQL</small></div></div></section>
      <footer className="footer"><span>PAYFLOW DEMO CONSOLE</span><span>Simulated providers · No real money is moved</span></footer>
    </main>
  </div>;
}

createRoot(document.getElementById('root')).render(<App />);
