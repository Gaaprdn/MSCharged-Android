package id.uji.recharged;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

import java.io.File;

public class LauncherActivity extends Activity {
    private MarioSplashScreen splash;
    private UpdateChecker.Release update;
    private NoticeChecker.Notice notice;
    private String bannerShown;
    private boolean resumed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Cek update rilis & pengumuman notice.json dari GitHub (persis seperti Street2-Android).
        UpdateChecker.check(this, false, (r, failed) -> {
            if (r == null) return;
            update = r;
            if (resumed) showSplash();
        });
        NoticeChecker.check(n -> {
            notice = n;
            if (resumed) showSplash();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (StrikersStorage.hasAllFilesAccess()) {
            new Thread(() -> {
                try { StrikersStorage.collectAndSaveLogs(this); }
                catch (Throwable t) { android.util.Log.e("Recharged", "autoLog", t); }
            }).start();
        }
        showSplash();
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (splash != null) {
            splash.dismiss();
            splash = null;
        }
        super.onDestroy();
    }

    private String wantedBanner() {
        if (update != null) return "update:" + update.tag;
        if (notice != null) return "notice:" + notice.id;
        return null;
    }

    private String bannerChanges(UpdateChecker.Release r) {
        if (r.changes == null || r.changes.trim().isEmpty()) {
            return "Update performa dan perbaikan bug.";
        }
        StringBuilder sb = new StringBuilder();
        String[] lines = r.changes.trim().split("\\n");
        for (int i = 0; i < lines.length && i < 5; i++) {
            String l = lines[i].trim();
            if (l.length() > 110) l = l.substring(0, 109).trim() + "…";
            if (i > 0) sb.append('\n');
            sb.append(l);
        }
        if (lines.length > 5) sb.append("\n• …");
        return sb.toString();
    }

    private void showSplash() {
        if (isFinishing() || !resumed) return;
        String want = wantedBanner();
        if (splash != null && splash.isShowing()) {
            if (want != null && !want.equals(bannerShown)) {
                splash.dismiss();
                splash = null;
            } else {
                return;
            }
        }

        boolean hasAccess = StrikersStorage.hasAllFilesAccess();
        File disc = hasAccess ? StrikersStorage.findDisc(this) : null;
        String basePath = StrikersStorage.baseDir().getAbsolutePath();

        MarioSplashScreen s = new MarioSplashScreen(this);
        if (!hasAccess) {
            s.title("AKSES PENYIMPANAN")
             .text("Izinkan akses semua file agar game dapat membaca disc, menyimpan save, dan log di:")
             .path(basePath, "SALIN", "Lokasi folder disalin", null)
             .primary("IZINKAN", MarioSplashScreen.ICON_NONE, this::requestAllFilesAccess);
        } else if (disc == null) {
            StrikersStorage.logsDir();
            s.title("MARIO STRIKERS CHARGED")
             .text("Taruh file disc (.rvz / .iso / .wbfs) di folder berikut, lalu tekan Muat Ulang:")
             .path(basePath, "SALIN", "Lokasi folder disalin", null)
             .secondary("SHARE LOG", this::shareLog)
             .primary("MUAT ULANG", MarioSplashScreen.ICON_NONE, this::showSplash);
        } else {
            // Header & deskripsi persis seperti Street2-Android (di atas tombol & banner).
            s.title("MARIO STRIKERS CHARGED (EUR)")
             .text("Recomp tidak resmi oleh Prdn. Team. Tidak berafiliasi dengan Nintendo atau Next Level Games. Gunakan disc game resmi milikmu sendiri. Aplikasi ini tidak menyertakan file game.")
             .primary("LANJUT", MarioSplashScreen.ICON_PLAY, this::startGame);
        }

        bannerShown = want;
        if (update != null) {
            final UpdateChecker.Release r = update;
            s.banner("UPDATE TERSEDIA — " + r.tag, bannerChanges(r), "UNDUH",
                    MarioSplashScreen.ICON_DOWNLOAD, () -> openUrl(r.page));
        } else if (notice != null) {
            final NoticeChecker.Notice nt = notice;
            s.banner(nt.title, nt.text, nt.button,
                    MarioSplashScreen.ICON_NONE, nt.url.isEmpty() ? null : () -> openUrl(nt.url));
        }

        splash = s.show();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable ignored) {}
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (splash != null) {
            splash.dismiss();
            splash = null;
        }
        showSplash();
    }

    private void requestAllFilesAccess() {
        if (android.os.Build.VERSION.SDK_INT < 30) {
            requestPermissions(new String[] {android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    private void startGame() {
        if (!StrikersStorage.hasAllFilesAccess()) {
            requestAllFilesAccess();
            return;
        }
        File disc = StrikersStorage.findDisc(this);
        if (disc == null) {
            showSplash();
            return;
        }
        startActivity(new Intent(this, GameActivity.class));
    }

    private void shareLog() {
        try {
            String text = StrikersStorage.collectAndSaveLogs(this);
            startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                    "Share Log"));
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Gagal: " + e, android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}
