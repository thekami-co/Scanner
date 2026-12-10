# ML Kit / Firebase components are created via reflection:
# the merged manifest lists them as com.google.firebase.components.ComponentRegistrar
# metadata and MlKitInitProvider instantiates them with Class.newInstance(). Keep the
# classes, their names and their no-arg constructors so R8 full mode cannot strip them.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.firebase.components.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-dontwarn com.google.mlkit.**

# Compose
-keep class androidx.compose.** { *; }

# ---- Reflection safety (R8) ----
# Room: generated *_Impl databases, incl. WorkManager's WorkDatabase_Impl
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class **_Impl { <init>(); }

# WorkManager
-keep class androidx.work.** { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.InputMerger { <init>(); }

# androidx.startup initializers (created from manifest)
-keep class * implements androidx.startup.Initializer { <init>(); }

# System-created components
-keep class * extends android.content.ContentProvider { <init>(); }
-keep class * extends android.app.Service { <init>(); }
-keep class * extends android.content.BroadcastReceiver { <init>(); }
