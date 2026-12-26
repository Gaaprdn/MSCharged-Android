package id.uji.recharged;

// Jembatan JNI ringan antara runtime C++ (libmain.so) dan overlay Java Android.
// Semua panggilan dibungkus try/catch di sisi pemanggil agar tetap aman jika simbol belum termuat.
public final class NativeBridge {
    private NativeBridge() {}

    public static native int nativeGetGameFps();
    public static native boolean nativeIsInMatch();
    public static native boolean nativeIsMenuOpen();
    public static native boolean nativeIsGoalieSave();
    public static native boolean nativeTakeLayoutEditRequest();
    public static native boolean nativeTakeUnlockRequest();
    public static native void nativeGrantUnlock();
    public static native boolean nativeTakeDevRequest();
    public static native void nativeEnableDev();

    public static boolean takeDevRequest() {
        try { return nativeTakeDevRequest(); } catch (Throwable ignored) { return false; }
    }

    public static void enableDev() {
        try { nativeEnableDev(); } catch (Throwable ignored) {}
    }

    public static boolean takeUnlockRequest() {
        try { return nativeTakeUnlockRequest(); } catch (Throwable ignored) { return false; }
    }

    public static void grantUnlock() {
        try { nativeGrantUnlock(); } catch (Throwable ignored) {}
    }
    public static native void nativeSetFpsSkin(int skin);
    public static native int nativeTakeFpsSkinFromNative();

    public static int getGameFps() {
        try { return nativeGetGameFps(); } catch (Throwable ignored) { return -1; }
    }

    public static boolean isInMatch() {
        try { return nativeIsInMatch(); } catch (Throwable ignored) { return false; }
    }

    public static boolean isMenuOpen() {
        try { return nativeIsMenuOpen(); } catch (Throwable ignored) { return false; }
    }

    public static boolean isGoalieSave() {
        try { return nativeIsGoalieSave(); } catch (Throwable ignored) { return false; }
    }

    public static boolean takeLayoutEditRequest() {
        try { return nativeTakeLayoutEditRequest(); } catch (Throwable ignored) { return false; }
    }

    public static void setFpsSkin(int skin) {
        try { nativeSetFpsSkin(skin); } catch (Throwable ignored) {}
    }

    public static int takeFpsSkinFromNative() {
        try { return nativeTakeFpsSkinFromNative(); } catch (Throwable ignored) { return -1; }
    }
}
