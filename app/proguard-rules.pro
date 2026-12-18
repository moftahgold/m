# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Preserve generic signatures, annotations, and nested classes for Retrofit / Moshi / Gson
-keepattributes Signature
-keepattributes InnerClasses,EnclosingMethod
-keepattributes *Annotation*

# Preserve all network DTOs, data models, catalog, alarm receivers, services, and widget classes
-keep class ly.zadalmuslim.app.network.** { *; }
-keep class ly.zadalmuslim.app.model.** { *; }
-keep class ly.zadalmuslim.app.data.** { *; }
-keep class ly.zadalmuslim.app.nativealarm.** { *; }
-keep class ly.zadalmuslim.app.widget.** { *; }
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.app.Service
-keep class * extends android.appwidget.AppWidgetProvider
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Moshi codegen & reflection
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keepclassmembers class *JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}

# Gson reflection safety rules
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Retrofit service interfaces
-keepclasseswithmembers,allowshrinking interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.Platform$Java8

