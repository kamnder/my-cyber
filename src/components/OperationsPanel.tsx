"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent } from "react";
import { addDoc, collection, doc, getDocs, query, runTransaction, serverTimestamp, where, writeBatch } from "firebase/firestore";
import type { Firestore } from "firebase/firestore";
import { Activity, BellRing, Clock3, Plus, Printer, Wallet } from "lucide-react";
import { calculateSessionAmount, formatDuration, formatEgp, getSessionRemainingMs, retainRecentTransactions, summarizeLedger, type LedgerRecord, type SessionRecord } from "@/lib/operations";
import { playSessionAlarm, prepareSessionAlarm } from "@/lib/alarm";
import { readCachedSnapshot, writeCachedSnapshot } from "@/lib/local-cache";
import DrinksPanel from "@/components/DrinksPanel";

type DeviceOption = { id: string; name: string; rate: number; status: string };
type Props = {
  db: Firestore; shopId: string; userId: string; shopName: string; shopLogo?: string | null;
  devices: DeviceOption[]; preferredDeviceId?: string; onDeviceSelected?: () => void;
  onRefresh: () => Promise<void>;
};
type LedgerView = LedgerRecord & { createdAt?: number };
type Invoice = { number: string; deviceName: string; startedAt: number; endedAt: number; amount: number; sessionAmount: number; drinkAmount: number; duration: string };

const moneyInput = (value: string) => Math.round(Number(value) * 100);
const recentWindow = 90 * 24 * 60 * 60 * 1000;

declare global { interface Window { MyCyberTV?: { setScreenState: (deviceName: string, active: boolean) => boolean; pairScreen: (host: string, pin: string, deviceName: string) => string; controlScreen: (deviceName: string, action: string) => string } } }

function sendLocalTvState(deviceName: string, active: boolean): boolean {
  try { return window.MyCyberTV?.setScreenState(deviceName, active) === true; }
  catch { return false; }
}

