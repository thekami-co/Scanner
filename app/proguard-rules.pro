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
