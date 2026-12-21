"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import {
  Activity, AlertCircle, Bell, CalendarDays, Check, ChevronDown,
  Clock3, Gamepad2, LayoutDashboard, LogOut, Menu, Monitor, MoreHorizontal,
  Plus, Search, ShieldCheck, SlidersHorizontal, MessageCircle,
  Wallet, X
} from "lucide-react";
import { createUserWithEmailAndPassword, onAuthStateChanged, signInWithEmailAndPassword, signOut as firebaseSignOut, type User } from "firebase/auth";
import { addDoc, collection, doc, getDoc, getDocs, limit, onSnapshot, query as firestoreQuery, serverTimestamp, setDoc, Timestamp, where } from "firebase/firestore";
import { getFirebaseServices } from "@/lib/firebase";
import OperationsPanel from "@/components/OperationsPanel";

type DeviceStatus = "متاح" | "يعمل الآن" | "صيانة";
declare global { interface Window { MyCyberTV?: { pairScreen: (host: string, pin: string, deviceName: string) => string; controlScreen: (deviceName: string, action: string) => string } } }
type DeviceType = "PS5" | "PS4" | "PC" | "Smart TV";
type Device = { id: string; name: string; type: DeviceType; status: DeviceStatus; rate: number | null; smartTvPlatform?: string; smartTvBrand?: string; controlState?: string; ps4PairingState?: string; ps4PairedByUid?: string };
type DbDevice = { id: string; name: string; deviceType: DeviceType; status?: "available" | "running" | "maintenance"; hourlyRatePiasters?: number | null; smartTvPlatform?: string; smartTvBrand?: string; controlState?: string; ps4PairingState?: string; ps4PairedByUid?: string };
type Ps4RemoteCommand = { id: string; type: string; key?: string; status: string; resultMessage?: string; issuedAt?: { toDate?: () => Date } };

const navItems = [
  { label: "لوحة التحكم", icon: LayoutDashboard, target: "dashboard", active: true },
  { label: "الأجهزة والجلسات", icon: Gamepad2, target: "devices" },
  { label: "حسابات المحل", icon: Wallet, target: "operations" },
  { label: "الفواتير والسجل", icon: Activity, target: "operations" },
  { label: "بيانات المحل", icon: SlidersHorizontal, target: "shop-settings" }
];

