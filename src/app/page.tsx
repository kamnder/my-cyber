"use client";

import { useMemo, useState } from "react";
import {
  Activity, AlertCircle, Bell, CalendarDays, Check, ChevronDown, CircleHelp,
  Clock3, Gamepad2, LayoutDashboard, LogOut, Menu, Monitor, MoreHorizontal,
  Plus, Search, Settings, ShieldCheck, ShoppingBag, SlidersHorizontal,
  Users, Wallet, Wrench, X
} from "lucide-react";

type DeviceStatus = "متاح" | "يعمل الآن" | "صيانة";
type Device = { id: number; name: string; type: "PS5" | "PS4" | "PC"; status: DeviceStatus; rate: number };

const initialDevices: Device[] = [
  { id: 1, name: "جهاز 01", type: "PS5", status: "يعمل الآن", rate: 50 },
  { id: 2, name: "جهاز 02", type: "PS5", status: "متاح", rate: 50 },
  { id: 3, name: "جهاز 03", type: "PS4", status: "يعمل الآن", rate: 35 },
  { id: 4, name: "جهاز 04", type: "PS4", status: "متاح", rate: 35 },
  { id: 5, name: "جهاز 05", type: "PC", status: "صيانة", rate: 25 },
  { id: 6, name: "جهاز 06", type: "PS5", status: "متاح", rate: 50 }
];

const navItems = [
  { label: "لوحة التحكم", icon: LayoutDashboard, active: true },
  { label: "الأجهزة والجلسات", icon: Gamepad2 },
  { label: "العملاء", icon: Users },
  { label: "الفواتير والمدفوعات", icon: Wallet },
  { label: "المنتجات والمخزون", icon: ShoppingBag },
  { label: "التقارير", icon: Activity },
  { label: "الإعدادات", icon: Settings }
];

