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
