"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import {
  Activity, AlertCircle, Bell, CalendarDays, Check, ChevronDown, CircleHelp,
  Clock3, Gamepad2, LayoutDashboard, LogOut, Menu, Monitor, MoreHorizontal,
  Plus, Search, Settings, ShieldCheck, ShoppingBag, SlidersHorizontal,
  Users, Wallet, Wrench, X
} from "lucide-react";
import { createUserWithEmailAndPassword, onAuthStateChanged, signInWithEmailAndPassword, signOut as firebaseSignOut, type User } from "firebase/auth";
import { addDoc, collection, doc, getDoc, getDocs, query as firestoreQuery, serverTimestamp, setDoc, updateDoc, where } from "firebase/firestore";
import { getFirebaseServices } from "@/lib/firebase";
import OperationsPanel from "@/components/OperationsPanel";

type DeviceStatus = "متاح" | "يعمل الآن" | "صيانة";
type DeviceType = "PS5" | "PS4" | "PC";
type Device = { id: string; name: string; type: DeviceType; status: DeviceStatus; rate: number };
type DbDevice = { id: string; name: string; deviceType: DeviceType; status: "available" | "running" | "maintenance"; hourlyRatePiasters: number | null };

const navItems = [
  { label: "لوحة التحكم", icon: LayoutDashboard, active: true },
  { label: "الأجهزة والجلسات", icon: Gamepad2 },
  { label: "العملاء", icon: Users },
  { label: "الفواتير والمدفوعات", icon: Wallet },
  { label: "المنتجات والمخزون", icon: ShoppingBag },
  { label: "التقارير", icon: Activity },
  { label: "الإعدادات", icon: Settings }
];

const statusToArabic: Record<DbDevice["status"], DeviceStatus> = {
  available: "متاح", running: "يعمل الآن", maintenance: "صيانة"
};
const statusToDb: Record<DeviceStatus, DbDevice["status"]> = {
  "متاح": "available", "يعمل الآن": "running", "صيانة": "maintenance"
};

