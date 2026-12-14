# FrostPro R8 rules. Library rules for the engine live in engine/consumer-rules.pro.
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
# Glance action callbacks are created by class name
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
# Shizuku provider / API
-keep class rikka.shizuku.ShizukuProvider { *; }
-dontwarn org.jetbrains.annotations.**
-dontwarn javax.annotation.**
