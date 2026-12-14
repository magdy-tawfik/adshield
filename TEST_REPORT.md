# تقرير الاختبار

ده اللي اتجرّب فعلاً واللي لسه محتاج جهاز حقيقي. مفيش بند هنا متسجل ✅ من غير دليل.

## اتجرّب ونجح

| البند | إزاي اتأكدنا |
|---|---|
| بناء المشروع من نضيف | `./gradlew assembleDebug` ينجح، APK 23 MB |
| اختبارات الوحدة | 27/27 تنجح: DNS parser/builder (A، AAAA، NXDOMAIN، IPv4/IPv6، TCP framing)، محرّك الفلتر (exact/subdomain/parent/استثناءات/whitelist/URL/cosmetic/تبديل ذرّي)، parser القوائم، وتغطية شبكات إعلانات التطبيقات |
| القوائم المدمجة بتحجب دومينات إعلانات حقيقية | اختبار بيقرا ملفات `assets/lists` الفعلية ويشغّل المحرّك عليها: 14 دومين إعلانات متحجب (doubleclick، applovin، vungle، ironsrc، pangle، mintegral، chartboost، inmobi، unity، an.facebook) و7 مواقع عادية مسموحة (wikipedia، github، google، whatsapp، graph.facebook، play.googleapis) |
| الاستثناءات المقيّدة مش بتوقف الحجب | اختبار مخصص: `@@||doubleclick.net/ddm/$image,domain=...` مبقاش بيسمح بالدومين كله |
| الحجب وقت التشغيل على أندرويد حقيقي | على emulator Android 14: الـ VPN اشتغل (`OK (1 test)`)، واستعلامات من `adb shell ping` (من بره التطبيق، من خلال resolver النظام) رجّعت `127.0.0.1` لـ doubleclick.net، googleads.g.doubleclick.net، ads.vungle.com، api.applovin.com، sdk.ironsrc.com، api.pangle.io، unityads.unity3d.com — ورجّعت عنوان حقيقي لـ wikipedia.org (208.80.154.224) و example.com (172.66.147.243) |
| نسخة الـ release موقّعة | `apksigner verify` بيأكد التوقيع (CN=AdShield)، `aapt2` بيأكد package/versionCode/minSdk 24/targetSdk 35 |
| CI | `ci.yml` (اختبارات + lint + debug build) و `release.yml` (release موقّع على tag) و `emulator.yml` كلهم نجحوا على `main` |
| الواجهة RTL بالعربي | لقطات من التطبيق شغال على جهاز لغته ar-EG |
| الحجب في المتصفح الداخلي | صفحة حقيقية اتفتحت في المتصفح الداخلي وطلباتها عدّت على نفس المحرّك (اللقطة `07-browser`) |

## محتاج جهاز حقيقي أو وقت أطول

| البند | الحالة |
|---|---|
| استمرار الحماية 6 ساعات مع الشاشة مقفولة | ❌ مش متجرّب — محتاج جهاز حقيقي مش موصول بالشاحن |
| البطارية أقل من 2%/ساعة | ❌ مش متجرّب — محتاج Battery Historian على جهاز حقيقي |
| إعادة التشغيل بترجّع الحماية | ❌ مش متجرّب على جهاز حقيقي (الكود موجود: `BootReceiver` + `startOnBoot`) |
| تبديل Wi-Fi ↔ بيانات | ❌ مش متجرّب على جهاز حقيقي (الكود موجود: `NetworkCallback` + `setUnderlyingNetworks`) |
| تشغيل VPN تاني → `onRevoke` | ❌ مش متجرّب |
| TCP/53 | ⚠️ الـ codec متغطي باختبارات وحدة، لكن مسار الـ handshake الحقيقي مش متجرّب على جهاز |
| ذاكرة المحرّك أقل من 40 MB و lookup أقل من 50µs | ⚠️ التصميم بيحققه (hashes مش كائنات، bloom قبل البحث)، لكن مفيش benchmark مسجّل على جهاز |
| إصدارات أندرويد 7 و10 و15 | ⚠️ متجرّب على 14 بس |
| تطبيق مستثنى في split tunneling مبيظهرش في السجل | ❌ مش متجرّب (الكود موجود) |

## ملاحظات

- على المحاكي، عنوان `0.0.0.0` بيظهر كـ `127.0.0.1` لأن resolver أندرويد بيحوّل العنوان الصفري للـ loopback. المعنى واحد: الدومين مالوش عنوان routable.
- الحجب مش بيتحقق منه بأي شكل من أشكال الاعتراض أو التحقق من الشهادات، ومفيش أي حاجة من النوع ده في الكود.
