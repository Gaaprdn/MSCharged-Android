package id.uji.recharged;
import android.os.Bundle;
import android.system.Os;
import android.view.ViewGroup;
import java.io.File;
public class GameActivity extends org.libsdl.app.SDLActivity {
    private FpsOverlayView fpsOverlay;
    private TouchControlsOverlay touchOverlay;
    @Override protected void onCreate(Bundle state) {
        try {
            String dir = getFilesDir().getAbsolutePath();
            Os.setenv("HOME", dir, true);
            Os.setenv("XDG_CONFIG_HOME", dir, true);
            Os.setenv("XDG_DATA_HOME", dir, true);
            Os.setenv("XDG_CACHE_HOME", getCacheDir().getAbsolutePath(), true);
            // Workaround bug SDL3 Android (libsdl-org/SDL#16713): cegah busy-loop poll sentinel
            Os.setenv("SDL_POLL_SENTINEL", "0", true);
            File link = new File(dir, "recharged_game_eu.so");
            link.delete();
            Os.symlink(getApplicationInfo().nativeLibraryDir + "/recharged_game_eu.so", link.getAbsolutePath());
        } catch (Exception e) { android.util.Log.e("Recharged", "setup", e); }
        installPipelineCatalog();
        super.onCreate(state);
        applyPreferredRefreshRate();
        setSurfaceReady(true);
        requestSurfaceFrameRate();
        touchOverlay = new TouchControlsOverlay(this);
        addContentView(touchOverlay, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fpsOverlay = new FpsOverlayView(this);
        addContentView(fpsOverlay, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
    // Pilih Display.Mode >= 59 Hz (utamakan 60 Hz, jika tidak ada pakai terdekat >= 59 Hz seperti 90 Hz)
    // agar Android/Pixel tidak turun ke 45 Hz yang membatasi FPS VSync.
    private void applyPreferredRefreshRate() {
        try {
            android.view.Window window = getWindow();
            android.view.WindowManager.LayoutParams lp = window.getAttributes();
            android.view.Display display = getDisplay();
            if (display != null) {
                android.view.Display.Mode current = display.getMode();
                android.view.Display.Mode best = null;
                for (android.view.Display.Mode mode : display.getSupportedModes()) {
                    if (current != null &&
                        (mode.getPhysicalWidth() != current.getPhysicalWidth() ||
                         mode.getPhysicalHeight() != current.getPhysicalHeight())) {
                        continue;
                    }
                    float hz = mode.getRefreshRate();
                    if (hz < 59.0f) continue;
                    if (best == null) {
                        best = mode;
                    } else {
                        float bestHz = best.getRefreshRate();
                        boolean modeIs60 = Math.abs(hz - 60.0f) <= 1.0f;
                        boolean bestIs60 = Math.abs(bestHz - 60.0f) <= 1.0f;
                        if (modeIs60 && !bestIs60) {
                            best = mode;
                        } else if (modeIs60 == bestIs60 && hz < bestHz) {
                            best = mode;
                        }
                    }
                }
                if (best != null) {
                    lp.preferredDisplayModeId = best.getModeId();
                    lp.preferredRefreshRate = best.getRefreshRate();
                } else {
                    lp.preferredRefreshRate = 60.0f;
                }
            } else {
                lp.preferredRefreshRate = 60.0f;
            }
            window.setAttributes(lp);
        } catch (Throwable ignored) {}
    }
    // Selain memilih mode layar, beri tahu Android bahwa surface game berjalan 60 FPS.
    private void requestSurfaceFrameRate() {
        if (mSurface == null) return;
        mSurface.getHolder().addCallback(new android.view.SurfaceHolder.Callback() {
            @Override public void surfaceCreated(android.view.SurfaceHolder holder) { apply(holder); }
            @Override public void surfaceChanged(android.view.SurfaceHolder holder, int format, int w, int h) { apply(holder); }
            @Override public void surfaceDestroyed(android.view.SurfaceHolder holder) {}
            private void apply(android.view.SurfaceHolder holder) {
                try {
                    holder.getSurface().setFrameRate(60.0f,
                        android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                } catch (Throwable t) { android.util.Log.e("Recharged", "setFrameRate", t); }
            }
        });
    }
    // Game membaca katalog shader sebagai file biasa, jadi disalin keluar dari APK.
    private void installPipelineCatalog() {
        try {
            File folder = new File(getFilesDir(), "assets/graphics");
            folder.mkdirs();
            File temp = new File(folder, "initial_pipeline_cache.tmp");
            try (java.io.InputStream in = getAssets().open("graphics/initial_pipeline_cache.db");
                 java.io.OutputStream out = new java.io.FileOutputStream(temp)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            if (!temp.renameTo(new File(folder, "initial_pipeline_cache.db")))
                android.util.Log.e("Recharged", "shader catalog: rename failed");
        } catch (Exception e) { android.util.Log.e("Recharged", "shader catalog", e); }
    }
    private static void setSurfaceReady(boolean ready) {
        try { dev.encounter.aurora.AuroraSurface.nativeSetSurfaceReady(ready); }
        catch (Throwable t) { android.util.Log.e("Recharged", "nativeSetSurfaceReady", t); }
    }
    @Override protected void onResume() {
        super.onResume();
        applyPreferredRefreshRate();
        setSurfaceReady(true);
        if (fpsOverlay != null) fpsOverlay.start();
    }
    @Override protected void onPause() {
        if (fpsOverlay != null) fpsOverlay.stop();
        setSurfaceReady(false);
        StrikersStorage.copyRechargedLog(this);
        super.onPause();
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND) {
            if (fpsOverlay != null) fpsOverlay.stop();
            System.gc();
        }
    }
    @Override public void onLowMemory() {
        super.onLowMemory();
        if (fpsOverlay != null) fpsOverlay.stop();
        System.gc();
    }
    @Override protected void onDestroy() {
        if (fpsOverlay != null) fpsOverlay.stop();
        if (touchOverlay != null) {
            touchOverlay.releaseBitmaps();
            touchOverlay = null;
        }
        fpsOverlay = null;
        setSurfaceReady(false);
        StrikersStorage.copyRechargedLog(this);
        super.onDestroy();
    }
    @Override protected String[] getArguments() {
        File disc = StrikersStorage.findDisc(this);
        if (disc != null) return new String[] {"--disc", disc.getAbsolutePath()};
        return new String[0];
    }
    @Override protected String[] getLibraries() { return new String[] {"c++_shared", "stubs", "main"}; }
}
