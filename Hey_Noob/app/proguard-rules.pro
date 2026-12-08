# Keep entry points and JNI surface
-keep class com.ultrahacker.heynoob.engine.** { *; }
-keep class com.ultrahacker.heynoob.MainActivity { *; }
-keep class com.ultrahacker.heynoob.GameActivity { *; }

# JNI: keep classes with native methods
-keepclasseswithmembernames class * {
    native <methods>;
}

# Kotlin serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.ultrahacker.heynoob.**$$serializer { *; }
-keepclassmembers class com.ultrahacker.heynoob.** {
    *** Companion;
}
-keepclasseswithmembers class com.ultrahacker.heynoob.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn javax.annotation.**
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Billing
-keep class com.android.billingclient.** { *; }

# AppCompat / Material
-dontwarn com.google.android.material.**
-dontwarn androidx.**

# Strip log calls in release (safe)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
# ============================================
# LevelPlay / ironSource (Unity Ads) SDK
# ============================================
-keep class com.ironsource.** { *; }
-keep interface com.ironsource.** { *; }
-keep enum com.ironsource.** { *; }
-keepclassmembers class com.ironsource.** { *; }
-dontwarn com.ironsource.**

-keep class com.unity3d.** { *; }
-keep interface com.unity3d.** { *; }
-keepclassmembers class com.unity3d.** { *; }
-dontwarn com.unity3d.**

# LevelPlay adapters (future mein mediation add karoge toh kaam aayega)
-keep class com.unity3d.mediation.** { *; }
-dontwarn com.unity3d.mediation.**