"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { collection, doc, getDoc, serverTimestamp, setDoc, updateDoc } from "firebase/firestore";
import type { Firestore } from "firebase/firestore";
import { CupSoda, Minus, Plus, ShoppingCart, Trash2, Pencil, Receipt, Coffee } from "lucide-react";
import type { SessionRecord } from "@/lib/operations";
import { formatEgp } from "@/lib/operations";

type Drink = { id: string; name: string; pricePiasters: number; active?: boolean; createdAt?: number };
type Props = { db: Firestore; shopId: string; userId: string; sessions: SessionRecord[]; onSaleSaved?: () => void };

export default function DrinksPanel({ db, shopId, userId, sessions, onSaleSaved }: Props) {
  const [drinks, setDrinks] = useState<Drink[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [showAdd, setShowAdd] = useState(false);
  const [name, setName] = useState("");
  const [price, setPrice] = useState("10");
  const [selectedId, setSelectedId] = useState("");
  const [quantity, setQuantity] = useState(1);
  const [sessionId, setSessionId] = useState("");
  const [message, setMessage] = useState("");

  const shopRef = useMemo(() => doc(db, "shops", shopId), [db, shopId]);
  const activeSessions = useMemo(() => sessions.filter(session => session.status === "active"), [sessions]);
  const selected = drinks.find(drink => drink.id === selectedId);
  const total = selected ? selected.pricePiasters * quantity : 0;

  const loadDrinks = useCallback(async () => {
    setLoading(true);
    try {
      const snapshot = await getDoc(shopRef);
      const savedMenu = snapshot.exists() ? snapshot.data().drinksMenu : [];
      const menu = Array.isArray(savedMenu) ? savedMenu as Drink[] : [];
      setDrinks(menu.filter(item => item.active !== false).sort((a, b) => a.name.localeCompare(b.name, "ar")));
    } catch (error) {
      setMessage("تعذر تحميل قائمة المشروبات: " + (error instanceof Error ? error.message : "خطأ"));
    } finally { setLoading(false); }
  }, [shopRef]);

  useEffect(() => { void loadDrinks(); }, [loadDrinks]);

  async function saveDrink(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const cleanName = name.trim();
    const amount = Math.round(Number(price) * 100);
    if (!cleanName || !Number.isSafeInteger(amount) || amount <= 0) {
      setMessage("أدخل اسم المشروب وسعراً صحيحاً أكبر من صفر."); return;
    }
    setBusy(true); setMessage("");
    try {
      const snapshot = await getDoc(shopRef);
      if (!snapshot.exists()) throw new Error("بيانات المحل غير موجودة.");
      const currentMenu = Array.isArray(snapshot.data().drinksMenu) ? snapshot.data().drinksMenu as Drink[] : [];
      const created: Drink = { id: doc(collection(db, "shops", shopId, "transactions")).id, name: cleanName, pricePiasters: amount, active: true, createdAt: Date.now() };
      const write = updateDoc(shopRef, { drinksMenu: [...currentMenu, created] });
      if (navigator.onLine) await write; else void write.catch(error => setMessage("تعذرت مزامنة قائمة المشروبات: " + (error instanceof Error ? error.message : "خطأ")));
      setDrinks(current => [...current, created].sort((a, b) => a.name.localeCompare(b.name, "ar")));
      setName(""); setPrice("10"); setShowAdd(false);
      setMessage(navigator.onLine ? "تمت إضافة المشروب وسعره إلى القائمة." : "تمت إضافة المشروب محلياً، وسيُزامن عند عودة الإنترنت.");
    } catch (error) { setMessage("تعذرت إضافة المشروب: " + (error instanceof Error ? error.message : "خطأ")); }
    finally { setBusy(false); }
  }

  async function changePrice(drink: Drink) {
    const value = window.prompt("أدخل السعر الجديد بالجنيه:", (drink.pricePiasters / 100).toFixed(2));
    if (value === null) return;
    const amount = Math.round(Number(value) * 100);
    if (!Number.isSafeInteger(amount) || amount <= 0) { setMessage("السعر غير صحيح."); return; }
    setBusy(true);
    try {
      const snapshot = await getDoc(shopRef);
      if (!snapshot.exists()) throw new Error("بيانات المحل غير موجودة.");
      const currentMenu = Array.isArray(snapshot.data().drinksMenu) ? snapshot.data().drinksMenu as Drink[] : [];
      const updatedMenu = currentMenu.map(item => item.id === drink.id ? { ...item, pricePiasters: amount } : item);
      await updateDoc(shopRef, { drinksMenu: updatedMenu });
      setDrinks(updatedMenu.filter(item => item.active !== false));
      setMessage("تم تحديث سعر المشروب.");
    } catch (error) { setMessage("تعذر تحديث السعر: " + (error instanceof Error ? error.message : "خطأ")); }
    finally { setBusy(false); }
  }

  async function removeDrink(drink: Drink) {
    if (!window.confirm(`حذف ${drink.name} من قائمة المشروبات؟`)) return;
    setBusy(true);
    try {
      const snapshot = await getDoc(shopRef);
      if (!snapshot.exists()) throw new Error("بيانات المحل غير موجودة.");
      const currentMenu = Array.isArray(snapshot.data().drinksMenu) ? snapshot.data().drinksMenu as Drink[] : [];
      const updatedMenu = currentMenu.filter(item => item.id !== drink.id);
      await updateDoc(shopRef, { drinksMenu: updatedMenu });
      setDrinks(updatedMenu);
      if (selectedId === drink.id) setSelectedId("");
      setMessage("تم حذف المشروب من القائمة. الطلبات السابقة تبقى في السجل.");
    } catch (error) { setMessage("تعذر حذف المشروب: " + (error instanceof Error ? error.message : "خطأ")); }
    finally { setBusy(false); }
  }

  async function placeOrder(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selected || !Number.isInteger(quantity) || quantity < 1 || quantity > 99) {
      setMessage("اختر مشروباً وحدد كمية من 1 إلى 99."); return;
    }
    const linkedSession = activeSessions.find(session => session.id === sessionId);
    setBusy(true); setMessage("");
    try {
      const occurredAt = Date.now();
      const orderTotal = selected.pricePiasters * quantity;
      const orderRef = doc(collection(db, "shops", shopId, "transactions"));
      const write = setDoc(orderRef, {
        shopId, kind: "drink_sale", amountPiasters: orderTotal,
        itemName: selected.name, quantity, unitPricePiasters: selected.pricePiasters,
        sessionId: linkedSession?.id ?? null,
        note: `مشروبات: ${selected.name} × ${quantity}${linkedSession ? ` — ${linkedSession.deviceName}` : ""}`,
        occurredAt, createdBy: userId, createdAt: serverTimestamp()
      });
      if (navigator.onLine) await write;
      else void write.catch(error => setMessage("تعذرت مزامنة الطلب: " + (error instanceof Error ? error.message : "خطأ")));
      setMessage(`${navigator.onLine ? "تم تسجيل الطلب" : "تم حفظ الطلب محلياً وسيُزامن لاحقاً"}: ${selected.name} × ${quantity} — ${formatEgp(orderTotal)}${linkedSession ? ` وربطه بجلسة ${linkedSession.deviceName}` : ""}.`);
      setQuantity(1); setSelectedId(""); setSessionId("");
      if (onSaleSaved) await onSaleSaved().catch(() => undefined);
    } catch (error) { setMessage("تعذر تسجيل الطلب: " + (error instanceof Error ? error.message : "خطأ")); }
    finally { setBusy(false); }
  }

  return <section className="panel drinks-panel" id="drinks">
    <div className="panel-heading">
      <div><h2><CupSoda size={19}/> المشروبات والطلبات</h2><p>قائمة الأسعار وبيع المشروبات وتسجيلها ضمن إيرادات المحل</p></div>
      <button className="primary-btn" type="button" onClick={() => setShowAdd(value => !value)}><Plus size={17}/> إضافة مشروب</button>
    </div>
    {message && <div className="notice drinks-notice" role="status">{message}<button type="button" onClick={() => setMessage("")}>إغلاق</button></div>}
    {showAdd && <form className="drink-add-form" onSubmit={saveDrink}>
      <label>اسم المشروب<input required maxLength={60} value={name} onChange={event => setName(event.target.value)} placeholder="مثال: مياه، شاي، قهوة، عصير"/></label>
      <label>السعر بالجنيه<input required type="number" min="0.01" step="0.01" value={price} onChange={event => setPrice(event.target.value)}/></label>
      <button className="primary-btn" disabled={busy}><Plus size={16}/> حفظ المشروب</button>
    </form>}
    <div className="drinks-layout">
      <div className="drinks-menu">
        <div className="drinks-subheading"><Coffee size={17}/> قائمة المشروبات <span>{drinks.length} صنف</span></div>
        {loading ? <div className="empty-state">جارٍ تحميل القائمة...</div> : drinks.length === 0 ? <div className="empty-state">لا توجد مشروبات بعد. اضغط «إضافة مشروب» لإنشاء القائمة.</div> :
          <div className="drink-cards">{drinks.map(drink => <article className={selectedId === drink.id ? "drink-card drink-card-selected" : "drink-card"} key={drink.id}>
            <button type="button" className="drink-pick" onClick={() => setSelectedId(drink.id)} disabled={busy}>
              <span className="drink-symbol"><CupSoda size={22}/></span><b>{drink.name}</b><strong>{formatEgp(drink.pricePiasters)}</strong>
            </button>
            <div className="drink-manage"><button type="button" disabled={busy} onClick={() => void changePrice(drink)} aria-label={`تعديل سعر ${drink.name}`}><Pencil size={14}/> تعديل السعر</button><button type="button" disabled={busy} onClick={() => void removeDrink(drink)} aria-label={`حذف ${drink.name}`}><Trash2 size={14}/></button></div>
          </article>)}</div>}
      </div>
      <form className="drink-order-card" onSubmit={placeOrder}>
        <h3><ShoppingCart size={18}/> تسجيل طلب مشروب</h3>
        <label>المشروب<select required value={selectedId} onChange={event => setSelectedId(event.target.value)}><option value="">اختر من القائمة</option>{drinks.map(drink => <option key={drink.id} value={drink.id}>{drink.name} — {formatEgp(drink.pricePiasters)}</option>)}</select></label>
        <label>الكمية</label>
        <div className="quantity-control"><button type="button" disabled={quantity <= 1} onClick={() => setQuantity(value => Math.max(1, value - 1))}><Minus size={17}/></button><strong>{quantity}</strong><button type="button" disabled={quantity >= 99} onClick={() => setQuantity(value => Math.min(99, value + 1))}><Plus size={17}/></button></div>
        <label>ربط الطلب بجلسة (اختياري)<select value={sessionId} onChange={event => setSessionId(event.target.value)}><option value="">بيع مباشر — بدون جلسة</option>{activeSessions.map(session => <option key={session.id} value={session.id}>{session.deviceName}</option>)}</select></label>
        <div className="drink-order-total"><span>الإجمالي</span><strong>{formatEgp(total)}</strong></div>
        <button className="primary-btn drink-submit" disabled={busy || !selected}>{busy ? "جارٍ تسجيل الطلب..." : <><Receipt size={17}/> تأكيد الطلب وتسجيل الإيراد</>}</button>
      </form>
    </div>
  </section>;
}
