// FrostPro privileged operations. The implementation (FrostServiceImpl) runs in a Shizuku UserService process
// (shell or root uid) or in a libsu RootService process (root). Fixed verbs only: no free-form shell is exposed.
package com.milad.frostpro.engine;

interface IFrostService {
    /** Shizuku UserService contract: called when the service is replaced or unbound with remove=true. */
    void destroy() = 16777114;

    int uid() = 1;
    void setCaller(String callerPackage) = 2;
    boolean forceStop(String pkg, int userId) = 3;
    boolean setEnabled(String pkg, int userId, boolean enabled) = 4;
    boolean setSuspended(String pkg, int userId, boolean suspended) = 5;
    boolean setHidden(String pkg, int userId, boolean hidden) = 6;
    boolean setBackgroundRestricted(String pkg, int userId, boolean restricted) = 7;
    /** Lines of "package<TAB>rssKb" for every running app process, merged per package. */
    String runningPackages() = 8;
    boolean allowRestrictedSettings(String pkg, int userId) = 9;
    boolean enableAccessibilityService(String flattenedComponent) = 10;
    boolean grantUsageAccess(String pkg, int userId) = 11;
    boolean screenOff() = 12;
    String lastError() = 13;
    /** Soft kill: kills background processes only (am kill). */
    boolean killBackground(String pkg, int userId) = 14;
    /** Re-install a package for the user (undo of an accidental uninstall-for-user). */
    boolean installExisting(String pkg, int userId) = 15;
    /**
     * 1.2.0: clears one app's cache (never its data): IPackageManager.deleteApplicationCacheFilesAsUser, and as root
     * the contents of its cache / code_cache folders. Never uses `pm clear` (on Android < 14 it ignores --cache-only
     * and wipes all data).
     */
    boolean clearCache(String pkg, int userId) = 17;
    /** 1.3.0: `pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS` (only that permission; accessibility self-heal). */
    boolean grantSecureSettings(String pkg) = 18;
}
