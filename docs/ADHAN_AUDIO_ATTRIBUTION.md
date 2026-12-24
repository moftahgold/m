# إسناد وحقوق صوتيات الأذان — Adhan Audio Attribution

يوضّح هذا المستند مصادر وتراخيص الملفات الصوتية المستخدمة في تطبيق **زاد المسلم** (`ly.zadalmuslim.app`).
الرجاء استبدال القيم `TODO` ببيانات التسجيل الفعلية عند وضع الملفات المدمجة الإضافية داخل `app/src/main/res/raw/`.

## 1. الملفات الصوتية المدمجة داخل `app/src/main/res/raw/`

| المعرّف الثابت | المسار الفعلي | الاستخدام | اسم التسجيل | المصدر | الرخصة | الرابط | الحجم / المدة | SHA-256 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `bundled_regular` | `app/src/main/res/raw/adhan_regular.mp3` | جميع الصلوات (`ALL`) | The Adhan — Aaqib Azeez | Wikimedia Commons (`Atcovi`) | **CC0 1.0 Universal** (بدون اشتراط نسبة) | `https://commons.wikimedia.org/wiki/File:The_Adhan_-_Muslim_Call_to_Prayer_-_Aaqib_Azeez.mp3` | 1.4 MB / 87s | `0faa59e2028bbb2f60a670b53ec89ffcf628f3c195b43fb41d9bdbc99000c1b3` |
| `bundled_fajr` | `app/src/main/res/raw/adhan_fajr.ogg` | صلاة الفجر فقط (`FAJR_ONLY`) | Doha, Qatar Fajr Adhan (2013–2014) | Internet Archive (`adhan.recordings.from.doha.qatar`) | **Public Domain Mark 1.0** (وسم الرافع) | `https://archive.org/details/adhan.recordings.from.doha.qatar` | 2.1 MB / 217s | `c15503f2ba548806fff71e5d19bb9751f543b80294d419a557f74a1cc2cd36fe` |
| `bundled_makkah` | `app/src/main/res/raw/adhan_makkah.*` | جميع الصلوات (`ALL`) — *يُخفى تلقائياً حتى يتوفر الملف* | TODO | TODO | TODO | TODO | TODO | TODO |
| `bundled_madinah` | `app/src/main/res/raw/adhan_madinah.*` | جميع الصلوات (`ALL`) — *يُخفى تلقائياً حتى يتوفر الملف* | TODO | TODO | TODO | TODO | TODO | TODO |
| `bundled_alaqsa` | `app/src/main/res/raw/adhan_alaqsa.*` | جميع الصلوات (`ALL`) — *يُخفى تلقائياً حتى يتوفر الملف* | TODO | TODO | TODO | TODO | TODO | TODO |
| `adhan_default` | *(توافق خلفي اختياري)* | توافق خلفي للإصدارات السابقة | — | — | — | — | — | — |

> **ملاحظة:** لا يتم تخزين أرقام الموارد (`R.raw.*`) في تفضيلات المستخدم أبداً؛ يُخزّن المعرّف الثابت فقط ويُحوَّل وقت التشغيل عبر `rawResName` من `adhan_manifest.json`. إذا غاب ملف مدمج يُخفى تلقائياً من قائمة الاختيار، وإذا غابت كل الملفات المدمجة يعمل التطبيق بأمان ويتراجع تلقائياً إلى نغمة منبه الهاتف (`system_alarm`).
> **حجم الصوتيات المدمجة الحالي:** 3.5 MB (`3,633,993` بايت — دون الحاجة لإعادة ترميز). يُحفظ `@raw/adhan_*` من تقليص الموارد في Release عبر `app/src/main/res/raw/keep.xml`.

## 2. الأصوات الاختيارية عبر `adhan_manifest.json`

جميع الروابط التالية اختيارية وتُحمّل يدوياً فقط عند طلب المستخدم (وموافقته في حوار التأكيد) عبر HTTPS مع التحقق من الحجم وبصمة `SHA-256`:

- **adhan.notifications** (Internet Archive — Public Domain Mark 1.0 حسب وسم الرافع):
  `https://archive.org/details/adhan.notifications`
  (ناصر القطامي، أحمد العمادي، ماجد الهمداني، مختار حاج سليمان، مشاري العفاسي [للفجر فقط])
- **azaan-of-world-mosques-english** (Internet Archive — Public Domain Mark 1.0 حسب وسم الرافع):
  `https://archive.org/details/azaan-of-world-mosques-english`
  (عبد الباسط عبد الصمد)

> تم نقل معرّفات `makkah` و`madinah` و`alaqsa` الاختيارية السابقة إلى المعرّفات المدمجة (`bundled_makkah` و`bundled_madinah` و`bundled_alaqsa`) مع ترحيل تلقائي وحذف الملفات المحمّلة القديمة لتوفير المساحة.

> تنبيه قانوني: وسم *Public Domain Mark 1.0* على Internet Archive يضعه رافع المجموعة، ولا يشكّل ترخيصاً كتابياً رسمياً من الجهات الإذاعية أو المساجد الأصلية. يُنصح بالتحقق أو استبدال التسجيلات بملفات ذات رخصة صريحة موثّقة قبل النشر التجاري.
