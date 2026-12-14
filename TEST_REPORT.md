# تقرير الاختبار

ده اللي اتجرّب فعلاً واللي لسه محتاج جهاز حقيقي. مفيش بند هنا متسجل ✅ من غير دليل.

## اتجرّب ونجح

| البند | إزاي اتأكدنا |
|---|---|
| بناء المشروع من نضيف | `./gradlew assembleDebug` ينجح، و`testDebugUnitTest` 36/36 |
| اختبارات الوحدة | DNS parser/builder (A، AAAA، NXDOMAIN، IPv4/IPv6، TCP framing)، محرّك الفلتر (exact/subdomain/parent/استثناءات/whitelist/تبديل ذرّي)، parser القوائم، تغطية شبكات إعلانات التطبيقات، قوائم التتبع، قائمة البالغين |
| القوائم المدمجة بتحجب دومينات إعلانات حقيقية | اختبار بيقرا ملفات `assets/lists` الفعلية ويشغّل المحرّك عليها: دومينات إعلانات متحجب (doubleclick، applovin، vungle، ironsrc، pangle، mintegral، chartboost، inmobi، unity، an.facebook، ads.huawei.com) ومواقع عادية مسموحة (wikipedia، github، google، whatsapp، graph.facebook، play.googleapis) |
| قوائم التتبع بتحجب أدوات تتبع حقيقية | EasyPrivacy + Peter Lowe's + ShadowWhisperer: 14 دومين تتبع متحجب (google-analytics.com و subdomains، scorecardresearch، hotjar، mixpanel، segment.io، amplitude، branch.io، appsflyer، adjust، kochava، newrelic، crashlytics) و11 موقع عادي مسموح. المجموع 166,797 دومين |
| قائمة البالغين | HaGeZi NSFW (106,735 دومين): بتحجب pornhub/xvideos/xnxx/redtube/youporn/xhamster/onlyfans/chaturbate/stripchat/livejasmin، وبتسيب google/youtube/wikipedia/github/whatsapp/instagram/tiktok/netflix/amazon/reddit |
| مطابقة الدومين الأب | دومين في القائمة بيحجب كل subdomain تحته: `google-analytics.com` بتحجب `ssl.` و `a.b.c.` منها |
| الاستثناءات المقيّدة مش بتوقف الحجب | اختبار: `@@||doubleclick.net/ddm/$image,domain=...` و`@@||doubleclick.net^$third-party` مش بيسمحوا بالدومين، و`||host^$third-party` بتحجب الهوست |
| قوائم الإزعاجات مش بتفتح دومين مقفول | اختبار: قائمة إزعاجات فيها `@@||doubleclick.net^` و`@@||ikea-ads.example^` مش بتضيف استثناءات عالمية، والحجب من قائمة الإعلانات باقي شغال |
| قوائم النوافذ المنبثقة | اختبار على الملفات المدمجة: بتحجب popcash.net، propellerclick.com، adfractal.com، popmyads.com، hilltopads.net، mgid.com، runative-syndicate.com، notix.io، sendpulse.com، وبتسيب google/youtube/wikipedia/github/whatsapp/netflix/amazon/reddit. 1,995 دومين من القائمتين المدمجتين (1,004 + 991) |
| بناء فهرس مليون دومين | `EngineBenchmarkTest`: 460 ms للبناء، 17.6 MB heap، بحث 0.47 µs، 100,000 إصابة من 200,000 استعلام |
| القوائم المدمجة كلها | 7 قوائم، 12.9 MB نص، 412,719 دومين، 484 ms |
| الحجب وقت التشغيل على أندرويد حقيقي | على emulator Android 14: الـ VPN اشتغل (`OK (1 test)`)، واستعلامات من `adb shell ping` (من بره التطبيق، من خلال resolver النظام) رجّعت `127.0.0.1` لـ doubleclick.net، googleads.g.doubleclick.net، ads.vungle.com، api.applovin.com، sdk.ironsrc.com، api.pangle.io، unityads.unity3d.com — ورجّعت عنوان حقيقي لـ wikipedia.org (208.80.154.224) و example.com (172.66.147.243) |
| نسخة الـ release موقّعة | `apksigner verify` بيأكد التوقيع (CN=AdShield)، `aapt2` بيأكد package/versionCode/minSdk 24/targetSdk 35 |
| CI | `ci.yml` (اختبارات + lint + debug build) و`release.yml` (release موقّع على tag) و`emulator.yml` كلهم نجحوا |
| الواجهة RTL بالعربي | لقطات من التطبيق شغال على جهاز لغته ar-EG |
| التشفير على القرص | قاعدة الإحصائيات SQLCipher بمفتاح من الـ Keystore، والإعدادات AES-256-GCM في بلوك واحد؛ مفيش ملف إعدادات نصّي |

## محتاج جهاز حقيقي أو وقت أطول

| البند | الحالة |
|---|---|
| استمرار الحماية 6 ساعات مع الشاشة مقفولة | ❌ مش متجرّب — محتاج جهاز حقيقي مش موصول بالشاحن |
| البطارية أقل من 2%/ساعة | ❌ مش متجرّب — محتاج Battery Historian على جهاز حقيقي |
| إعادة التشغيل بترجّع الحماية | ❌ مش متجرّب على جهاز حقيقي (الكود موجود: `BootReceiver` + `startOnBoot`) |
| تبديل Wi-Fi ↔ بيانات | ❌ مش متجرّب على جهاز حقيقي (الكود موجود: `NetworkCallback` + `setUnderlyingNetworks`) |
| تشغيل VPN تاني → `onRevoke` | ❌ مش متجرّب |
| TCP/53 | ⚠️ الـ codec متغطي باختبارات وحدة، لكن مسار الـ handshake الحقيقي مش متجرّب على جهاز |
| إصدارات أندرويد 7 و10 و15 | ⚠️ متجرّب على 14 بس |
| تطبيق مستثنى في split tunneling مبيظهرش في السجل | ❌ مش متجرّب (الكود موجود) |
| Macrobenchmark (cold start، jank) | ❌ مش مسجّل — القياسات اللي فوق من اختبارات وحدة على JVM ومن `adb`، مش من جهاز حقيقي |

## ملاحظات

- على المحاكي، عنوان `0.0.0.0` بيظهر كـ `127.0.0.1` لأن resolver أندرويد بيحوّل العنوان الصفري للـ loopback. المعنى واحد: الدومين مالوش عنوان routable.
- مفيش اعتراض لاتصالات ولا تثبيت شهادات. استعلامات DNS بتخرج عبر TLS عادي بشهادة النظام.
