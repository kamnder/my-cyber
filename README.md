# MY CYBER

نظام ويب عربي لإدارة وتشغيل محلات البلايستيشن ومراكز الألعاب في مصر.

## التقنيات
- Next.js 15 + React 19 + TypeScript
- Firebase Authentication لتسجيل الدخول بالبريد وكلمة المرور
- Cloud Firestore لبيانات المحلات والأجهزة
- Firebase Storage مهيأ لتخزين ملفات المحلات
- العملة: الجنيه المصري (EGP)
- المنطقة الزمنية: Africa/Cairo

## تشغيل المشروع
يتطلب Node.js 20.9 أو أحدث:

```bash
npm install
npm run dev
```

ثم افتح http://localhost:3000

## إعداد Firebase
1. فعّل Email/Password من Authentication > Sign-in method.
2. أنشئ قاعدة بيانات Cloud Firestore.
3. انشر قواعد `firestore.rules` من تبويب Firestore Rules.
4. أنشئ Storage bucket وانشر `storage.rules` من تبويب Storage Rules.
5. أضف نطاق النشر إلى Authentication > Settings > Authorized domains.

## ملاحظات الأمان
- إعدادات Firebase Web في `src/lib/firebase.ts` هي إعدادات عميل عامة وليست مفاتيح إدارية.
- لا تضع Service Account private key أو Admin SDK credentials في تطبيق المتصفح.
- قواعد Firestore وStorage تقيد الوصول بمالك المحل أو عضو مسجل فيه.
- مشروع Supabase القديم لم يتم حذفه؛ احتفظ به حتى إتمام التحقق من Firebase ونقل البيانات المطلوبة.

## مراحل البناء
- [x] واجهة RTL ولوحة تحكم أولية.
- [x] ربط Firebase Authentication وCloud Firestore لإدارة المحلات والأجهزة.
- [x] إعداد قواعد عزل المحلات في Firestore وStorage.
- [ ] تفعيل واختبار إعدادات Firebase على المشروع المنشور.
- [ ] نقل أي بيانات قديمة من Supabase بعد مراجعتها.
- [ ] محرك الجلسات والتسعير الدقيق بالدقيقة.
- [ ] الفواتير والمدفوعات والمخزون والتقارير.
