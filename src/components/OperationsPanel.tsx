"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent } from "react";
import { addDoc, collection, doc, getDocs, query, runTransaction, serverTimestamp, where } from "firebase/firestore";
import type { Firestore } from "firebase/firestore";
import { Activity, BellRing, Clock3, CreditCard, Plus, Printer, UserRound, Wallet } from "lucide-react";
import { calculateSessionAmount, formatDuration, formatEgp, getSessionRemainingMs, retainRecentTransactions, summarizeLedger, type LedgerRecord, type SessionRecord } from "@/lib/operations";
import { playSessionAlarm, prepareSessionAlarm } from "@/lib/alarm";
import { readCachedSnapshot, writeCachedSnapshot } from "@/lib/local-cache";

type DeviceOption = { id: string; name: string; rate: number; status: string };
type Customer = { id: string; name: string; phone: string; createdAt: number; balancePiasters?: number };
type Props = { db: Firestore; shopId: string; userId: string; devices: DeviceOption[]; onRefresh: () => Promise<void> };
type LedgerView = LedgerRecord & { createdAt?: number };
const moneyInput = (value: string) => Math.round(Number(value) * 100);
const recentWindow = 90 * 24 * 60 * 60 * 1000;

export default function OperationsPanel({ db, shopId, userId, devices, onRefresh }: Props) {
  const [sessions, setSessions] = useState<SessionRecord[]>([]);
  const [ledger, setLedger] = useState<LedgerView[]>([]);
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [selectedDevice, setSelectedDevice] = useState("");
  const [sessionMode, setSessionMode] = useState<"open" | "timed">("timed");
  const [minutes, setMinutes] = useState("60");
  const [customerId, setCustomerId] = useState("");
  const [customerName, setCustomerName] = useState("");
  const [customerPhone, setCustomerPhone] = useState("");
  const [expenseTitle, setExpenseTitle] = useState("");
  const [expenseAmount, setExpenseAmount] = useState("");
  const [paymentCustomer, setPaymentCustomer] = useState("");
  const [paymentAmount, setPaymentAmount] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [tick, setTick] = useState(Date.now());
  const alarmed = useRef<Set<string>>(new Set());

  const sessionsPath = useMemo(() => collection(db, "shops", shopId, "sessions"), [db, shopId]);
  const ledgerPath = useMemo(() => collection(db, "shops", shopId, "transactions"), [db, shopId]);
  const customersPath = useMemo(() => collection(db, "shops", shopId, "customers"), [db, shopId]);

  const refresh = useCallback(async (forceRemote = false) => {
    const cacheKey = `workspace:${shopId}`;
    try {
      const cached = await readCachedSnapshot<{sessions: SessionRecord[]; ledger: LedgerView[]; customers: Customer[]}>(cacheKey);
      if (cached) {
        setSessions(cached.sessions); setLedger(cached.ledger); setCustomers(cached.customers);
        if (!forceRemote) return;
      }
    } catch { /* Continue with Firestore if local cache is unavailable. */ }
    const [sessionSnap, ledgerSnap, customerSnap] = await Promise.all([
      getDocs(query(sessionsPath, where("status", "==", "active"))),
      getDocs(query(ledgerPath, where("occurredAt", ">=", Date.now() - recentWindow))),
      getDocs(customersPath)
    ]);
    const nextSessions = sessionSnap.docs.map(item => ({ id: item.id, ...item.data() } as SessionRecord));
    const nextLedger = retainRecentTransactions(ledgerSnap.docs.map(item => ({ id: item.id, ...item.data() } as LedgerView)));
    const nextCustomers = customerSnap.docs.map(item => ({ id: item.id, ...item.data() } as Customer));
    setSessions(nextSessions); setLedger(nextLedger); setCustomers(nextCustomers);
    try { await writeCachedSnapshot(cacheKey, { sessions: nextSessions, ledger: nextLedger, customers: nextCustomers }); } catch { /* Cache is optional. */ }
  }, [customersPath, ledgerPath, sessionsPath, shopId]);

  useEffect(() => { void refresh(true).catch(error => setMessage(error instanceof Error ? error.message : "تعذر تحميل البيانات من قاعدة البيانات.")); }, [refresh]);
  useEffect(() => { const timer = window.setInterval(() => setTick(Date.now()), 1000); return () => window.clearInterval(timer); }, []);

  useEffect(() => {
    sessions.forEach(session => {
      if (getSessionRemainingMs(session, tick) === 0 && !alarmed.current.has(session.id)) {
        alarmed.current.add(session.id);
        const played = playSessionAlarm();
        setMessage(played ? `انتهى وقت جلسة ${session.deviceName}. يمكنك تمديدها أو إنهاؤها.` : `انتهى وقت جلسة ${session.deviceName}. فعّل الصوت بالضغط على بدء جلسة في المرة القادمة، أو راجع إعدادات صوت المتصفح.`);
        if ("Notification" in window && Notification.permission === "granted") new Notification("انتهى وقت الجلسة", { body: `انتهى الوقت المحدد للجهاز ${session.deviceName}` });
      }
    });
  }, [sessions, tick]);

  const customerBalances = useMemo(() => {
    const balances = new Map<string, number>();
    const hasStoredBalance = new Set<string>();
    customers.forEach(customer => {
      if (typeof customer.balancePiasters === "number") {
        balances.set(customer.id, customer.balancePiasters);
        hasStoredBalance.add(customer.id);
      }
    });
    ledger.forEach(item => {
      if (!item.customerId || hasStoredBalance.has(item.customerId)) return;
      const current = balances.get(item.customerId) ?? 0;
      if (item.kind === "customer_charge") balances.set(item.customerId, current + item.amountPiasters);
      else if (item.kind === "customer_payment") balances.set(item.customerId, current - item.amountPiasters);
    });
    return balances;
  }, [customers, ledger]);
  const summary = useMemo(() => summarizeLedger(ledger), [ledger]);
  const netProfit = summary.sessionIncome - summary.expenses;
  const cashBalance = summary.cashSessionIncome + summary.customerPayments + summary.deposits - summary.withdrawals - summary.expenses;
  const availableDevices = devices.filter(device => device.status === "متاح");

  async function startSession(event: FormEvent) {
    event.preventDefault();
    const device = devices.find(item => item.id === selectedDevice);
    const planned = Number(minutes);
    if (!device || (sessionMode === "timed" && (!Number.isInteger(planned) || planned < 1 || planned > 1440))) { setMessage("اختر جهازاً متاحاً وحدد مدة صحيحة."); return; }
    setBusy(true); setMessage("");
    try {
      await prepareSessionAlarm();
      if ("Notification" in window && Notification.permission === "default") void Notification.requestPermission();
      const sessionRef = doc(sessionsPath);
      const deviceRef = doc(db, "shops", shopId, "devices", device.id);
      const startedAt = Date.now();
      await runTransaction(db, async transaction => {
        const deviceSnap = await transaction.get(deviceRef);
        if (!deviceSnap.exists() || deviceSnap.data().status !== "available") throw new Error("الجهاز غير متاح الآن. حدّث الصفحة وحاول مرة أخرى.");
        transaction.set(sessionRef, {
          shopId, deviceId: device.id, deviceName: device.name, customerId: customerId || null,
          customerName: customers.find(item => item.id === customerId)?.name ?? null,
          mode: sessionMode, status: "active", hourlyRatePiasters: moneyInput(String(device.rate)),
          startedAt, plannedMinutes: sessionMode === "timed" ? planned : null, createdBy: userId, createdAt: serverTimestamp()
        });
        transaction.update(deviceRef, { status: "running" });
      });
      setSelectedDevice(""); setCustomerId(""); setMessage("تم حفظ الجلسة في Firestore وبدأ المؤقّت.");
      await Promise.all([refresh(true), onRefresh()]);
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر بدء الجلسة. تحقق من نشر قواعد Firestore."); }
    finally { setBusy(false); }
  }

  async function extendSession(session: SessionRecord) {
    if (busy || session.mode !== "timed") return;
    setBusy(true);
    try {
      const sessionRef = doc(sessionsPath, session.id);
      await runTransaction(db, async transaction => {
        const snap = await transaction.get(sessionRef);
        if (!snap.exists() || snap.data().status !== "active") throw new Error("الجلسة لم تعد نشطة.");
        const data = snap.data();
        const oldEnd = Number(data.startedAt) + Number(data.plannedMinutes) * 60000;
        const newEnd = Math.max(Date.now(), oldEnd) + 15 * 60000;
        transaction.update(sessionRef, { plannedMinutes: Math.ceil((newEnd - Number(data.startedAt)) / 60000), extendedAt: Date.now(), extendedBy: userId });
      });
      alarmed.current.delete(session.id);
      setMessage("تم تمديد الجلسة 15 دقيقة وحفظ التعديل.");
      await refresh(true);
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر تمديد الجلسة."); }
    finally { setBusy(false); }
  }

  async function finishSession(session: SessionRecord) {
    if (busy) return;
    setBusy(true); setMessage("");
    const now = Date.now();
    const amount = calculateSessionAmount(session, now);
    const transactionRef = doc(ledgerPath);
    const sessionRef = doc(sessionsPath, session.id);
    const deviceRef = doc(db, "shops", shopId, "devices", session.deviceId);
    const customerRef = session.customerId ? doc(customersPath, session.customerId) : null;
    try {
      await runTransaction(db, async transaction => {
        const current = await transaction.get(sessionRef);
        if (!current.exists() || current.data().status !== "active") throw new Error("تم إغلاق هذه الجلسة بالفعل.");
        if (customerRef) {
          const customerSnap = await transaction.get(customerRef);
          if (!customerSnap.exists()) throw new Error("حساب العميل المرتبط غير موجود.");
          transaction.update(customerRef, { balancePiasters: Number(customerSnap.data().balancePiasters ?? 0) + amount, updatedAt: serverTimestamp() });
        }
        transaction.update(sessionRef, { status: "completed", endedAt: now, amountPiasters: amount, closedBy: userId });
        transaction.update(deviceRef, { status: "available" });
        transaction.set(transactionRef, {
          shopId, kind: session.customerId ? "customer_charge" : "session_income", amountPiasters: amount,
          customerId: session.customerId ?? null, customerName: session.customerName ?? null, sessionId: session.id,
          note: `جلسة ${session.deviceName}`, occurredAt: now, createdBy: userId, createdAt: serverTimestamp()
        });
      });
      alarmed.current.delete(session.id);
      setMessage(`انتهت الجلسة. قيمة الحساب: ${formatEgp(amount)} — تم حفظ الفاتورة والحركة.`);
      await Promise.all([refresh(true), onRefresh()]);
      window.setTimeout(() => window.print(), 250);
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر إنهاء الجلسة. تحقق من صلاحيات قاعدة البيانات."); }
    finally { setBusy(false); }
  }

  async function createCustomer(event: FormEvent) {
    event.preventDefault();
    if (customerName.trim().length < 2) return;
    setBusy(true);
    try {
      await addDoc(customersPath, { name: customerName.trim(), phone: customerPhone.trim(), balancePiasters: 0, createdAt: Date.now(), createdBy: userId });
      setCustomerName(""); setCustomerPhone(""); setMessage("تم حفظ حساب العميل ورصيده الافتتاحي في Firestore.");
      await refresh(true);
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر إضافة العميل. تحقق من نشر قواعد Firestore."); }
    finally { setBusy(false); }
  }

  async function addLedgerEntry(kind: "expense" | "customer_payment", event: FormEvent) {
    event.preventDefault();
    const amount = moneyInput(kind === "expense" ? expenseAmount : paymentAmount);
    if (!Number.isSafeInteger(amount) || amount <= 0) { setMessage("أدخل مبلغاً صحيحاً أكبر من صفر."); return; }
    if (kind === "customer_payment" && !paymentCustomer) { setMessage("اختر حساب العميل أولاً."); return; }
    setBusy(true);
    try {
      const entryRef = doc(ledgerPath);
      const customerRef = kind === "customer_payment" ? doc(customersPath, paymentCustomer) : null;
      await runTransaction(db, async transaction => {
        if (customerRef) {
          const customerSnap = await transaction.get(customerRef);
          if (!customerSnap.exists()) throw new Error("حساب العميل غير موجود.");
          const balance = Number(customerSnap.data().balancePiasters ?? 0);
          if (amount > balance) throw new Error("المبلغ أكبر من مديونية العميل المسجلة.");
          transaction.update(customerRef, { balancePiasters: balance - amount, updatedAt: serverTimestamp() });
        }
        transaction.set(entryRef, {
          shopId, kind, amountPiasters: amount,
          customerId: kind === "customer_payment" ? paymentCustomer : null,
          customerName: kind === "customer_payment" ? customers.find(item => item.id === paymentCustomer)?.name ?? null : null,
          note: kind === "expense" ? expenseTitle.trim() : "سداد من العميل",
          occurredAt: Date.now(), createdBy: userId, createdAt: serverTimestamp()
        });
      });
      setExpenseTitle(""); setExpenseAmount(""); setPaymentAmount("");
      setMessage(kind === "expense" ? "تم تسجيل المصروف في Firestore." : "تم تسجيل الدفعة وتحديث مديونية العميل.");
      await refresh(true);
    } catch (error) { setMessage(error instanceof Error ? error.message : "تعذر حفظ العملية. تحقق من قواعد Firestore."); }
    finally { setBusy(false); }
  }

  return <section className="panel operations-panel" id="operations">
    <div className="panel-heading"><div><h2>التشغيل والحسابات</h2><p>جلسات محفوظة، مؤقّت حي، حسابات العملاء والخزنة</p></div><Activity size={19}/></div>
    {message && <div className="notice" role="status">{message}<button type="button" onClick={() => setMessage("")}>إغلاق</button></div>}
    <div className="operations-grid">
      <form className="operation-card" onSubmit={startSession}>
        <h3><Clock3 size={17}/> بدء جلسة جهاز</h3>
        <label>الجهاز<select required value={selectedDevice} onChange={event => setSelectedDevice(event.target.value)}><option value="">اختر جهازاً متاحاً</option>{availableDevices.map(device => <option key={device.id} value={device.id}>{device.name} — {device.rate.toFixed(2)} ج/ساعة</option>)}</select></label>
        <label>نوع الجلسة<select value={sessionMode} onChange={event => setSessionMode(event.target.value as "open" | "timed")}><option value="timed">مدة محددة</option><option value="open">مفتوحة حتى الإيقاف</option></select></label>
        {sessionMode === "timed" && <label>المدة بالدقائق<input type="number" min="1" max="1440" required value={minutes} onChange={event => setMinutes(event.target.value)}/></label>}
        <label>حساب العميل (اختياري)<select value={customerId} onChange={event => setCustomerId(event.target.value)}><option value="">جلسة نقدية</option>{customers.map(customer => <option key={customer.id} value={customer.id}>{customer.name}</option>)}</select></label>
        <button className="primary-btn" disabled={busy || availableDevices.length === 0}><Plus size={16}/> بدء وحفظ الجلسة</button>
        {availableDevices.length === 0 && <small>لا توجد أجهزة متاحة حالياً.</small>}
      </form>
      <div className="operation-card">
        <h3><BellRing size={17}/> المؤقّت والجلسات النشطة</h3>
        {sessions.length === 0 ? <p className="muted-copy">لا توجد جلسات نشطة. ابدأ جلسة من النموذج.</p> : sessions.map(session => {
          const remaining = getSessionRemainingMs(session, tick);
          const elapsed = Math.max(0, tick - session.startedAt);
          const expired = remaining === 0;
          return <div className="active-session" key={session.id}>
            <div><b>{session.deviceName}</b><small>{session.customerName || "جلسة نقدية"} · مضى {formatDuration(elapsed)}</small></div>
            <strong className={expired ? "expired-time" : ""}>{remaining === null ? "مفتوحة" : expired ? "انتهى الوقت" : formatDuration(remaining)}</strong>
            <small>التكلفة الحالية: {formatEgp(calculateSessionAmount(session, tick))}</small>
            <div className="session-actions">{session.mode === "timed" && <button type="button" className="secondary-btn" disabled={busy} onClick={() => void extendSession(session)}>+15 دقيقة</button>}<button type="button" className="secondary-btn" disabled={busy} onClick={() => void finishSession(session)}>إنهاء وحفظ الفاتورة</button></div>
          </div>;
        })}
      </div>
    </div>
    <div className="finance-summary">
      <div><span>إيرادات الجلسات (مستحقة)</span><b>{formatEgp(summary.sessionIncome)}</b></div>
      <div><span>مصروفات المحل</span><b>{formatEgp(summary.expenses)}</b></div>
      <div><span>صافي التشغيل</span><b>{formatEgp(netProfit)}</b></div>
      <div><span>حركة الخزنة الصافية</span><b>{formatEgp(cashBalance)}</b></div>
    </div>
    <div className="operations-grid">
      <form className="operation-card" onSubmit={createCustomer}><h3><UserRound size={17}/> حساب عميل جديد</h3><label>اسم العميل<input required minLength={2} maxLength={100} value={customerName} onChange={event => setCustomerName(event.target.value)} placeholder="اسم العميل"/></label><label>رقم الهاتف (اختياري)<input value={customerPhone} onChange={event => setCustomerPhone(event.target.value)} placeholder="01xxxxxxxxx"/></label><button className="secondary-btn" disabled={busy}>حفظ حساب العميل</button></form>
      <form className="operation-card" onSubmit={event => void addLedgerEntry("customer_payment", event)}><h3><CreditCard size={17}/> تسجيل سداد عميل</h3><label>العميل<select required value={paymentCustomer} onChange={event => setPaymentCustomer(event.target.value)}><option value="">اختر العميل</option>{customers.map(customer => <option key={customer.id} value={customer.id}>{customer.name} — مديونية {formatEgp(customerBalances.get(customer.id) ?? 0)}</option>)}</select></label><label>المبلغ بالجنيه<input type="number" min="0.01" step="0.01" required value={paymentAmount} onChange={event => setPaymentAmount(event.target.value)}/></label><button className="secondary-btn" disabled={busy}>حفظ الدفعة</button></form>
      <form className="operation-card" onSubmit={event => void addLedgerEntry("expense", event)}><h3><Wallet size={17}/> تسجيل مصروف</h3><label>بيان المصروف<input required maxLength={120} value={expenseTitle} onChange={event => setExpenseTitle(event.target.value)} placeholder="كهرباء، إنترنت، صيانة..."/></label><label>المبلغ بالجنيه<input type="number" min="0.01" step="0.01" required value={expenseAmount} onChange={event => setExpenseAmount(event.target.value)}/></label><button className="secondary-btn" disabled={busy}>حفظ المصروف</button></form>
    </div>
    <div className="panel-heading ledger-heading"><div><h2>حسابات العملاء والمعاملات</h2><p>سجل آخر 90 يوماً</p></div><button type="button" className="secondary-btn" onClick={() => window.print()}><Printer size={15}/> طباعة كشف الحساب</button></div>
    <div className="customer-list">{customers.map(customer => <div className="customer-row" key={customer.id}><span>{customer.name}</span><small>{customer.phone || "بدون هاتف"}</small><b>{formatEgp(customerBalances.get(customer.id) ?? 0)}</b></div>)}</div>
    <div className="ledger-list">{ledger.slice(0, 30).map(item => <div className="ledger-row" key={item.id}><span>{item.note || item.kind}</span><small>{new Date(item.occurredAt).toLocaleString("ar-EG")}</small><b className={item.kind === "expense" ? "negative-amount" : ""}>{item.kind === "expense" ? "−" : "+"}{formatEgp(item.amountPiasters)}</b></div>)}</div>
    <div className="print-only"><h2>MY CYBER — فاتورة / كشف حساب</h2><p>{new Date().toLocaleString("ar-EG")}</p>{ledger.map(item => <p key={item.id}>{item.note} — {formatEgp(item.amountPiasters)}</p>)}</div>
  </section>;
}
