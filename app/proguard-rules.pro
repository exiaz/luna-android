# Luna Android ProGuard Rules (M0)
# Keep Compose & Kotlin metadata intact
-keepattributes *Annotation*
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

-keep class com.luna.android.**.WifiResumeWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.luna.android.**.SilentCaptureActivity { *; }
-keep class com.luna.android.**.LunaGrabTileService { *; }

-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Preserve generic signatures, nested-class metadata, and runtime annotations.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,JavascriptInterface

# Retain enum lookup methods for values persisted by name.
-keepclassmembers enum com.luna.android.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve methods exposed to JavaScript through the WebView bridge.
-keepclassmembers class com.luna.android.ui.components.LunaSnifferBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Room database classes and their reflectively called constructors.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Preserve the sideload yt-dlp integration and Jackson JSON bindings.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepclassmembers class * { @com.fasterxml.jackson.annotation.* *; }

# Suppress warnings for optional Jackson and compression integrations.
-dontwarn com.fasterxml.jackson.databind.ext.**
-dontwarn java.beans.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**

# commons-compress (used by youtubedl-android to unzip Python) instantiates ZIP extra-field classes reflectively.
-keep class org.apache.commons.compress.** { *; }
