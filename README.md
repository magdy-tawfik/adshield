# AdShield — حاجب إعلانات أندرويد

تطبيق أندرويد أصلي (Kotlin + Jetpack Compose) بيحجب الإعلانات وأدوات التتبع على مستوى الجهاز كله، جوه التطبيقات وفي أي متصفح، من غير root ومن غير أي سيرفر.

كل حاجة محلية: مفيش حساب، مفيش analytics، مفيش crash SDK، مفيش ترافيك بيعدّي على سيرفر تابع للتطبيق.

## إزاي بيشتغل

1. **VPN محلي كـ DNS sinkhole.** التطبيق بيشغّل `VpnService` بياخد عنوانين DNS وهميين (`10.111.222.2` و `fd00:111:222::2`) ويوجّه لهم بس (`/32` و `/128`)، مش كل الترافيك. أي استعلام DNS للعناوين دي بيوصل للتطبيق.
2. **فلتر محلي.** لو الدومين (أو أي دومين أب ليه) موجود في القوائم، التطبيق بيرد بنفسه: `A → 0.0.0.0`، `AAAA → ::`، وأي نوع تاني → NXDOMAIN. الإعلان مبيتحمّلش أصلاً، لأن اسمه مبيتحلّش.
3. **الاستعلامات المسموحة** بتتمرّر لخادم DNS مشفّر (DNS over HTTPS) وردّه بيترجع للجهاز.

الحجب على مستوى DNS معناه إنه بيمسك شبكات إعلانات التطبيقات (AdMob، Unity Ads، ironSource، AppLovin، Vungle، Mintegral، Pangle، Chartboost، InMobi، Meta Audience Network، Huawei Ads، وغيرها) وأدوات التتبع (Google Analytics، AppsFlyer، Adjust، Kochava، Mixpanel، Segment، Amplitude، Hotjar، Crashlytics…) قبل ما التطبيق يتصل بها.

## التشفير — وإيه اللي مش مشفّر

**اللي صح:**

- كل استعلامات DNS بتخرج مشفّرة عبر HTTPS (DoH) لـ Cloudflare، و Google كخطة بديلة مشفّرة برضه. مفيش رجوع تلقائي لـ DNS عادي: الـ DNS العادي مش بيشتغل غير لو المستخدم نفسه فتح الخيار ده، ومكتوب جنبه تحذير.
- الإعدادات متخزنة مشفّرة (AES-256-GCM) بمفتاح جوه Android Keystore، ومفيش ملف إعدادات مقروء على القرص.
- قاعدة بيانات الإحصائيات مشفّرة بـ SQLCipher، ومفتاحها عشوائي لكل تركيب ومتخزن ملفوف بمفتاح الـ Keystore.
- مفيش أي حاجة بتتبعت لأي جهة: لا تحليلات، لا تقارير أخطاء، لا إعلانات، لا حساب.

**اللي مش صح، ومهم يتقال بصراحة:** التطبيق **مش** VPN للترافيك، ومش بيعمل بروكسي، ومش بيشفّر اتصالات الإنترنت العامة. هو بيفلتر DNS بس. يعني أسماء الدومينات اللي بتتطلب بتتحل عند التطبيق، لكن المحتوى نفسه بيمشي زي ما هو على الشبكة. اللي بيدخل ويطلع من التطبيق: استعلامات DNS المشفّرة، وتحميل القوائم من مصادرها العامة.

## القوائم

**إعلانات**

| القائمة | النوع |
|---|---|
| AdGuard DNS filter | دومينات + استثناءات |
| StevenBlack hosts | hosts |
| EasyList | شبكة |
| AdGuard mobile ad servers | إعلانات التطبيقات |
| قائمة AdShield لشبكات إعلانات التطبيقات | مدمجة: AdMob وUnity وironSource وAppLovin وVungle/Liftoff وMintegral وPangle وChartboost وInMobi وMeta AN وMoPub وSmaato وStart.io وFyber وTapjoy وAdColony وAmazon Ads وHuawei Ads وOgury وAppnext وAarki وMoloco وCriteo وPubMatic وYandex وTaboola/Outbrain |

**أدوات التتبع** (منفصلة في الشاشة، وبتشتغل لكل التطبيقات مش للصفحات بس)

| القائمة | النوع |
|---|---|
| EasyPrivacy | شبكة تتبع |
| Peter Lowe's blocklist | hosts |
| ShadowWhisperer Tracking List | تحليلات ومقاييس وتحديد موقع |

**نوافذ منبثقة وإزعاجات** (منفصلة، وبتشتغل لكل التطبيقات)

| القائمة | الدومينات اللي بتتحجب فعلاً |
|---|---|
| AdGuard DNS Popup Hosts | 1,004 دومين |
| Fanboy's Annoyance | 991 دومين |
| AdGuard Annoyances | 1,115 دومين (بتتنزّل عند أول تشغيل) |

حوالي 3,000 دومين بيغطي شبكات النوافذ المنبثقة (popcash، propellerclick، adfractal، popmyads، hilltopads، mgid، runative) وموفّري إشعارات الدفع (notix، sendpulse). الأرقام دي من التطبيق نفسه، مش عدد سطور: قائمة Fanboy's أصلها 51 ألف سطر وطلع منها 991 دومين بس، لأن الباقي قواعد تجميلية مش بتنفع على مستوى DNS.