export default function Home() {
  const { auth, db } = useMemo(() => getFirebaseServices(), []);
  const [user, setUser] = useState<User | null>(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [authMode, setAuthMode] = useState<"login" | "signup">("login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [shop, setShop] = useState<{id:string;name:string} | null>(null);
  const [shopName, setShopName] = useState("");
  const [devices, setDevices] = useState<Device[]>([]);
  const [query, setQuery] = useState("");
  const [showAdd, setShowAdd] = useState(false);
  const [newName, setNewName] = useState("");
  const [newType, setNewType] = useState<DeviceType>("PS5");
  const [newRate, setNewRate] = useState("50");
  const [mobileNav, setMobileNav] = useState(false);
  const [notice, setNotice] = useState("");

  const loadWorkspace = useCallback(async () => {
    const uid = auth?.currentUser?.uid;
    if (!db || !uid) return;
    try {
      const [ownedSnapshot, membershipSnapshot] = await Promise.all([
        getDocs(firestoreQuery(collection(db, "shops"), where("ownerId", "==", uid))),
        getDocs(collection(db, "users", uid, "shopMemberships"))
      ]);
      const owned = ownedSnapshot.docs.map(item => ({ id: item.id, ...(item.data() as { name: string }) }));
      const memberShops = await Promise.all(membershipSnapshot.docs.map(async membership => {
        const shopSnapshot = await getDoc(doc(db, "shops", membership.id));
        return shopSnapshot.exists() ? { id: shopSnapshot.id, ...(shopSnapshot.data() as { name: string }) } : null;
      }));
      const availableShops = [...owned, ...memberShops.filter((item): item is {id:string;name:string} => item !== null)];
      const uniqueShops = Array.from(new Map(availableShops.map(item => [item.id, item])).values());
      const shopData = uniqueShops[0];
      if (!shopData) { setShop(null); setDevices([]); return; }
      setShop({ id: shopData.id, name: shopData.name });
      const deviceSnapshot = await getDocs(collection(db, "shops", shopData.id, "devices"));
      setDevices(deviceSnapshot.docs.map(item => {
        const d = item.data() as DbDevice;
        return {
          id: item.id, name: d.name, type: d.deviceType, status: statusToArabic[d.status],
          rate: Number(d.hourlyRatePiasters ?? 0) / 100
        };
      }));
    } catch (error) {
      setNotice("تعذر تحميل بيانات المحل: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    }
  }, [auth, db]);

  useEffect(() => {
    if (!auth || !db) { setAuthLoading(false); return; }
    const unsubscribe = onAuthStateChanged(auth, currentUser => {
      setUser(currentUser);
      setAuthLoading(false);
      if (currentUser) void loadWorkspace();
      else { setShop(null); setDevices([]); }
    });
    return unsubscribe;
  }, [auth, db, loadWorkspace]);

  const filtered = useMemo(() => devices.filter(d => d.name.toLowerCase().includes(query.toLowerCase())), [devices, query]);
  const activeCount = devices.filter(d => d.status === "يعمل الآن").length;
  const freeCount = devices.filter(d => d.status === "متاح").length;

  async function handleAuth(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!auth) return;
    setBusy(true); setNotice("");
    try {
      if (authMode === "signup") await createUserWithEmailAndPassword(auth, email.trim(), password);
      else await signInWithEmailAndPassword(auth, email.trim(), password);
      setNotice(authMode === "signup" ? "تم إنشاء الحساب وتسجيل الدخول بنجاح." : "تم تسجيل الدخول بنجاح.");
    } catch (error) {
      setNotice(error instanceof Error ? error.message : "تعذر إتمام تسجيل الدخول.");
    } finally { setBusy(false); }
  }

  async function createShop(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!db || !user || !shopName.trim()) return;
    setBusy(true); setNotice("");
    try {
      const created = await addDoc(collection(db, "shops"), {
        name: shopName.trim(), ownerId: user.uid, currencyCode: "EGP",
        timezone: "Africa/Cairo", pricingMode: "custom", createdAt: serverTimestamp()
      });
      await setDoc(doc(db, "shops", created.id, "members", user.uid), {
        userId: user.uid, role: "owner", createdAt: serverTimestamp()
      });
      await setDoc(doc(db, "users", user.uid, "shopMemberships", created.id), {
        shopId: created.id, role: "owner", createdAt: serverTimestamp()
      });
      setShop({ id: created.id, name: shopName.trim() }); setShopName("");
      setNotice("تم إنشاء المحل بنجاح."); await loadWorkspace();
    } catch (error) {
      setNotice("تعذر إنشاء المحل: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setBusy(false); }
  }

  async function addDevice(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const rate = Number(newRate);
    if (!db || !shop || !newName.trim() || !Number.isFinite(rate) || rate < 0 || !Number.isSafeInteger(Math.round(rate * 100))) return;
    setBusy(true); setNotice("");
    try {
      await addDoc(collection(db, "shops", shop.id, "devices"), {
        name: newName.trim(), deviceType: newType, status: "available",
        hourlyRatePiasters: Math.round(rate * 100), createdAt: serverTimestamp()
      });
      setNewName(""); setNewRate("50"); setShowAdd(false);
      setNotice("تم حفظ الجهاز في قاعدة بيانات Firebase."); await loadWorkspace();
    } catch (error) {
      setNotice("تعذرت إضافة الجهاز: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setBusy(false); }
  }

  async function toggleStatus(device: Device) {
    if (!db || !shop) return;
    const next: DeviceStatus = device.status === "متاح" ? "يعمل الآن" : device.status === "يعمل الآن" ? "متاح" : "صيانة";
    setBusy(true); setNotice("");
    try {
      await updateDoc(doc(db, "shops", shop.id, "devices", device.id), { status: statusToDb[next] });
      setDevices(current => current.map(d => d.id === device.id ? { ...d, status: next } : d));
    } catch (error) {
      setNotice("تعذر تحديث الحالة: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setBusy(false); }
  }

  async function signOut() {
    if (!auth) return;
    try { await firebaseSignOut(auth); }
    catch (error) { setNotice(error instanceof Error ? error.message : "تعذر تسجيل الخروج."); }
  }

  if (authLoading) return <main className="gate-screen"><div className="gate-card">جارٍ الاتصال الآمن...</div></main>;
  if (!auth || !db) return <main className="gate-screen"><div className="gate-card"><h1>MY CYBER</h1><p>تعذر تهيئة Firebase. راجع إعدادات تطبيق الويب.</p></div></main>;
  if (!user) return <main className="gate-screen"><form className="gate-card" onSubmit={handleAuth}>
    <div className="brand-mark gate-mark"><Gamepad2 size={25}/></div><h1>MY CYBER</h1><p>{authMode === "login" ? "سجّل الدخول لإدارة مركز الألعاب." : "أنشئ حساباً جديداً لبدء إدارة محلك."}</p>
    {notice && <div className="notice"><AlertCircle size={16}/>{notice}</div>}
    <label>البريد الإلكتروني<input required type="email" autoComplete="email" value={email} onChange={e=>setEmail(e.target.value)} placeholder="name@example.com"/></label>
    <label>كلمة المرور<input required type="password" minLength={6} autoComplete={authMode === "login" ? "current-password" : "new-password"} value={password} onChange={e=>setPassword(e.target.value)} placeholder="6 أحرف على الأقل"/></label>
    <button className="primary-btn gate-submit" disabled={busy}>{busy ? "جارٍ التنفيذ..." : authMode === "login" ? "تسجيل الدخول" : "إنشاء الحساب"}</button>
    <button type="button" className="gate-switch" onClick={()=>{setAuthMode(authMode === "login" ? "signup" : "login");setNotice("");}}>{authMode === "login" ? "ليس لديك حساب؟ أنشئ حساباً" : "لديك حساب؟ سجّل الدخول"}</button>
  </form></main>;
  if (!shop) return <main className="gate-screen"><form className="gate-card" onSubmit={createShop}>
    <div className="brand-mark gate-mark"><Gamepad2 size={25}/></div><h1>بيانات محلك</h1><p>أدخل اسم المحل لإنشاء مساحة مستقلة وآمنة له.</p>
    {notice && <div className="notice"><AlertCircle size={16}/>{notice}</div>}
    <label>اسم المحل<input required minLength={2} maxLength={120} value={shopName} onChange={e=>setShopName(e.target.value)} placeholder="مثال: MY CYBER الرئيسي"/></label>
    <button className="primary-btn gate-submit" disabled={busy}>{busy ? "جارٍ إنشاء المحل..." : "إنشاء المحل والمتابعة"}</button>
    <button type="button" className="gate-switch" onClick={signOut}>تسجيل الخروج</button>
  </form></main>;

  return (
    <main className="app-shell">
      <aside className={`sidebar ${mobileNav ? "sidebar-open" : ""}`}>
        <div className="brand"><div className="brand-mark"><Gamepad2 size={24}/></div><div><b>MY CYBER</b><small>إدارة مركز الألعاب</small></div></div>
        <div className="branch-card"><span className="branch-dot"/><div><b>{shop.name}</b><small>مساحة المحل</small></div><ChevronDown size={16}/></div>
        <div className="nav-caption">القائمة الرئيسية</div>
        <nav>{navItems.map(({label, icon: Icon, active}) => <button key={label} className={`nav-link ${active ? "active" : ""}`} onClick={() => { setNotice(label === "لوحة التحكم" ? "" : "هذه الشاشة ستُفعّل ضمن دفعات التطوير التالية."); setMobileNav(false); }}><Icon size={18}/><span>{label}</span>{active && <i/>}</button>)}</nav>
        <div className="sidebar-bottom"><div className="secure-note"><ShieldCheck size={18}/><div><b>بياناتك محمية</b><small>كل محل له مساحة مستقلة</small></div></div><button className="nav-link"><CircleHelp size={18}/>المساعدة والدعم</button><button className="nav-link" onClick={signOut}><LogOut size={18}/>تسجيل الخروج</button></div>
      </aside>
      {mobileNav && <button aria-label="إغلاق القائمة" className="mobile-scrim" onClick={() => setMobileNav(false)}/>}
      <section className="workspace">
        <header className="topbar"><div className="topbar-start"><button className="icon-btn mobile-menu" aria-label="القائمة" onClick={() => setMobileNav(true)}><Menu size={20}/></button><div className="breadcrumb">الرئيسية <span>/</span> لوحة التحكم</div></div><div className="top-actions"><span className="today"><CalendarDays size={16}/> متابعة مباشرة</span><button className="icon-btn" aria-label="الإشعارات" onClick={() => setNotice("لا توجد إشعارات جديدة.")}><Bell size={19}/></button><div className="avatar">{(user.email ?? "م").slice(0,1).toUpperCase()}</div><div className="user-meta"><b>{user.email}</b><small>حساب المحل</small></div></div></header>
        <div className="content">
          <div className="welcome-row"><div><div className="eyebrow">نظرة عامة</div><h1>أهلاً بك في MY CYBER <span>👋</span></h1><p>تابع أداء محلك وأجهزتك من مكان واحد.</p></div><button className="primary-btn" onClick={() => setShowAdd(true)}><Plus size={18}/> إضافة جهاز</button></div>
          {notice && <div className="notice"><AlertCircle size={17}/>{notice}<button aria-label="إغلاق" onClick={() => setNotice("")}><X size={16}/></button></div>}
          <div className="stats-grid">
            <Stat icon={<Monitor/>} label="إجمالي الأجهزة" value={String(devices.length).padStart(2,"0")} hint="الأجهزة المحفوظة" tone="blue"/>
            <Stat icon={<Activity/>} label="أجهزة تعمل الآن" value={String(activeCount).padStart(2,"0")} hint="حسب الحالة المسجلة" tone="green"/>
            <Stat icon={<Check/>} label="أجهزة متاحة" value={String(freeCount).padStart(2,"0")} hint="جاهزة للتشغيل" tone="purple"/>
            <Stat icon={<Wallet/>} label="إيراد اليوم" value="—" hint="يظهر بعد تفعيل الجلسات" tone="orange"/>
          </div>
          <section className="panel devices-panel">
            <div className="panel-heading"><div><h2>الأجهزة</h2><p>حالة جميع الأجهزة المسجلة في محلك</p></div><button className="secondary-btn" onClick={() => setNotice("إضافة الجهاز وتغيير حالته يحفظان مباشرة في قاعدة البيانات.")}><SlidersHorizontal size={16}/> إدارة الأجهزة</button></div>
            <div className="toolbar"><div className="search-box"><Search size={17}/><input value={query} onChange={e => setQuery(e.target.value)} placeholder="ابحث باسم الجهاز..."/></div><span className="device-total">{filtered.length} جهاز</span></div>
            <div className="device-grid">{filtered.map(device => <article className="device-card" key={device.id}><div className="device-card-top"><div className={`device-icon ${device.type.toLowerCase()}`}><Gamepad2 size={21}/></div><button className="dots-btn" aria-label={`تغيير حالة ${device.name}`} disabled={busy} onClick={() => void toggleStatus(device)}><MoreHorizontal size={20}/></button></div><div className="device-name">{device.name}</div><div className="device-type">{device.type} <span>•</span> {device.rate.toFixed(2)} ج / ساعة</div><div className="device-footer"><Status status={device.status}/><button className="text-action" disabled={busy} onClick={() => void toggleStatus(device)}>{device.status === "متاح" ? "بدء تجريبي" : "تغيير الحالة"}</button></div></article>)}</div>
            {filtered.length === 0 && <div className="empty-state">لا توجد أجهزة محفوظة أو تطابق البحث.</div>}
          </section>
          <OperationsPanel db={db} shopId={shop.id} userId={user.uid} devices={devices} onRefresh={loadWorkspace}/>
          <div className="bottom-grid"><section className="panel mini-panel"><div className="panel-heading"><div><h2>الجلسات الحالية</h2><p>متابعة الأجهزة قيد الاستخدام</p></div><Clock3 size={19}/></div><div className="empty-state compact">سيظهر هنا وقت بداية كل جلسة ومدتها وتكلفتها بعد تفعيل محرك الجلسات.</div></section><section className="panel mini-panel"><div className="panel-heading"><div><h2>تنبيهات المحل</h2><p>ملاحظات تحتاج انتباهك</p></div><Wrench size={19}/></div><div className="alert-line"><span className="alert-dot"/> أجهزة تحت الصيانة <b>{devices.filter(d => d.status === "صيانة").length}</b></div><div className="alert-line muted"><span className="alert-dot green-dot"/> مزامنة قاعدة البيانات مفعّلة</div></section></div>
          <footer>MY CYBER <span>•</span> الإصدار 0.2 <span>•</span> جميع المبالغ بالجنيه المصري</footer>
        </div>
      </section>
      {showAdd && <div className="modal-backdrop" role="presentation" onMouseDown={e => { if (e.target === e.currentTarget) setShowAdd(false); }}><form className="modal" onSubmit={addDevice}><div className="modal-head"><div><h2>إضافة جهاز جديد</h2><p>سيتم حفظ الجهاز في قاعدة بيانات المحل.</p></div><button type="button" className="icon-btn" onClick={() => setShowAdd(false)}><X size={19}/></button></div><label>اسم الجهاز<input required maxLength={80} value={newName} onChange={e => setNewName(e.target.value)} placeholder="مثال: جهاز 07"/></label><label>نوع الجهاز<select value={newType} onChange={e => setNewType(e.target.value as DeviceType)}><option>PS5</option><option>PS4</option><option>PC</option></select></label><label>السعر بالجنيه / الساعة<input required type="number" min="0" step="0.01" value={newRate} onChange={e => setNewRate(e.target.value)}/></label><div className="modal-actions"><button type="button" className="secondary-btn" onClick={() => setShowAdd(false)}>إلغاء</button><button className="primary-btn" type="submit" disabled={busy}><Plus size={17}/> {busy ? "جارٍ الحفظ..." : "حفظ الجهاز"}</button></div></form></div>}
    </main>
  );
}

function Stat({icon, label, value, hint, tone}: {icon: React.ReactNode; label: string; value: string; hint: string; tone: string}) {
  return <article className="stat-card"><div className={`stat-icon ${tone}`}>{icon}</div><div className="stat-copy"><span>{label}</span><strong>{value}</strong><small>{hint}</small></div></article>;
}
function Status({status}: {status: DeviceStatus}) {
  return <span className={`status status-${status === "متاح" ? "free" : status === "يعمل الآن" ? "busy" : "repair"}`}><i/>{status}</span>;
}
