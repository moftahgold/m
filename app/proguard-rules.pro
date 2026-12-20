# Project ProGuard / R8 rules for Zad Al-Muslim (ly.zadalmuslim.app)

# Preserve generic signatures, annotations, and nested classes for Retrofit / Moshi
-keepattributes Signature
-keepattributes InnerClasses,EnclosingMethod
-keepattributes *Annotation*

# Preserve Android components and WorkManager workers explicitly
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.app.Service
-keep class * extends android.appwidget.AppWidgetProvider
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Preserve Room database classes and generated implementations
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}

# Preserve Moshi DTOs (codegen + reflection adapters)
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keepclassmembers class *JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}

# Retrofit service interfaces
-keepclasseswithmembers,allowshrinking interface * {
    @retrofit2.http.* <methods>;
}

# Strip debug/info/verbose Android logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.Platform$Java8
