package id.uji.recharged;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.io.File;
public class LauncherActivity extends Activity {
    private TextView status;
    private Button permBtn;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 160, 48, 48);
        status = new TextView(this);
        box.addView(status);
        permBtn = button(box, "Izinkan Akses File (PrdnID/Strikers)", this::requestAllFilesAccess);
        button(box, "Mulai", this::startGame);
        button(box, "Share Log", this::shareLog);
        setContentView(box);
    }
    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        if (StrikersStorage.hasAllFilesAccess()) {
            new Thread(() -> {
                try { StrikersStorage.collectAndSaveLogs(this); }
                catch (Throwable t) { android.util.Log.e("Recharged", "autoLog", t); }
            }).start();
        }
    }
    private void refreshStatus() {
        boolean ok = StrikersStorage.hasAllFilesAccess();
        permBtn.setVisibility(ok ? android.view.View.GONE : android.view.View.VISIBLE);
        if (!ok) {
            status.setText("Perlu izin Akses Semua File untuk membaca:\n" + StrikersStorage.baseDir().getAbsolutePath());
            return;
        }
        StrikersStorage.logsDir();
        File disc = StrikersStorage.findDisc(this);
        if (disc != null) {
            status.setText("Disc: " + disc.getAbsolutePath() + "\nLog otomatis: " + StrikersStorage.logsDir().getAbsolutePath());
        } else {
            status.setText("Taruh file disc (.rvz/.iso/.wbfs) di:\n" + StrikersStorage.baseDir().getAbsolutePath()
                + "\nLog otomatis: " + StrikersStorage.logsDir().getAbsolutePath());
        }
    }
    private void requestAllFilesAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }
    private void startGame() {
        if (!StrikersStorage.hasAllFilesAccess()) { requestAllFilesAccess(); return; }
        File disc = StrikersStorage.findDisc(this);
        if (disc == null) { refreshStatus(); return; }
        startActivity(new Intent(this, GameActivity.class));
    }
    private Button button(LinearLayout box, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
        return b;
    }
    private void shareLog() {
        try {
            String text = StrikersStorage.collectAndSaveLogs(this);
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share Log"));
        } catch (Exception e) { status.setText("Gagal: " + e); }
    }
}
