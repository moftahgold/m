# إسناد وحقوق صوتيات الأذان — Adhan Audio Attribution

يوضّح هذا المستند مصادر وتراخيص الملفات الصوتية المستخدمة في تطبيق **زاد المسلم** (`ly.zadalmuslim.app`).
الرجاء استبدال القيم المؤقتة ببيانات التسجيل الفعلية عند وضع الملفات المدمجة داخل `app/src/main/res/raw/`.

## 1. الملفات الصوتية المدمجة داخل `app/src/main/res/raw/`

| المعرّف الثابت | المسار الفعلي | الاستخدام | اسم التسجيل | المصدر | الرخصة | الرابط |
| --- | --- | --- | --- | --- | --- | --- |
| `bundled_regular` | `app/src/main/res/raw/adhan_regular.mp3` (1.4 MB، 87 ثانية) | جميع الصلوات (عدا الفجر) | The Adhan — Aaqib Azeez | Wikimedia Commons (عمل أصلي لـ `Atcovi`) | **CC0 1.0 Universal** (بدون اشتراط نسبة) | `https://commons.wikimedia.org/wiki/File:The_Adhan_-_Muslim_Call_to_Prayer_-_Aaqib_Azeez.mp3` |
| `bundled_fajr` | `app/src/main/res/raw/adhan_fajr.ogg` (2.1 MB، 217 ثانية) | صلاة الفجر فقط (`FAJR_ONLY`) | Doha, Qatar Fajr Adhan (2013–2014) | Internet Archive (`adhan.recordings.from.doha.qatar`) | **Public Domain Mark 1.0** (وسم الرافع) | `https://archive.org/details/adhan.recordings.from.doha.qatar` |
| `adhan_default` | *(توافق خلفي اختياري)* | توافق خلفي للإصدارات السابقة | — | — | — | — |

بصمات التحقق (`SHA-256`):
- `adhan_regular.mp3`: `0faa59e2028bbb2f60a670b53ec89ffcf628f3c195b43fb41d9bdbc99000c1b3`
- `adhan_fajr.ogg`: `c15503f2ba548806fff71e5d19bb9751f543b80294d419a557f74a1cc2cd36fe`

> **ملاحظة:** لا يتم تخزين أرقام الموارد (`R.raw.*`) في تفضيلات المستخدم أبداً؛ يُخزّن المعرّف الثابت فقط ويُحوَّل وقت التشغيل. إذا غابت الملفات المدمجة يعمل التطبيق بأمان ويتراجع تلقائياً إلى نغمة منبه الهاتف (`system_alarm`).

## 2. الأصوات الاختيارية عبر `adhan_manifest.json`

جميع الروابط التالية تُحمّل يدوياً فقط عند طلب المستخدم عبر HTTPS مع التحقق من الحجم وبصمة `SHA-256`:

- **adhan.notifications** (Internet Archive — Public Domain Mark 1.0 حسب وسم الرافع):
  `https://archive.org/details/adhan.notifications`
  (ناصر القطامي، أحمد العمادي، ماجد الهمداني، مختار حاج سليمان، مشاري العفاسي [للفجر فقط])
- **azaan-of-world-mosques-english** (Internet Archive — Public Domain Mark 1.0 حسب وسم الرافع):
  `https://archive.org/details/azaan-of-world-mosques-english`
  (الحرم المكي، المسجد النبوي، عبد الباسط، المسجد الأقصى)

> تنبيه قانوني: وسم *Public Domain Mark 1.0* على Internet Archive يضعه رافع المجموعة، ولا يشكّل ترخيصاً كتابياً رسمياً من الجهات الإذاعية أو المساجد الأصلية. يُنصح بالتحقق أو استبدال التسجيلات بملفات ذات رخصة صريحة موثّقة قبل النشر التجاري.
