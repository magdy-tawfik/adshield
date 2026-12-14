# AdShield — حاجب إعلانات أندرويد

تطبيق أندرويد أصلي (Kotlin + Jetpack Compose) بيحجب الإعلانات على مستوى الجهاز كله، جوه التطبيقات وفي المتصفح، من غير root ومن غير أي سيرفر.

كل حاجة محلية: مفيش حساب، مفيش analytics، مفيش ترافيك بيعدّي على سيرفر تابع للتطبيق.

## إزاي بيشتغل

1. **VPN محلي كـ DNS sinkhole.** التطبيق بيشغّل `VpnService` بياخد عنوانين DNS وهميين (`10.111.222.2` و `fd00:111:222::2`) ويوجّه لهم بس (`/32` و `/128`)، مش كل الترافيك. أي استعلام DNS للعناوين دي بيوصل للتطبيق.
2. **فلتر محلي.** لو الدومين (أو أي دومين أب ليه) موجود في القوائم، التطبيق بيرد بنفسه: `A → 0.0.0.0`، `AAAA → ::`، وأي نوع تاني → NXDOMAIN. الإعلان مبيتحمّلش أصلاً، لأن اسمه مبيتحلّش.
3. **الاستعلامات المسموحة** بتتمرّر لخادم DNS اللي تختاره (DoH من Cloudflare افتراضياً، أو DNS عادي)، والرد بيتبني وبيترجع للجهاز.
4. **متصفح داخلي** بيستخدم نفس الفلتر على مستوى الطلبات، وكمان بيخفي العناصر الإعلانية بقواعد CSS من EasyList.

الحجب على مستوى DNS معناه إنه بيمسك شبكات إعلانات التطبيقات (AdMob، Unity Ads، ironSource، AppLovin، Vungle، Mintegral، Pangle، Chartboost، InMobi، Meta Audience Network، وغيرها) قبل ما التطبيق يتصل بها.

## القوائم

| القائمة | النوع |
|---|---|
| AdGuard DNS filter | دومينات + استثناءات |
| StevenBlack hosts | hosts |
| EasyList | شبكة + عناصر |
| EasyPrivacy | تتبّع |
| AdGuard mobile ad servers | إعلانات التطبيقات |
| قائمة AdShield لشبكات إعلانات التطبيقات | مدمجة، تغطي AdMob وUnity وironSource وAppLovin وVungle/Liftoff وMintegral وPangle وChartboost وInMobi وMeta AN وMoPub وSmaato وStart.io وFyber وTapjoy وAdColony وAmazon Ads وOgury وAppnext وAarki وMoloco وCriteo وPubMatic وYandex وTaboola/Outbrain |

القوائم بتتبني مرة واحدة عند أول تشغيل من نسخة مدمجة في الـ APK، فالحجب بيشتغل من غير إنترنت. التحديث بينزّل نسخة جديدة لملف مؤقت، يتأكد إنها بتتقرا، وبعدين يستبدلها بـ rename ويبني snapshot جديد ويبدّله مرة واحدة على الـ engine — الحجب مبيتوقفش ولا لحظة.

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

**مفيش Google Play.** سياسة Device and Network Abuse في Play بتمنع التطبيقات اللي بتحجب إعلانات تطبيقات تانية. التوزيع APK من GitHub Releases:

- [`v1.0.0/adshield.apk`](../../releases/download/v1.0.0/adshield.apk) — نسخة release موقّعة (R8)، minSdk 24، targetSdk 35.
- ملف SHA-256 جنب الـ APK للتحقق.

## البنية

```
app/src/main/java/com/magdytawfik/adshield/
├── vpn/        VpnService، DNS codec (IPv4/IPv6، UDP/TCP)، upstream resolver، notifications
├── filter/     DomainSet (hashes + bloom)، FilterEngine، URL rules، cosmetic index، snapshots
├── lists/      مصادر القوائم، parser، repository، worker
├── data/       Settings (DataStore)، Stats (Room)، repositories
├── browser/    WebView مع حجب الطلبات وإخفاء العناصر
├── ui/         شاشات Compose، theme، components
└── di/         Hilt modules و entry point
```

## الحدود الحقيقية للحماية

- الحجب على مستوى DNS مش بيشيل الإعلانات اللي بتتقدم من نفس دومين الموقع (first-party).
- التطبيقات اللي بتستخدم خادم DNS خاص بيها (DoH/DoT جوه التطبيق) بتتجاوز الحجب.
- التطبيق اللي بيجيب إعلاناته من سيرفره هو مش هيتأثر.
- مفيش اعتراض لاتصالات مشفّرة ولا تثبيت شهادات.

## التراخيص

- الكود: GPL-3.0 (انظر `LICENSE`).
- القوائم: AdGuard (GPL-3.0)، EasyList/EasyPrivacy (CC BY-SA 3.0)، StevenBlack (MIT).
- الخط: IBM Plex Sans Arabic (SIL OFL 1.1).
