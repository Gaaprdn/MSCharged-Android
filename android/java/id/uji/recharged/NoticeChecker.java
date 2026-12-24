package id.uji.recharged;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.json.JSONObject;

// Pengumuman bebas di banner layar awal (port dari Street2-Android NoticeChecker).
// Dibaca dari `notice.json` di root repo GitHub rilis, jadi teks, tombol, dan tautan bisa
// diganti kapan saja lewat edit file itu di GitHub tanpa build ulang APK.
final class NoticeChecker {
    private static final int TIMEOUT_MS = 8000;
    static final String DEFAULT_REPO = "Gaaprdn/MSCharged-Android";

    static final class Notice {
        String id;
        String title;
        String text;
        String button;
        String url;
    }

    interface Listener {
        void onResult(Notice notice);
    }

    private NoticeChecker() {}

    static void check(Listener listener) {
        check(DEFAULT_REPO, listener);
    }

    static void check(String repo, Listener listener) {
        if (repo == null || repo.trim().isEmpty()) return;
        final String cleanRepo = repo.trim();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Notice n = null;
            try {
                n = fetch(cleanRepo);
            } catch (Exception e) {
                // offline atau file belum ada: tidak ada pengumuman
            }
            Notice found = n;
            if (found != null) main.post(() -> listener.onResult(found));
        }, "NoticeCheck").start();
    }

    private static Notice fetch(String repo) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(
                "https://raw.githubusercontent.com/" + repo + "/HEAD/notice.json").openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setRequestProperty("User-Agent", "MSCharged-Android");
        try {
            if (c.getResponseCode() != 200) return null;
            JSONObject j = new JSONObject(read(c.getInputStream()));
            if (!j.optBoolean("aktif", false)) return null;
            Notice n = new Notice();
            n.title = clip(j.optString("judul", ""), 80);
            if (n.title.isEmpty()) return null;
            n.id = j.optString("id", n.title);
            n.text = clip(j.optString("isi", ""), 300);
            n.button = clip(j.optString("tombol", ""), 24);
            String url = j.optString("tautan", "").trim();
            n.url = (url.startsWith("https://") || url.startsWith("http://")) ? url : "";
            if (n.url.isEmpty()) n.button = "";
            else if (n.button.isEmpty()) n.button = "BUKA";
            return n;
        } finally {
            c.disconnect();
        }
    }

    private static String clip(String s, int max) {
        s = s.trim();
        return s.length() > max ? s.substring(0, max - 1).trim() + "…" : s;
    }

    private static String read(InputStream in) throws Exception {
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            for (int n; (n = in.read(buf)) > 0;) {
                out.write(buf, 0, n);
                if ((total += n) > 16384) throw new Exception("terlalu besar");
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
