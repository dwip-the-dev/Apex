# GeckoView
-keep class org.mozilla.geckoview.** { *; }
-keep interface org.mozilla.geckoview.** { *; }
-dontwarn org.mozilla.geckoview.**

# Pruned (audit #33): removed -keep rules for libraries that are not
# declared in gradle/libs.versions.toml and are not imported under
# app/src/main (grep-verified; HTTP uses java.net.HttpURLConnection).
# Minify is still disabled in app/build.gradle.kts; before enabling it,
# re-check transitive requirements (e.g. via GeckoView) and re-add rules
# as needed.

# Compose
-keep class androidx.compose.** { *; }

# Kotlinx Serialization
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}

# Keep public classes and methods for reflection
-keep public class * {
    public protected *;
}

# Keep enums
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Don't optimize away ProGuard's own annotations
-keep @interface proguard.annotation.**
-keep @proguard.annotation.Keep class *
-keep @proguard.annotation.Keep class * { *; }
-keepclassmembers class * {
    @proguard.annotation.Keep *;
}
