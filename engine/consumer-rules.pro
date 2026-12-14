# Classes started by name in a privileged process (Shizuku UserService / libsu RootService) and the AIDL stubs.
-keep class com.miladx79.frostpro.engine.privileged.FrostServiceImpl { <init>(...); *; }
-keep class com.miladx79.frostpro.engine.privileged.FrostRootService { <init>(...); *; }
-keep class com.miladx79.frostpro.engine.IFrostService { *; }
-keep class com.miladx79.frostpro.engine.IFrostService$* { *; }
-keep class com.miladx79.frostpro.engine.a11y.FrostAccessibilityService { *; }
-keep class com.miladx79.frostpro.engine.owner.FrostAdminReceiver { *; }
# Shizuku / Dhizuku / libsu
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class com.rosan.dhizuku.** { *; }
-keep class com.topjohnwu.superuser.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-dontwarn android.app.**
-dontwarn android.content.pm.**
-dontwarn com.android.internal.**