قوائم الإزعاجات ممنوع تفك حجب دومين قافله قائمة إعلانات أو تتبع: استثناءاتها بتتقرا وتترمي، لأنها موجودة أصلاً عشان تحمي قواعدها التجميلية اللي إحنا مش بنشغّلها.

**قوائم أكبر** (اختيارية، بتتنزّل لما تتفتح)

| القائمة | الحجم |
|---|---|
| HaGeZi Multi PRO++ | 248 ألف دومين، شغالة افتراضياً |
| oisd big | 214 ألف دومين، شغالة افتراضياً |
| 1Hosts Xtra | 1.1 مليون دومين، مقفولة افتراضياً (عدوانية) |

**محتوى البالغين** (مفتاح لوحده)

| القائمة | الحجم |
|---|---|
| HaGeZi NSFW | 106 ألف دومين، شغالة افتراضياً |

القوائم الأساسية مدمجة في الـ APK فالحجب بيشتغل من غير إنترنت من أول تشغيل. التحديث بينزّل نسخة جديدة لملف مؤقت، يتأكد إنها بتتقرا، وبعدين يستبدلها بـ rename ويبني snapshot جديد ويبدّله مرة واحدة على الـ engine — الحجب مبيتوقفش ولا لحظة.

الـ parser بيقبل hosts و `||domain^` و `*.domain`، والمطابقة بتطلع في الدومين نفسه وكل أب ليه (`a.b.tracker.com` → `b.tracker.com` → `tracker.com`)، فالدومينات العشوائية تحت دومين معروف بتتحجب برضه.

## الأرقام

مقاسة على جهاز التطوير (اختبارات وحدة على JVM، و`adb` على emulator API 34):

| القياس | الرقم |
|---|---|
| بناء فهرس مليون دومين | 460 ms، 17.6 MB heap |
| زمن البحث عن دومين | 0.47 µs |
| القوائم المدمجة | 7 قوائم، 12.9 MB نص، 412,719 دومين، 484 ms |

## البناء

```bash
./gradlew assembleDebug        # APK للتجربة
./gradlew testDebugUnitTest    # الاختبارات
./gradlew assembleRelease      # نسخة موقّعة (محتاجة متغيرات التوقيع)
```

التوقيع بيقرا من متغيرات بيئة، ومفيش أي مفتاح في الريبو:

```
ADSHIELD_KEYSTORE=/path/to/key.p12
ADSHIELD_KEYSTORE_PASSWORD=...
ADSHIELD_KEY_ALIAS=adshield
ADSHIELD_KEY_PASSWORD=...
```

## التوزيع

**مفيش Google Play.** سياسة Device and Network Abuse في Play بتمنع التطبيقات اللي بتحجب إعلانات تطبيقات تانية. التوزيع APK من GitHub Releases، وملف SHA-256 جنبه للتحقق.

## البنية

```
app/src/main/java/com/magdytawfik/adshield/
├── vpn/        VpnService، DNS codec (IPv4/IPv6، UDP/TCP)، upstream resolver (DoH)، notifications
├── filter/     DomainSet (hashes + bloom + مطابقة الأب)، FilterEngine، snapshots
├── lists/      مصادر القوائم، parser، repository، worker
├── data/       Settings (DataStore مشفّر)، Stats (Room + SQLCipher)، crypto (Keystore)
├── ui/         شاشات Compose، theme، components
└── di/         Hilt modules و entry point
```

## الحدود الحقيقية للحماية

- الحجب على مستوى DNS مش بيشيل الإعلانات اللي بتتقدم من نفس دومين الموقع (first-party).
- التطبيقات اللي بتستخدم خادم DNS خاص بيها (DoH/DoT جوه التطبيق) بتتجاوز الحجب.
- التطبيق اللي بيجيب إعلاناته من سيرفره هو مش هيتأثر.
- التطبيق بيفلتر DNS بس: مش بيعمل بروكسي ولا بيشفّر الترافيك العام.
- مفيش اعتراض لاتصالات مشفّرة، ومفيش تثبيت شهادات (pinning) لخوادم DoH — التحقق بيحصل بشهادة TLS العادية للنظام، لأن تثبيت شهادة معيّنة بيوقف حلّ الأسماء تماماً لحظة ما الشهادة تتجدد.

## التراخيص

- الكود: GPL-3.0 (انظر `LICENSE`).
- القوائم: AdGuard (GPL-3.0)، EasyList/EasyPrivacy (CC BY-SA 3.0)، StevenBlack (MIT)، HaGeZi (GPL-3.0)، Peter Lowe's، ShadowWhisperer.
- الخط: IBM Plex Sans Arabic (SIL OFL 1.1).

## Third-party code

- WireGuard tunnel library (`com.wireguard.android:tunnel`), Apache-2.0, vendored as a file
  dependency in `app/libs` with its licence and provenance recorded there. It bundles wireguard-go,
  which is MIT.
