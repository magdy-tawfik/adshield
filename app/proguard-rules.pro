# Room
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keepclasseswithmembers class * {
    @javax.inject.Inject <init>(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep the VpnService and receivers referenced from the manifest
-keep class com.magdytawfik.adshield.vpn.AdShieldVpnService { *; }
-keep class com.magdytawfik.adshield.vpn.BootReceiver { *; }

# WebView JS bridge is not used; nothing else needs reflection.

# SQLCipher reaches its native bridge through JNI.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.** { *; }