export default function OperationsPanel({ db, shopId, userId, shopName, shopLogo, devices, preferredDeviceId, onDeviceSelected, onRefresh }: Props) {
  const [sessions, setSessions] = useState<SessionRecord[]>([]);
  const [ledger, setLedger] = useState<LedgerView[]>([]);
  const [selectedDevice, setSelectedDevice] = useState("");
  const [sessionMode, setSessionMode] = useState<"open" | "timed">("timed");
  const [minutes, setMinutes] = useState("60");
  const [expenseTitle, setExpenseTitle] = useState("");
  const [expenseAmount, setExpenseAmount] = useState("");
  const [busy, setBusy] = useState(false);
  const [online, setOnline] = useState(true);
  const [message, setMessage] = useState("");
  const [tick, setTick] = useState(Date.now());
  const [lastInvoice, setLastInvoice] = useState<Invoice | null>(null);
  const alarmed = useRef<Set<string>>(new Set());
  const finishSessionRef = useRef<(session: SessionRecord, automatic?: boolean) => Promise<void>>(async () => {});

  const sessionsPath = useMemo(() => collection(db, "shops", shopId, "sessions"), [db, shopId]);
  const ledgerPath = useMemo(() => collection(db, "shops", shopId, "transactions"), [db, shopId]);

  const refresh = useCallback(async (forceRemote = false) => {
    const cacheKey = `workspace:${shopId}`;
    try {
      const cached = await readCachedSnapshot<{sessions: SessionRecord[]; ledger: LedgerView[]}>(cacheKey);
      if (cached) {
        setSessions(cached.sessions); setLedger(cached.ledger);
        if (!forceRemote) return;
      }
    } catch { /* Cache is optional. */ }
    const [sessionSnap, ledgerSnap] = await Promise.all([
      getDocs(query(sessionsPath, where("status", "==", "active"))),
      getDocs(query(ledgerPath, where("occurredAt", ">=", Date.now() - recentWindow)))
    ]);
    const nextSessions = sessionSnap.docs.map(item => ({ id: item.id, ...item.data() } as SessionRecord));
    const nextLedger = retainRecentTransactions(ledgerSnap.docs.map(item => ({ id: item.id, ...item.data() } as LedgerView)));
    setSessions(nextSessions); setLedger(nextLedger);
    try { await writeCachedSnapshot(cacheKey, { sessions: nextSessions, ledger: nextLedger }); } catch { /* Cache is optional. */ }
  }, [ledgerPath, sessionsPath, shopId]);

  useEffect(() => { void refresh(true).catch(error => setMessage(error instanceof Error ? error.message : "تعذر تحميل البيانات من قاعدة البيانات.")); }, [refresh]);
  useEffect(() => { const timer = window.setInterval(() => setTick(Date.now()), 1000); return () => window.clearInterval(timer); }, []);
  useEffect(() => {
    const update = () => {
      setOnline(navigator.onLine);
      if (navigator.onLine) {
        void refresh(true).then(onRefresh).catch(error => setMessage("عاد الاتصال لكن تعذرت المزامنة: " + (error instanceof Error ? error.message : "خطأ")));
      }
    };
    update();
    window.addEventListener("online", update);
    window.addEventListener("offline", update);
    return () => { window.removeEventListener("online", update); window.removeEventListener("offline", update); };
  }, [refresh, onRefresh]);
  useEffect(() => {
    if (!preferredDeviceId) return;
    if (devices.some(device => device.id === preferredDeviceId && device.status === "متاح")) setSelectedDevice(preferredDeviceId);
    onDeviceSelected?.();
  }, [preferredDeviceId, devices, onDeviceSelected]);

  useEffect(() => {
    if (busy) return;
    const expiredSession = sessions.find(session =>
      getSessionRemainingMs(session, tick) === 0 && !alarmed.current.has(session.id)
    );
    if (!expiredSession) return;

    // Claim this session before starting the async close to prevent duplicate invoices.
    alarmed.current.add(expiredSession.id);
    playSessionAlarm();
    if ("Notification" in window && Notification.permission === "granted") {
      new Notification("انتهى وقت الجلسة", { body: `سيتم إنهاء جلسة ${expiredSession.deviceName} وإظلام الشاشة تلقائياً.` });
    }
    void finishSessionRef.current(expiredSession, true);
  }, [sessions, tick, busy]);

  const summary = useMemo(() => summarizeLedger(ledger), [ledger]);
  const netProfit = summary.sessionIncome + summary.drinkIncome - summary.expenses;
  const cashBalance = summary.cashSessionIncome + summary.drinkIncome + summary.deposits - summary.withdrawals - summary.expenses;
  const dailyBars = useMemo(() => {
    const days = Array.from({ length: 7 }, (_, index) => {
      const date = new Date();
      date.setHours(0, 0, 0, 0);
      date.setDate(date.getDate() - (6 - index));
      const key = date.toLocaleDateString("en-CA");
      return { key, label: date.toLocaleDateString("ar-EG", { weekday: "short" }), income: 0, expenses: 0 };
    });
    const byDay = new Map(days.map(day => [day.key, day]));
    ledger.forEach(record => {
      const key = new Date(record.occurredAt).toLocaleDateString("en-CA");
      const day = byDay.get(key);
      if (!day) return;
      if (record.kind === "expense") day.expenses += record.amountPiasters;
      else if (record.kind === "session_income" || record.kind === "drink_sale" || record.kind === "customer_charge") day.income += record.amountPiasters;
    });
    return days;
  }, [ledger, tick]);
  const chartMax = Math.max(1, ...dailyBars.flatMap(day => [day.income, day.expenses]));
  const availableDevices = devices.filter(device => device.status === "متاح");

  async function startSession(event: FormEvent) {
    event.preventDefault();
    const device = devices.find(item => item.id === selectedDevice);
    const planned = Number(minutes);
    if (!device || device.status !== "متاح" || (sessionMode === "timed" && (!Number.isInteger(planned) || planned < 1 || planned > 1440))) {
      setMessage("اختر جهازاً متاحاً وحدد مدة صحيحة."); return;
    }
    setBusy(true); setMessage("");
    try {
      await prepareSessionAlarm();
      if ("Notification" in window && Notification.permission === "default") void Notification.requestPermission();
      const sessionRef = doc(sessionsPath);
      const deviceRef = doc(db, "shops", shopId, "devices", device.id);
      const startedAt = Date.now();
      const sessionData = {
        shopId, deviceId: device.id, deviceName: device.name, customerId: null, customerName: null,
        mode: sessionMode, status: "active", hourlyRatePiasters: moneyInput(String(device.rate)),
        startedAt, plannedMinutes: sessionMode === "timed" ? planned : null, createdBy: userId, createdAt: serverTimestamp()
      };
      if (!navigator.onLine) {
        const batch = writeBatch(db);
        batch.set(sessionRef, sessionData);
        batch.update(deviceRef, { status: "running" });
        void batch.commit().catch(error => setMessage("تعذرت مزامنة الجلسة المحفوظة محلياً: " + (error instanceof Error ? error.message : "خطأ")));
        setSessions(current => [...current, { id: sessionRef.id, ...sessionData, createdAt: startedAt } as SessionRecord]);
        setSelectedDevice("");
        const tvCommandQueued = sendLocalTvState(device.name, true);
        setMessage("انقطع الإنترنت: حُفظت الجلسة على هذا الجهاز وستُزامن تلقائياً عند عودة الاتصال." + (tvCommandQueued ? " وتم إرسال أمر إظهار الشاشة محلياً." : " لم يتم ربط شاشة بهذا الاسم على الهاتف.") + " لا تمسح بيانات المتصفح.");
      } else {
        await runTransaction(db, async transaction => {
          const deviceSnap = await transaction.get(deviceRef);
          if (!deviceSnap.exists() || deviceSnap.data().status !== "available") throw new Error("الجهاز غير متاح الآن. حدّث الصفحة وحاول مرة أخرى.");
          transaction.set(sessionRef, sessionData);
          transaction.update(deviceRef, { status: "running" });
        });
        setSelectedDevice("");
        const tvCommandQueued = sendLocalTvState(device.name, true);
        setMessage("تم حفظ الجلسة في قاعدة البيانات وبدأ المؤقّت." + (tvCommandQueued ? " وتم إرسال أمر إظهار الشاشة محلياً." : " لم يتم ربط شاشة بهذا الاسم على الهاتف."));
        await Promise.all([refresh(true), onRefresh()]);
      }
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر بدء الجلسة. تحقق من صلاحيات Firestore."); }
    finally { setBusy(false); }
  }

  async function extendSession(session: SessionRecord) {
    if (busy || session.mode !== "timed") return;
    setBusy(true);
    try {
      const sessionRef = doc(sessionsPath, session.id);
      if (!navigator.onLine) {
        const newEnd = Math.max(Date.now(), session.startedAt + Number(session.plannedMinutes ?? 0) * 60000) + 15 * 60000;
        const plannedMinutes = Math.ceil((newEnd - session.startedAt) / 60000);
        const batch = writeBatch(db);
        batch.update(sessionRef, { plannedMinutes, extendedAt: Date.now(), extendedBy: userId });
        void batch.commit().catch(error => setMessage("تعذرت مزامنة التمديد: " + (error instanceof Error ? error.message : "خطأ")));
        setSessions(current => current.map(item => item.id === session.id ? { ...item, plannedMinutes } : item));
        setMessage("تم حفظ التمديد محلياً، وسيُزامن عند عودة الإنترنت.");
      } else {
        await runTransaction(db, async transaction => {
          const snap = await transaction.get(sessionRef);
          if (!snap.exists() || snap.data().status !== "active") throw new Error("الجلسة لم تعد نشطة.");
          const data = snap.data();
          const oldEnd = Number(data.startedAt) + Number(data.plannedMinutes) * 60000;
          const newEnd = Math.max(Date.now(), oldEnd) + 15 * 60000;
          transaction.update(sessionRef, { plannedMinutes: Math.ceil((newEnd - Number(data.startedAt)) / 60000), extendedAt: Date.now(), extendedBy: userId });
        });
        setMessage("تم تمديد الجلسة 15 دقيقة وحفظ التعديل.");
        await refresh(true);
      }
      alarmed.current.delete(session.id);
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر تمديد الجلسة."); }
    finally { setBusy(false); }
  }

  async function finishSession(session: SessionRecord, automatic = false) {
    if (busy) return;
    setBusy(true); setMessage("");
    const now = Date.now();
    const amount = calculateSessionAmount(session, now);
    const transactionRef = doc(ledgerPath);
    const sessionRef = doc(sessionsPath, session.id);
    const deviceRef = doc(db, "shops", shopId, "devices", session.deviceId);
    try {
      const incomeData = {
        shopId, kind: "session_income", amountPiasters: amount, customerId: null, customerName: null,
        sessionId: session.id, note: `جلسة ${session.deviceName}`, occurredAt: now, createdBy: userId, createdAt: serverTimestamp()
      };
      if (!navigator.onLine) {
        const batch = writeBatch(db);
        batch.update(sessionRef, { status: "completed", endedAt: now, amountPiasters: amount, closedBy: userId });
        batch.update(deviceRef, { status: "available" });
        batch.set(transactionRef, incomeData);
        void batch.commit().catch(error => setMessage("تعذرت مزامنة إنهاء الجلسة: " + (error instanceof Error ? error.message : "خطأ")));
        setSessions(current => current.filter(item => item.id !== session.id));
        setLedger(current => [{ id: transactionRef.id, ...incomeData, createdAt: now } as LedgerView, ...current]);
        setMessage("انتهت الجلسة وحُفظت الفاتورة محلياً؛ ستُزامن عند عودة الإنترنت.");
      } else {
        await runTransaction(db, async transaction => {
          const current = await transaction.get(sessionRef);
          if (!current.exists() || current.data().status !== "active") throw new Error("تم إغلاق هذه الجلسة بالفعل.");
          transaction.update(sessionRef, { status: "completed", endedAt: now, amountPiasters: amount, closedBy: userId });
          transaction.update(deviceRef, { status: "available" });
          transaction.set(transactionRef, incomeData);
        });
      }
      const tvCommandQueued = sendLocalTvState(session.deviceName, false);
      const drinkAmount = ledger.filter(item => item.kind === "drink_sale" && item.sessionId === session.id).reduce((sum, item) => sum + item.amountPiasters, 0);
      const invoiceAmount = amount + drinkAmount;
      const duration = formatDuration(Math.max(0, now - session.startedAt));
      setLastInvoice({ number: transactionRef.id.slice(0, 10).toUpperCase(), deviceName: session.deviceName, startedAt: session.startedAt, endedAt: now, amount: invoiceAmount, sessionAmount: amount, drinkAmount, duration });
      if (navigator.onLine) {
        setMessage((automatic ? "انتهى الوقت وتم إنهاء الجلسة تلقائياً. " : "انتهت الجلسة. ") + `إجمالي الفاتورة: ${formatEgp(invoiceAmount)} وتم حفظ الحركة.` + (tvCommandQueued ? " وتم إرسال أمر الشاشة السوداء محلياً." : " تعذر إرسال أمر الشاشة السوداء؛ تحقق من اتصال الشاشة المحلي."));
        await Promise.all([refresh(true), onRefresh()]);
      } else {
        setMessage((automatic ? "انتهى الوقت وتم إنهاء الجلسة تلقائياً. " : "انتهت الجلسة. ") + `إجمالي الفاتورة ${formatEgp(invoiceAmount)} محفوظ محلياً وينتظر المزامنة.` + (tvCommandQueued ? " وتم إرسال أمر الشاشة السوداء محلياً." : " تعذر إرسال أمر الشاشة السوداء؛ تحقق من اتصال الشاشة المحلي."));
        void onRefresh();
      }
      if (!automatic) window.setTimeout(() => window.print(), 350);
    } catch (error) {
      if (automatic) alarmed.current.delete(session.id);
      setMessage(error instanceof Error ? error.message : "تعذر إنهاء الجلسة. تحقق من صلاحيات قاعدة البيانات.");
    }
    finally { setBusy(false); }
  }

  async function addExpense(event: FormEvent) {
    event.preventDefault();
    const amount = moneyInput(expenseAmount);
    if (!Number.isSafeInteger(amount) || amount <= 0 || !expenseTitle.trim()) { setMessage("أدخل بيان المصروف ومبلغاً صحيحاً أكبر من صفر."); return; }
    setBusy(true);
    try {
      const occurredAt = Date.now();
      const expenseData = {
        shopId, kind: "expense", amountPiasters: amount, note: expenseTitle.trim(),
        occurredAt, createdBy: userId, createdAt: serverTimestamp()
      };
      if (!navigator.onLine) {
        const expenseRef = doc(ledgerPath);
        const batch = writeBatch(db);
        batch.set(expenseRef, expenseData);
        void batch.commit().catch(error => setMessage("تعذرت مزامنة المصروف: " + (error instanceof Error ? error.message : "خطأ")));
        setLedger(current => [{ id: expenseRef.id, ...expenseData, createdAt: occurredAt } as LedgerView, ...current]);
        setMessage("تم حفظ المصروف محلياً، وسيُزامن عند عودة الإنترنت.");
      } else {
        await addDoc(ledgerPath, expenseData);
        setMessage("تم تسجيل المصروف في قاعدة البيانات.");
        await refresh(true);
      }
      setExpenseTitle(""); setExpenseAmount("");
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر حفظ المصروف. تحقق من قواعد Firestore."); }
    finally { setBusy(false); }
  }

  return <section className="panel operations-panel" id="operations">
    <div className="panel-heading"><div><h2>تشغيل الأجهزة وحسابات المحل</h2><p>جلسات نقدية، مؤقّت حي، إيرادات ومصروفات</p></div><Activity size={19}/></div>
    {!online && <div className="offline-banner" role="status">أنت غير متصل — العمليات الجديدة تُحفظ محلياً وتنتظر المزامنة. لا تحذف بيانات المتصفح.</div>}
    {message && <div className="notice" role="status">{message}<button type="button" onClick={() => setMessage("")}>إغلاق</button></div>}
    <div className="operations-grid">
      <form className="operation-card" onSubmit={startSession}>
        <h3><Clock3 size={17}/> بدء جلسة جهاز</h3>
        <label>الجهاز<select required value={selectedDevice} onChange={event => setSelectedDevice(event.target.value)}><option value="">اختر جهازاً متاحاً</option>{availableDevices.map(device => <option key={device.id} value={device.id}>{device.name} — {device.rate.toFixed(2)} ج/ساعة</option>)}</select></label>
        <label>نوع الجلسة<select value={sessionMode} onChange={event => setSessionMode(event.target.value as "open" | "timed")}><option value="timed">مدة محددة</option><option value="open">مفتوحة حتى الإيقاف</option></select></label>
        {sessionMode === "timed" && <label>المدة بالدقائق<input type="number" min="1" max="1440" required value={minutes} onChange={event => setMinutes(event.target.value)}/></label>}
        <button className="primary-btn" disabled={busy || availableDevices.length === 0}><Plus size={16}/> بدء وحفظ الجلسة</button>
        {availableDevices.length === 0 && <small>لا توجد أجهزة متاحة حالياً.</small>}
      </form>
      <div className="operation-card">
        <h3><BellRing size={17}/> المؤقّت والجلسات النشطة</h3>
        {sessions.length === 0 ? <p className="muted-copy">لا توجد جلسات نشطة. ابدأ جلسة من النموذج.</p> : sessions.map(session => {
          const remaining = getSessionRemainingMs(session, tick);
          const elapsed = Math.max(0, tick - session.startedAt);
          const expired = remaining === 0;
          const totalMs = session.mode === "timed" ? Math.max(1, Number(session.plannedMinutes ?? 0) * 60000) : 1;
          const progress = remaining === null ? 100 : Math.max(0, Math.min(100, remaining / totalMs * 100));
          const ringStyle = { background: `conic-gradient(#20b982 ${progress}%, #e9edf4 ${progress}%)` };
          return <article className="timer-session-card" key={session.id}>
            <div className="timer-session-head">
              <div className="timer-device-icon"><Clock3 size={25}/></div>
              <div className="timer-device-meta"><b>{session.deviceName}</b><small>{session.mode === "timed" ? "جلسة بوقت محدد" : "جلسة مفتوحة"} · بدأت منذ {formatDuration(elapsed)}</small></div>
              <span className={expired ? "timer-state timer-state-expired" : "timer-state"}>{expired ? "انتهى الوقت" : "قيد التشغيل"}</span>
            </div>
            <div className="timer-main">
              <DashboardGauge remaining={remaining} progress={progress} />
              <div className="timer-metrics">
                <div><small>التكلفة الحالية</small><strong>{formatEgp(calculateSessionAmount(session, tick))}</strong></div>
                <div><small>مدة الاستخدام</small><strong>{formatDuration(elapsed)}</strong></div>
                <div><small>حالة الشاشة</small><strong className="timer-screen-state">يُتحقق عند إرسال الأمر</strong></div>
              </div>
            </div>
            <div className="timer-actions">
              {session.mode === "timed" && <button type="button" className="timer-extend-btn" disabled={busy} onClick={() => void extendSession(session)}>+15 دقيقة</button>}
              <button type="button" className="timer-finish-btn" disabled={busy} onClick={() => void finishSession(session)}>إنهاء الجلسة وطباعة الفاتورة</button>
            </div>
          </article>;
        })}
      </div>
    </div>
    <div className="finance-summary">
      <div><span>إيرادات الجلسات</span><b>{formatEgp(summary.sessionIncome)}</b></div>
      <div><span>إيرادات المشروبات</span><b>{formatEgp(summary.drinkIncome)}</b></div>
      <div><span>مصروفات المحل</span><b>{formatEgp(summary.expenses)}</b></div>
      <div><span>صافي التشغيل</span><b>{formatEgp(netProfit)}</b></div>
      <div><span>حركة الخزنة الصافية</span><b>{formatEgp(cashBalance)}</b></div>
    </div>
    <section className="ledger-chart" aria-label="رسم الإيرادات والمصروفات خلال آخر سبعة أيام">
      <div className="chart-heading"><h3>الأداء خلال آخر 7 أيام</h3><div><span className="chart-key income-key">الإيرادات</span><span className="chart-key expense-key">المصروفات</span></div></div>
      <div className="chart-bars">{dailyBars.map(day => <div className="chart-day" key={day.key}>
        <div className="chart-columns">
          <span className="chart-bar income-bar" title={`الإيرادات: ${formatEgp(day.income)}`} style={{ height: `${Math.max(day.income ? 5 : 0, day.income / chartMax * 100)}%` }}/>
          <span className="chart-bar expense-bar" title={`المصروفات: ${formatEgp(day.expenses)}`} style={{ height: `${Math.max(day.expenses ? 5 : 0, day.expenses / chartMax * 100)}%` }}/>
        </div><small>{day.label}</small>
      </div>)}</div>
    </section>
    <div className="operations-grid">
      <form className="operation-card" onSubmit={addExpense}>
        <h3><Wallet size={17}/> تسجيل مصروف</h3>
        <label>بيان المصروف<input required maxLength={120} value={expenseTitle} onChange={event => setExpenseTitle(event.target.value)} placeholder="كهرباء، إنترنت، صيانة..."/></label>
        <label>المبلغ بالجنيه<input type="number" min="0.01" step="0.01" required value={expenseAmount} onChange={event => setExpenseAmount(event.target.value)}/></label>
        <button className="secondary-btn" disabled={busy}>حفظ المصروف</button>
      </form>
      <div className="operation-card">
        <h3><Printer size={17}/> سجل المعاملات</h3>
        <p className="muted-copy">آخر 90 يوماً — {ledger.length} حركة محفوظة</p>
        <button type="button" className="secondary-btn" onClick={() => { setLastInvoice(null); window.setTimeout(() => window.print(), 80); }}><Printer size={15}/> طباعة كشف الحساب</button>
      </div>
    </div>
    <div className="ledger-list">{ledger.slice(0, 30).map(item => <div className="ledger-row" key={item.id}><span>{item.note || item.kind}</span><small>{new Date(item.occurredAt).toLocaleString("ar-EG")}</small><b className={item.kind === "expense" ? "negative-amount" : ""}>{item.kind === "expense" ? "−" : "+"}{formatEgp(item.amountPiasters)}</b></div>)}</div>
    {ledger.length === 0 && <div className="empty-state compact">لا توجد معاملات مسجلة بعد.</div>}
    <div className="print-only">
      {lastInvoice ? <div className="receipt">
        {shopLogo && <img className="receipt-logo" src={shopLogo} alt="شعار المحل"/>}
        <h1>{shopName || "MY CYBER"}</h1><h2>فاتورة جلسة</h2>
        <p>رقم الفاتورة: {lastInvoice.number}</p><p>الجهاز: {lastInvoice.deviceName}</p>
        <p>بداية الجلسة: {new Date(lastInvoice.startedAt).toLocaleString("ar-EG")}</p>
        <p>نهاية الجلسة: {new Date(lastInvoice.endedAt).toLocaleString("ar-EG")}</p>
        <p>مدة الاستخدام: {lastInvoice.duration}</p><p>قيمة الجلسة: {formatEgp(lastInvoice.sessionAmount)}</p><p>طلبات المشروبات: {formatEgp(lastInvoice.drinkAmount)}</p><h2>الإجمالي: {formatEgp(lastInvoice.amount)}</h2>
        <p>شكراً لزيارتكم</p>
      </div> : <div className="receipt"><h1>{shopName || "MY CYBER"}</h1><h2>كشف معاملات المحل</h2>{ledger.map(item => <p key={item.id}>{item.note} — {formatEgp(item.amountPiasters)}</p>)}</div>}
    </div>
    <DrinksPanel db={db} shopId={shopId} userId={userId} sessions={sessions} onSaleSaved={() => refresh(true)} />
  </section>;
}

function DashboardGauge({ remaining, progress }: { remaining: number | null; progress: number }) {
  const safeProgress = Math.max(0, Math.min(100, progress));
  const angle = (1 - safeProgress / 100) * Math.PI;
  const needleX = 110 + 78 * Math.cos(angle);
  const needleY = 112 - 78 * Math.sin(angle);
  const ticks = Array.from({ length: 11 }, (_, index) => {
    const a = (1 - index / 10) * Math.PI;
    return { x1: 110 + 78 * Math.cos(a), y1: 112 - 78 * Math.sin(a), x2: 110 + 88 * Math.cos(a), y2: 112 - 88 * Math.sin(a) };
  });
  return <div className="timer-gauge">
    <svg viewBox="0 0 220 130" role="img" aria-label="عداد الوقت المتبقي">
      <path d="M 20 112 A 90 90 0 0 1 200 112" className="timer-gauge-track" />
      <path d="M 20 112 A 90 90 0 0 1 200 112" className="timer-gauge-progress" style={{ strokeDasharray: 283, strokeDashoffset: 283 * (1 - safeProgress / 100) }} />
      {ticks.map((tick, index) => <line key={index} x1={tick.x1} y1={tick.y1} x2={tick.x2} y2={tick.y2} className="timer-gauge-tick" />)}
      <line x1="110" y1="112" x2={needleX} y2={needleY} className="timer-gauge-needle" />
      <circle cx="110" cy="112" r="7" className="timer-gauge-hub" />
    </svg>
    <div className="timer-gauge-reading"><strong>{remaining === null ? "∞" : remaining === 0 ? "00:00" : formatDuration(remaining)}</strong><small>{remaining === null ? "جلسة مفتوحة" : "الوقت المتبقي"}</small></div>
  </div>;
}