export default function Home() {
  const [devices, setDevices] = useState(initialDevices);
  const [query, setQuery] = useState("");
  const [showAdd, setShowAdd] = useState(false);
  const [newName, setNewName] = useState("");
  const [newType, setNewType] = useState<Device["type"]>("PS5");
  const [newRate, setNewRate] = useState("50");
  const [mobileNav, setMobileNav] = useState(false);
  const [notice, setNotice] = useState("");

  const filtered = useMemo(() => devices.filter(d => d.name.includes(query)), [devices, query]);
  const activeCount = devices.filter(d => d.status === "يعمل الآن").length;
  const freeCount = devices.filter(d => d.status === "متاح").length;

  function addDevice(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const rate = Number(newRate);
    if (!newName.trim() || !Number.isSafeInteger(Math.round(rate * 100)) || rate < 0) return;
    setDevices(current => [...current, {
      id: Math.max(0, ...current.map(d => d.id)) + 1,
      name: newName.trim(),
      type: newType,
      status: "متاح",
      rate
    }]);
    setNewName("");
    setNewRate("50");
    setShowAdd(false);
    setNotice("تمت إضافة الجهاز إلى العرض التجريبي.");
  }

  function toggleStatus(id: number) {
    setDevices(current => current.map(d => d.id === id
      ? { ...d, status: d.status === "متاح" ? "يعمل الآن" : d.status === "يعمل الآن" ? "متاح" : "صيانة" }
      : d));
  }

  return (
    <main className="app-shell">
      <aside className={`sidebar ${mobileNav ? "sidebar-open" : ""}`}>
        <div className="brand"><div className="brand-mark"><Gamepad2 size={24}/></div><div><b>MY CYBER</b><small>إدارة مركز الألعاب</small></div></div>
        <div className="branch-card"><span className="branch-dot"/><div><b>فرعك الرئيسي</b><small>مساحة تجريبية</small></div><ChevronDown size={16}/></div>
        <div className="nav-caption">القائمة الرئيسية</div>
        <nav>{navItems.map(({label, icon: Icon, active}) => <button key={label} className={`nav-link ${active ? "active" : ""}`} onClick={() => { setNotice(label === "لوحة التحكم" ? "" : "هذه الشاشة ستُفعّل ضمن دفعات التطوير التالية."); setMobileNav(false); }}><Icon size={18}/><span>{label}</span>{active && <i/>}</button>)}</nav>
        <div className="sidebar-bottom"><div className="secure-note"><ShieldCheck size={18}/><div><b>بياناتك محمية</b><small>كل محل له مساحة مستقلة</small></div></div><button className="nav-link"><CircleHelp size={18}/>المساعدة والدعم</button><button className="nav-link"><LogOut size={18}/>تسجيل الخروج</button></div>
      </aside>
      {mobileNav && <button aria-label="إغلاق القائمة" className="mobile-scrim" onClick={() => setMobileNav(false)}/>}
      <section className="workspace">
        <header className="topbar"><div className="topbar-start"><button className="icon-btn mobile-menu" aria-label="القائمة" onClick={() => setMobileNav(true)}><Menu size={20}/></button><div className="breadcrumb">الرئيسية <span>/</span> لوحة التحكم</div></div><div className="top-actions"><span className="today"><CalendarDays size={16}/> الأربعاء، 11 ديسمبر 2026</span><button className="icon-btn" aria-label="الإشعارات" onClick={() => setNotice("لا توجد إشعارات جديدة.")}><Bell size={19}/></button><div className="avatar">م</div><div className="user-meta"><b>مدير المحل</b><small>المالك</small></div></div></header>
        <div className="content">
          <div className="welcome-row"><div><div className="eyebrow">نظرة عامة</div><h1>أهلاً بك في MY CYBER <span>👋</span></h1><p>تابع أداء محلك وأجهزتك من مكان واحد.</p></div><button className="primary-btn" onClick={() => setShowAdd(true)}><Plus size={18}/> إضافة جهاز</button></div>
          {notice && <div className="notice"><AlertCircle size={17}/>{notice}<button aria-label="إغلاق" onClick={() => setNotice("")}><X size={16}/></button></div>}
          <div className="stats-grid">
            <Stat icon={<Monitor/>} label="إجمالي الأجهزة" value={String(devices.length).padStart(2,"0")} hint="كل الأجهزة المسجلة" tone="blue"/>
            <Stat icon={<Activity/>} label="أجهزة تعمل الآن" value={String(activeCount).padStart(2,"0")} hint="جلسات نشطة" tone="green"/>
            <Stat icon={<Check/>} label="أجهزة متاحة" value={String(freeCount).padStart(2,"0")} hint="جاهزة للتشغيل" tone="purple"/>
            <Stat icon={<Wallet/>} label="إيراد اليوم" value="—" hint="يظهر بعد تفعيل الجلسات" tone="orange"/>
          </div>
          <section className="panel devices-panel">
            <div className="panel-heading"><div><h2>الأجهزة</h2><p>حالة جميع الأجهزة المسجلة في محلك</p></div><button className="secondary-btn" onClick={() => setNotice("يمكنك إدارة الأجهزة في هذا العرض التجريبي بإضافة جهاز أو تغيير حالته.")}><SlidersHorizontal size={16}/> إدارة الأجهزة</button></div>
            <div className="toolbar"><div className="search-box"><Search size={17}/><input value={query} onChange={e => setQuery(e.target.value)} placeholder="ابحث باسم الجهاز..."/></div><span className="device-total">{filtered.length} جهاز</span></div>
            <div className="device-grid">{filtered.map(device => <article className="device-card" key={device.id}><div className="device-card-top"><div className={`device-icon ${device.type.toLowerCase()}`}><Gamepad2 size={21}/></div><button className="dots-btn" aria-label={`خيارات ${device.name}`} onClick={() => toggleStatus(device.id)}><MoreHorizontal size={20}/></button></div><div className="device-name">{device.name}</div><div className="device-type">{device.type} <span>•</span> {device.rate} ج / ساعة</div><div className="device-footer"><Status status={device.status}/><button className="text-action" onClick={() => toggleStatus(device.id)}>{device.status === "متاح" ? "بدء تجريبي" : "تغيير الحالة"}</button></div></article>)}</div>
            {filtered.length === 0 && <div className="empty-state">لا توجد أجهزة تطابق البحث.</div>}
          </section>
          <div className="bottom-grid"><section className="panel mini-panel"><div className="panel-heading"><div><h2>الجلسات الحالية</h2><p>متابعة الأجهزة قيد الاستخدام</p></div><Clock3 size={19}/></div><div className="empty-state compact">سيظهر هنا وقت بداية كل جلسة ومدتها وتكلفتها بعد تفعيل محرك الجلسات.</div></section><section className="panel mini-panel"><div className="panel-heading"><div><h2>تنبيهات المحل</h2><p>ملاحظات تحتاج انتباهك</p></div><Wrench size={19}/></div><div className="alert-line"><span className="alert-dot"/> جهاز واحد تحت الصيانة <b>{devices.filter(d => d.status === "صيانة").length}</b></div><div className="alert-line muted"><span className="alert-dot green-dot"/> لا توجد تنبيهات أخرى</div></section></div>
          <footer>MY CYBER <span>•</span> الإصدار التمهيدي 0.1 <span>•</span> جميع المبالغ بالجنيه المصري</footer>
        </div>
      </section>
      {showAdd && <div className="modal-backdrop" role="presentation" onMouseDown={e => { if (e.target === e.currentTarget) setShowAdd(false); }}><form className="modal" onSubmit={addDevice}><div className="modal-head"><div><h2>إضافة جهاز جديد</h2><p>أدخل بيانات الجهاز وسعر الساعة المبدئي.</p></div><button type="button" className="icon-btn" onClick={() => setShowAdd(false)}><X size={19}/></button></div><label>اسم الجهاز<input required value={newName} onChange={e => setNewName(e.target.value)} placeholder="مثال: جهاز 07"/></label><label>نوع الجهاز<select value={newType} onChange={e => setNewType(e.target.value as Device["type"])}><option>PS5</option><option>PS4</option><option>PC</option></select></label><label>السعر بالجنيه / الساعة<input required type="number" min="0" step="0.01" value={newRate} onChange={e => setNewRate(e.target.value)}/></label><div className="modal-actions"><button type="button" className="secondary-btn" onClick={() => setShowAdd(false)}>إلغاء</button><button className="primary-btn" type="submit"><Plus size={17}/> إضافة الجهاز</button></div></form></div>}
    </main>
  );
}

function Stat({icon, label, value, hint, tone}: {icon: React.ReactNode; label: string; value: string; hint: string; tone: string}) {
  return <article className="stat-card"><div className={`stat-icon ${tone}`}>{icon}</div><div className="stat-copy"><span>{label}</span><strong>{value}</strong><small>{hint}</small></div></article>;
}
function Status({status}: {status: DeviceStatus}) {
  return <span className={`status status-${status === "متاح" ? "free" : status === "يعمل الآن" ? "busy" : "repair"}`}><i/>{status}</span>;
}