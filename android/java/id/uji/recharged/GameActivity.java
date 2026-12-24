package id.uji.recharged;
import android.os.Bundle;
import android.system.Os;
import android.view.ViewGroup;
import java.io.File;
public class GameActivity extends org.libsdl.app.SDLActivity {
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
        super.onCreate(state);
        setSurfaceReady(true);
        addContentView(new TouchControlsOverlay(this), new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
    private static void setSurfaceReady(boolean ready) {
        try { dev.encounter.aurora.AuroraSurface.nativeSetSurfaceReady(ready); }
        catch (Throwable t) { android.util.Log.e("Recharged", "nativeSetSurfaceReady", t); }
    }
    @Override protected void onResume() {
        super.onResume();
        setSurfaceReady(true);
    }
    @Override protected void onPause() {
        setSurfaceReady(false);
        StrikersStorage.copyRechargedLog(this);
        super.onPause();
    }
    @Override protected void onDestroy() {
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
