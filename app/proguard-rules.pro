# =============================================================================
# Navi IME Android (Open Edition) — R8 / ProGuard Rules
# =============================================================================

# 1. Strip local source path metadata in stack traces
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

# 2. Strip verbose/debug Android logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# 3. Compile-only desktop org.sqlite (not packaged in Android APK)
-dontwarn org.sqlite.**

# 4. Keep Android framework entrypoints instantiated via reflection
-keep public class org.noadiah.navi.open.MainActivity
-keep public class org.noadiah.navi.open.ime.NaviInputMethodService
-keep public class org.noadiah.navi.open.data.NaviBackupAgent

# 5. kotlinx.serialization model rules (typing memory JSON, clipboard, domain packs)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class org.noadiah.navi.open.**$$serializer { *; }
-keepclassmembers class org.noadiah.navi.open.** {
    *** Companion;
}
-keepclasseswithmembers class org.noadiah.navi.open.** {
    kotlinx.serialization.KSerializer serializer(...);
}