const statusToArabic: Record<"available" | "running" | "maintenance", DeviceStatus> = {
  available: "متاح", running: "يعمل الآن", maintenance: "صيانة"
};
export default function Home() {
  const { auth, db } = useMemo(() => getFirebaseServices(), []);
  const [user, setUser] = useState<User | null>(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [authMode, setAuthMode] = useState<"login" | "signup">("login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [shop, setShop] = useState<{id:string;name:string;ownerId?:string;logoDataUrl?:string|null} | null>(null);
  const [shopName, setShopName] = useState("");
  const [editShopName, setEditShopName] = useState("");
  const [shopLogo, setShopLogo] = useState<string | null>(null);
  const [preferredDevice, setPreferredDevice] = useState("");
  const [devices, setDevices] = useState<Device[]>([]);
  const [query, setQuery] = useState("");
  const [showAdd, setShowAdd] = useState(false);
  const [newName, setNewName] = useState("");
  const [newType, setNewType] = useState<DeviceType>("PS5");
  const [tvBrand, setTvBrand] = useState("غير محدد");
  const [tvPlatform, setTvPlatform] = useState("Android TV");
  const [tvIp, setTvIp] = useState("");
  const [tvPin, setTvPin] = useState("");
  const [newRate, setNewRate] = useState("50");
  const [mobileNav, setMobileNav] = useState(false);
  const [notice, setNotice] = useState("");
  const [selectedPs4, setSelectedPs4] = useState("");
  const [ps4Busy, setPs4Busy] = useState(false);
  const [ps4RateInput, setPs4RateInput] = useState("");
  const [ps4Commands, setPs4Commands] = useState<Ps4RemoteCommand[]>([]);

  const loadWorkspace = useCallback(async () => {
    const uid = auth?.currentUser?.uid;
    if (!db || !uid) return;
    try {
      const [ownedSnapshot, membershipSnapshot] = await Promise.all([
        getDocs(firestoreQuery(collection(db, "shops"), where("ownerId", "==", uid))),
        getDocs(collection(db, "users", uid, "shopMemberships"))
      ]);
      const owned = ownedSnapshot.docs.map(item => ({ id: item.id, ...(item.data() as { name: string; ownerId?: string; logoDataUrl?: string | null }) }));
      const memberShops = await Promise.all(membershipSnapshot.docs.map(async membership => {
        const shopSnapshot = await getDoc(doc(db, "shops", membership.id));
        return shopSnapshot.exists() ? { id: shopSnapshot.id, ...(shopSnapshot.data() as { name: string; ownerId?: string; logoDataUrl?: string | null }) } : null;
      }));
      const availableShops = [...owned, ...memberShops.filter((item): item is {id:string;name:string;ownerId?:string;logoDataUrl?:string|null} => item !== null)];
      const uniqueShops = Array.from(new Map(availableShops.map(item => [item.id, item])).values());
      const shopData = uniqueShops[0];
      if (!shopData) { setShop(null); setDevices([]); return; }
      setShop({ id: shopData.id, name: shopData.name, ownerId: shopData.ownerId, logoDataUrl: shopData.logoDataUrl ?? null });
      setEditShopName(shopData.name);
      setShopLogo(shopData.logoDataUrl ?? null);
      const deviceSnapshot = await getDocs(collection(db, "shops", shopData.id, "devices"));
      setDevices(deviceSnapshot.docs.map(item => {
        const d = item.data() as DbDevice;
        return {
          id: item.id, name: d.name, type: d.deviceType, status: statusToArabic[d.status ?? "maintenance"],
          rate: d.hourlyRatePiasters == null ? null : Number(d.hourlyRatePiasters) / 100, smartTvPlatform: d.smartTvPlatform, smartTvBrand: d.smartTvBrand, controlState: d.controlState, ps4PairingState: d.ps4PairingState, ps4PairedByUid: d.ps4PairedByUid
        };
      }));
    } catch (error) {
      setNotice("تعذر تحميل بيانات المحل: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    }
  }, [auth, db]);

  useEffect(() => {
    if (typeof window === "undefined") return;
    if ("serviceWorker" in navigator) {
      void navigator.serviceWorker.register("/my-cyber-sw.js").catch(error => {
        console.error("MY CYBER offline files could not be registered", error);
      });
    }
    if (navigator.storage?.persist) {
      void navigator.storage.persist().then(granted => {
        if (!granted) console.info("Browser did not grant persistent storage; offline data remains subject to browser cleanup.");
      }).catch(() => undefined);
    }
  }, []);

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

  useEffect(() => {
    if (!db || !shop?.id || !user?.uid) { setPs4Commands([]); return; }
    const recentCommands = firestoreQuery(
      collection(db, "shops", shop.id, "remoteCommands"),
      where("requestedBy", "==", user.uid),
      limit(10)
    );
    return onSnapshot(recentCommands, snapshot => {
      setPs4Commands(snapshot.docs.map(item => {
        const data = item.data() as Omit<Ps4RemoteCommand, "id">;
        return { id: item.id, ...data };
      }));
    }, error => {
      setNotice("تعذر تحديث حالة أوامر PS4: " + error.message);
    });
  }, [db, shop?.id, user?.uid]);

  const filtered = useMemo(() => devices.filter(d => d.name.toLowerCase().includes(query.toLowerCase())), [devices, query]);
  const activeCount = devices.filter(d => d.status === "يعمل الآن").length;
  const freeCount = devices.filter(d => d.status === "متاح").length;
  const pairedPs4Count = devices.filter(d => d.type === "PS4" && d.ps4PairingState === "paired").length;
  const waitingPs4Count = devices.filter(d => d.type === "PS4" && d.ps4PairingState !== "paired").length;
  const configuredRates = devices.map(device => device.rate).filter((rate): rate is number => rate !== null);
  const minimumRate = configuredRates.length ? Math.min(...configuredRates) : null;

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
      setShop({ id: created.id, name: shopName.trim(), ownerId: user.uid, logoDataUrl: null }); setEditShopName(shopName.trim()); setShopLogo(null); setShopName("");
      setNotice("تم إنشاء المحل بنجاح."); await loadWorkspace();
    } catch (error) {
      setNotice("تعذر إنشاء المحل: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setBusy(false); }
  }

  async function addDevice(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const rate = Number(newRate);
    if (!db || !shop || !newName.trim() || !Number.isFinite(rate) || rate < 0 || !Number.isSafeInteger(Math.round(rate * 100))) return;
    if (newType === "Smart TV" && (!tvIp.trim() || !/^\\d{6}$/.test(tvPin.trim()))) {
      setNotice("أدخل عنوان IP ورمز الاقتران المكوّن من 6 أرقام للشاشة."); return;
    }
    setBusy(true); setNotice("");
    try {
      const deviceRef = await addDoc(collection(db, "shops", shop.id, "devices"), {
        name: newName.trim(), deviceType: newType, status: "available",
        hourlyRatePiasters: Math.round(rate * 100),
        ...(newType === "Smart TV" ? { smartTvBrand: tvBrand, smartTvPlatform: tvPlatform, controlState: "pairing_pending", endAction: "black_screen" } : {}),
        createdAt: serverTimestamp()
      });
      let pairNotice = "";
      if (newType === "Smart TV") {
        if (!window.MyCyberTV?.pairScreen) {
          pairNotice = " تم تسجيل الشاشة، لكن أكمل الاقتران من تطبيق MY CYBER المثبّت على الهاتف.";
        } else {
          const result = JSON.parse(window.MyCyberTV.pairScreen(tvIp.trim(), tvPin.trim(), newName.trim())) as {ok?:boolean; error?:string};
          if (!result.ok) throw new Error(result.error || "فشل اقتران الشاشة");
          await setDoc(doc(db, "shops", shop.id, "devices", deviceRef.id), { controlState: "connected", localPairing: true, updatedAt: serverTimestamp() }, {merge:true});
          pairNotice = " وتم تأكيد اقتران الشاشة.";
        }
      }
      setNewName(""); setNewRate("50"); setTvBrand("غير محدد"); setTvPlatform("Android TV"); setTvIp(""); setTvPin(""); setShowAdd(false);
      setNotice("تم تسجيل الجهاز بنجاح." + pairNotice); await loadWorkspace();
    } catch (error) {
      setNotice("تم حفظ الجهاز إن كان التسجيل قد اكتمل، لكن تعذرت العملية: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
      await loadWorkspace();
    } finally { setBusy(false); }
  }

  async function saveShopProfile(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!db || !shop || shop.ownerId !== user?.uid || editShopName.trim().length < 2) {
      setNotice("تعديل بيانات المحل متاح لصاحب المحل فقط، ويجب إدخال اسم صحيح.");
      return;
    }
    setBusy(true); setNotice("");
    try {
      await setDoc(doc(db, "shops", shop.id), {
        name: editShopName.trim(), logoDataUrl: shopLogo, updatedAt: serverTimestamp()
      }, { merge: true });
      setNotice("تم حفظ اسم المحل وصورته في قاعدة البيانات.");
      await loadWorkspace();
    } catch (error) {
      setNotice("تعذر حفظ بيانات المحل: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setBusy(false); }
  }

  function handleShopLogo(file?: File) {
    if (!file) return;
    if (!file.type.startsWith("image/")) { setNotice("اختر ملف صورة صالحاً."); return; }
    if (file.size > 8 * 1024 * 1024) { setNotice("حجم الصورة كبير. اختر صورة أقل من 8 ميجابايت."); return; }
    const reader = new FileReader();
    reader.onload = () => {
      const image = new Image();
      image.onload = () => {
        const canvas = document.createElement("canvas");
        const scale = Math.min(1, 480 / Math.max(image.width, image.height));
        canvas.width = Math.max(1, Math.round(image.width * scale));
        canvas.height = Math.max(1, Math.round(image.height * scale));
        const context = canvas.getContext("2d");
        if (!context) { setNotice("تعذر تجهيز الصورة."); return; }
        context.drawImage(image, 0, 0, canvas.width, canvas.height);
        const data = canvas.toDataURL("image/jpeg", 0.72);
        if (data.length > 700000) { setNotice("الصورة الناتجة كبيرة. اختر صورة أبسط أو أصغر."); return; }
        setShopLogo(data); setNotice("تم تجهيز صورة المحل. اضغط حفظ البيانات لتثبيتها.");
      };
      image.onerror = () => setNotice("تعذر قراءة الصورة.");
      image.src = String(reader.result);
    };
    reader.onerror = () => setNotice("تعذر تحميل الصورة.");
    reader.readAsDataURL(file);
  }

  async function authorizePs4Agent() {
    if (!db || !shop || !user || shop.ownerId !== user.uid) {
      setNotice("اعتماد هاتف المحل متاح لصاحب المحل فقط.");
      return;
    }
    const agentUid = user.uid;
    if (agentUid !== user.uid) {
      setNotice("سجّل تطبيق Android بحساب صاحب المحل نفسه لإتمام الاقتران.");
      return;
    }
    setPs4Busy(true);
    try {
      await setDoc(doc(db, "shops", shop.id, "remoteAgents", agentUid), {
        agentUid, label: "MY CYBER Android Bridge", enabled: true
      }, { merge: true });
      setNotice("تم اعتماد هاتف المحل. أكمل الاقتران المحلي من تطبيق Android.");
    } catch (error) {
      setNotice("تعذر اعتماد هاتف المحل: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setPs4Busy(false); }
  }

  async function sendPs4Command(type: "WAKE" | "REST_MODE" | "KEY_DOWN" | "KEY_UP" | "KEY_TAP", key?: string) {
    if (!db || !shop || !user || !selectedPs4) return;
    const device = devices.find(item => item.id === selectedPs4 && item.type === "PS4");
    const agentUid = user.uid;
    if (!device || device.ps4PairingState !== "paired" || device.ps4PairedByUid !== agentUid) {
      setNotice("هذا الجهاز غير مقترن أو غير مرتبط بهاتف المحل المعتمد.");
      return;
    }
    if (shop.ownerId !== user.uid || agentUid !== user.uid) {
      setNotice("أوامر PS4 متاحة لصاحب المحل بعد اعتماد هاتف Android.");
      return;
    }
    if (type.startsWith("KEY_") && !["UP", "DOWN", "LEFT", "RIGHT", "ENTER", "BACK", "OPTIONS", "PS"].includes(key ?? "")) {
      setNotice("زر التحكم غير صالح.");
      return;
    }
    setPs4Busy(true);
    try {
      const agent = await getDoc(doc(db, "shops", shop.id, "remoteAgents", agentUid));
      if (!agent.exists() || agent.data().enabled !== true) throw new Error("هاتف المحل غير معتمد أو تم تعطيله.");
      const issuedAt = Timestamp.now();
      const commandRef = doc(collection(db, "shops", shop.id, "remoteCommands"));
      await setDoc(commandRef, {
        commandId: commandRef.id,
        deviceId: selectedPs4,
        agentUid,
        requestedBy: user.uid,
        type,
        ...(key ? { key } : {}),
        status: "QUEUED",
        issuedAt,
        expiresAt: Timestamp.fromMillis(issuedAt.toMillis() + 60_000)
      });
      setNotice("تم إرسال الأمر إلى هاتف المحل. انتظر نتيجة التنفيذ.");
    } catch (error) {
      setNotice("تعذر إرسال أمر PS4: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setPs4Busy(false); }
  }

  async function savePs4Rate() {
    if (!db || !shop || !user || shop.ownerId !== user.uid || !selectedPs4) return;
    const device = devices.find(item => item.id === selectedPs4 && item.type === "PS4");
    const rate = Number(ps4RateInput);
    if (!device || device.ps4PairingState !== "paired" || !ps4RateInput.trim() || !Number.isFinite(rate) || rate < 0 || !Number.isSafeInteger(Math.round(rate * 100))) {
      setNotice("أدخل سعراً صحيحاً للساعة بعد إتمام اقتران PS4.");
      return;
    }
    setPs4Busy(true);
    try {
      await setDoc(doc(db, "shops", shop.id, "devices", selectedPs4), {
        hourlyRatePiasters: Math.round(rate * 100),
        ...(device.status === "صيانة" && device.rate === null ? { status: "available" } : {}),
        updatedAt: serverTimestamp()
      }, { merge: true });
      setNotice("تم حفظ سعر ساعة PS4. أصبح الجهاز متاحاً لفتح الجلسات.");
      await loadWorkspace();
    } catch (error) {
      setNotice("تعذر حفظ سعر PS4: " + (error instanceof Error ? error.message : "خطأ غير معروف"));
    } finally { setPs4Busy(false); }
  }

  async function tapPs4Key(key: string) {
    await sendPs4Command("KEY_TAP", key);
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
    <main className="app-shell" id="dashboard">
      <aside className={`sidebar ${mobileNav ? "sidebar-open" : ""}`}>
        <div className="brand"><div className="brand-mark"><Gamepad2 size={24}/></div><div><b>MY CYBER</b><small>إدارة مركز الألعاب</small></div></div>
        <div className="branch-card"><span className="branch-dot"/><div><b>{shop.name}</b><small>مساحة المحل</small></div><ChevronDown size={16}/></div>
        <div className="nav-caption">القائمة الرئيسية</div>
        <nav>{navItems.map(({label, icon: Icon, target, active}) => <button key={label} className={`nav-link ${active ? "active" : ""}`} onClick={() => { document.getElementById(target)?.scrollIntoView({behavior:"smooth", block:"start"}); setMobileNav(false); }}><Icon size={18}/><span>{label}</span>{active && <i/>}</button>)}</nav>
        <div className="sidebar-bottom"><div className="secure-note"><ShieldCheck size={18}/><div><b>بياناتك محمية</b><small>كل محل له مساحة مستقلة</small></div></div><button className="nav-link" onClick={signOut}><LogOut size={18}/>تسجيل الخروج</button></div>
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
            <Stat icon={<Wallet/>} label="أقل سعر للساعة" value={minimumRate === null ? "—" : `${minimumRate.toFixed(2)} ج`} hint="حسب تسعير الأجهزة المحفوظة" tone="orange"/>
          </div>
          <section className="panel devices-panel" id="devices">
            <div className="panel-heading"><div><h2>الأجهزة</h2><p>حالة جميع الأجهزة المسجلة في محلك</p></div><button className="secondary-btn" onClick={() => setShowAdd(true)}><SlidersHorizontal size={16}/> إضافة / إدارة الأجهزة</button></div>
            <div className="toolbar"><div className="search-box"><Search size={17}/><input value={query} onChange={e => setQuery(e.target.value)} placeholder="ابحث باسم الجهاز..."/></div><span className="device-total">{filtered.length} جهاز</span></div>
            <div className="device-grid">{filtered.map(device => <article className="device-card" key={device.id}><div className="device-card-top"><div className={`device-icon ${device.type.toLowerCase()}`}><Gamepad2 size={21}/></div><button className="dots-btn" aria-label={`فتح مؤقّت ${device.name}`} onClick={() => { setPreferredDevice(device.id); document.getElementById("operations")?.scrollIntoView({behavior:"smooth"}); }}><MoreHorizontal size={20}/></button></div><div className="device-name">{device.name}</div><div className="device-type">{device.type === "Smart TV" ? `${device.smartTvBrand ?? "شاشة"} • ${device.smartTvPlatform ?? "نظام غير محدد"}` : device.type} <span>•</span> {device.rate === null ? "السعر غير محدد" : `${device.rate.toFixed(2)} ج / ساعة`}</div>{device.type === "Smart TV" && <><div className="device-type">حالة الشاشة: {device.controlState === "connected" ? "مقترنة" : "بانتظار الاقتران"}</div><div className="device-footer"><button className="text-action" type="button" onClick={() => { const result = window.MyCyberTV?.controlScreen(device.name, "GET_STATE"); setNotice(result ? (JSON.parse(result).ok ? "الشاشة متصلة: " + JSON.parse(result).state : "تعذر فحص الشاشة: " + (JSON.parse(result).error || "خطأ")) : "افتح النظام من تطبيق MY CYBER على الهاتف للتحكم المحلي."); }}>فحص الاتصال</button><button className="text-action" type="button" onClick={() => { const result = window.MyCyberTV?.controlScreen(device.name, "SET_ACTIVE"); setNotice(result && JSON.parse(result).ok ? "تم تأكيد إظهار الشاشة." : "لم يصل تأكيد من الشاشة."); }}>إظهار</button><button className="text-action" type="button" onClick={() => { const result = window.MyCyberTV?.controlScreen(device.name, "SET_BLACK"); setNotice(result && JSON.parse(result).ok ? "تم تأكيد الشاشة السوداء." : "لم يصل تأكيد من الشاشة."); }}>شاشة سوداء</button></div></>}<div className="device-footer"><Status status={device.status}/><button className="text-action" onClick={() => { setPreferredDevice(device.id); document.getElementById("operations")?.scrollIntoView({behavior:"smooth"}); }}>فتح المؤقّت</button></div></article>)}</div>
            {filtered.length === 0 && <div className="empty-state">لا توجد أجهزة محفوظة أو تطابق البحث.</div>}
          </section>
          <section className="panel" id="ps4-remote">
            <div className="panel-heading"><div><h2>ريموت PS4</h2><p>أوامر مباشرة عبر جهاز Android الموجود في المحل.</p></div><Gamepad2 size={20}/></div>
            <div className="operation-card ps4-connection-guide" style={{marginBottom:16}}>
              <div className="panel-heading"><div><h3>ربط جهاز PS4</h3><p>حالة الاقتران من هاتف المحل</p></div><ShieldCheck size={20}/></div>
              <div className="alert-line"><span>الأجهزة المقترنة</span><b>{pairedPs4Count}</b><span>•</span><span>بانتظار الاقتران</span><b>{waitingPs4Count}</b></div>
              <p>لا يمكن للمتصفح البحث عن PS4 أو إدخال رمز الاقتران. افتح تطبيق MY CYBER على هاتف Android المسجّل بحساب صاحب المحل، ثم اضغط «إعداد PS4»، واختر الجهاز وأكمل الاقتران محلياً.</p>
              <p className="muted-copy">رمز Add Device: ثمانية أرقام من شاشة PS4. معرّف PSN Account ID: ست عشرة خانة Hex، وهو حقل منفصل. لا تدخل هذه البيانات في الموقع.</p>
              {pairedPs4Count > 0 ? <div className="alert-line"><Check size={16}/><b>تم تسجيل {pairedPs4Count} جهاز مقترن</b> — يمكنك اختيار الجهاز من قائمة الريموت أدناه.</div> : <div className="alert-line"><AlertCircle size={16}/><b>لم يظهر جهاز PS4 مقترن بعد.</b></div>}
            </div>
            <div className="operations-grid">
              <div className="operation-card">
                <label>جهاز PS4<select value={selectedPs4} onChange={e=>{setSelectedPs4(e.target.value);const found=devices.find(d=>d.id===e.target.value);setPs4RateInput(found?.rate == null ? "" : String(found.rate));}}><option value="">اختر جهاز PS4</option>{devices.filter(d=>d.type==="PS4").map(d=><option key={d.id} value={d.id}>{d.name}</option>)}</select></label>
                <label>سعر الساعة بالجنيه المصري<input type="number" min="0" step="0.01" value={ps4RateInput} onChange={e=>setPs4RateInput(e.target.value)} placeholder="أدخل سعر الساعة"/></label>
                <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void savePs4Rate()}>حفظ سعر الساعة</button>
                <button type="button" className="secondary-btn" disabled={ps4Busy} onClick={()=>void authorizePs4Agent()}>اعتماد هاتف المحل</button>
                <div className="modal-actions">
                  <button type="button" className="primary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void sendPs4Command("WAKE")} >تشغيل PS4</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void sendPs4Command("REST_MODE")}>وضع الاستعداد</button>
                </div>
              </div>
              <div className="operation-card">
                <h3>أزرار التحكم</h3>
                <div className="ps4-pad" style={{display:"grid",gridTemplateColumns:"repeat(3,minmax(54px,1fr))",gap:8,maxWidth:280}}>
                  <span/>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("UP")}>↑</button>
                  <span/>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("LEFT")}>←</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("DOWN")}>↓</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("RIGHT")}>→</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("BACK")}>○ رجوع</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("ENTER")}>× تأكيد</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("OPTIONS")}>OPTIONS</button>
                  <button type="button" className="secondary-btn" disabled={ps4Busy || !selectedPs4 || devices.find(d=>d.id===selectedPs4)?.ps4PairingState!=="paired"} onClick={()=>void tapPs4Key("PS")}>PS</button>
                </div>
                <small>أزرار الاتجاهات والتأكيد تعمل بعد اتصال جلسة التحكم المحلية بالـ PS4.</small>
              </div>
            </div>
            <div className="operation-card" style={{marginTop:16}}>
              <h3>آخر أوامر الريموت</h3>
              {ps4Commands.length === 0 ? <small>لا توجد أوامر مرسلة من هذا الحساب حتى الآن.</small> : <div className="command-history">{ps4Commands.map(command => <div key={command.id} className="alert-line"><span>{command.type}{command.key ? ` • ${command.key}` : ""}</span><b>{command.status === "QUEUED" ? "في الانتظار" : command.status === "RUNNING" ? "قيد التنفيذ" : command.status === "SUCCEEDED" ? "نجح" : command.status === "FAILED" ? "فشل" : command.status === "EXPIRED" ? "انتهت المهلة" : command.status}</b>{command.resultMessage && <small>{command.resultMessage}</small>}</div>)}</div>}
            </div>
            <div className="notice">لا تُرسل بيانات الاقتران أو كلمات المرور إلى Firebase. يجب اعتماد هاتف المحل وإتمام اقتران PS4 محلياً قبل استخدام الأزرار.</div>
          </section>
          <OperationsPanel db={db} shopId={shop.id} userId={user.uid} shopName={shop.name} shopLogo={shop.logoDataUrl} devices={devices.map(device => ({ ...device, rate: device.rate ?? 0 }))} preferredDeviceId={preferredDevice} onDeviceSelected={() => setPreferredDevice("")} onRefresh={loadWorkspace}/>
          <section className="panel shop-settings" id="shop-settings"><div className="panel-heading"><div><h2>بيانات المحل والفاتورة</h2><p>الاسم والصورة التي ستظهر في فواتير هذا المحل.</p></div><SlidersHorizontal size={19}/></div>{shop.ownerId === user.uid ? <form className="shop-settings-form" onSubmit={saveShopProfile}><label>اسم المحل<input required minLength={2} maxLength={120} value={editShopName} onChange={e=>setEditShopName(e.target.value)} /></label><label>صورة المحل<input type="file" accept="image/*" onChange={e=>handleShopLogo(e.target.files?.[0])}/></label>{shopLogo && <img className="shop-logo-preview" src={shopLogo} alt="معاينة صورة المحل"/>}<div className="modal-actions"><button className="primary-btn" disabled={busy}>حفظ بيانات المحل</button></div></form> : <p className="muted-copy">تعديل اسم وصورة المحل متاح لصاحب المحل فقط.</p>}</section>
          <div className="panel mini-panel"><div className="panel-heading"><div><h2>حالة النظام</h2><p>الأجهزة والجلسات والمعاملات مرتبطة بقاعدة بيانات المحل.</p></div><ShieldCheck size={19}/></div><div className="alert-line"><span className="alert-dot"/> أجهزة تحت الصيانة <b>{devices.filter(d => d.status === "صيانة").length}</b></div><div className="alert-line muted">تظهر حالة الأجهزة حسب آخر تحديث محفوظ.</div></div>
          <footer>MY CYBER <span>•</span> الإصدار 0.3 <span>•</span> جميع المبالغ بالجنيه المصري <span>•</span> المطور <b className="creator-name">KAMNDER</b> <span>•</span> <a className="creator-contact" href="https://wa.me/249915121132?text=%D9%85%D8%B1%D8%AD%D8%A8%D8%A7%D9%8B%D8%8C%20%D8%A3%D8%B1%D9%8A%D8%AF%20%D8%A7%D9%84%D8%AA%D9%88%D8%A7%D8%B5%D9%84%20%D9%85%D8%B9%20%D9%85%D9%86%D8%B4%D8%A6%20MY%20CYBER" target="_blank" rel="noopener noreferrer"><MessageCircle size={15}/> 249915121132</a></footer>
        </div>
      </section>
      {showAdd && <div className="modal-backdrop" role="presentation" onMouseDown={e => { if (e.target === e.currentTarget) setShowAdd(false); }}><form className="modal" onSubmit={addDevice}><div className="modal-head"><div><h2>إضافة جهاز جديد</h2><p>سيتم حفظ الجهاز في قاعدة بيانات المحل.</p></div><button type="button" className="icon-btn" onClick={() => setShowAdd(false)}><X size={19}/></button></div><label>اسم الجهاز<input required maxLength={80} value={newName} onChange={e => setNewName(e.target.value)} placeholder="مثال: جهاز 07"/></label><label>نوع الجهاز<select value={newType} onChange={e => setNewType(e.target.value as DeviceType)}><option>PS5</option><option>PS4</option><option>PC</option><option>Smart TV</option></select></label>{newType === "Smart TV" && <><label>الشركة المصنّعة<select value={tvBrand} onChange={e => setTvBrand(e.target.value)}><option>غير محدد</option><option>Samsung</option><option>LG</option><option>Sony</option><option>TCL</option><option>Hisense</option><option>Philips</option><option>Sharp</option><option>غير ذلك</option></select></label><label>نظام الشاشة<select value={tvPlatform} onChange={e => setTvPlatform(e.target.value)}><option>Android TV</option><option>Google TV</option><option>Samsung Tizen</option><option>LG webOS</option><option>Roku TV</option><option>Fire TV</option><option>نظام آخر / غير معروف</option></select></label><label>عنوان IP الظاهر على الشاشة<input required value={tvIp} onChange={e => setTvIp(e.target.value)} placeholder="مثال: 192.168.43.120"/></label><label>رمز الاقتران (6 أرقام)<input required inputMode="numeric" maxLength={6} value={tvPin} onChange={e => setTvPin(e.target.value.replace(/\\D/g, "").slice(0,6))} placeholder="أدخل الرمز الظاهر في MY CYBER TV"/></label><div className="notice">سيسجّل الجهاز ويُقترن من نفس النموذج. يجب أن يكون الهاتف والشاشة على شبكة Wi‑Fi نفسها، ولا يلزم إنترنت لإرسال أوامر الشاشة.</div></>}<label>السعر بالجنيه / الساعة<input required type="number" min="0" step="0.01" value={newRate} onChange={e => setNewRate(e.target.value)}/></label><div className="modal-actions"><button type="button" className="secondary-btn" onClick={() => setShowAdd(false)}>إلغاء</button><button className="primary-btn" type="submit" disabled={busy || newType === "PS4"}><Plus size={17}/> {busy ? "جارٍ الحفظ..." : newType === "PS4" ? "أكمل الاقتران من تطبيق Android" : "حفظ الجهاز"}</button></div></form></div>}
    </main>
  );
}

function Stat({icon, label, value, hint, tone}: {icon: React.ReactNode; label: string; value: string; hint: string; tone: string}) {
  return <article className="stat-card"><div className={`stat-icon ${tone}`}>{icon}</div><div className="stat-copy"><span>{label}</span><strong>{value}</strong><small>{hint}</small></div></article>;
}
function Status({status}: {status: DeviceStatus}) {
  return <span className={`status status-${status === "متاح" ? "free" : status === "يعمل الآن" ? "busy" : "repair"}`}><i/>{status}</span>;
}
