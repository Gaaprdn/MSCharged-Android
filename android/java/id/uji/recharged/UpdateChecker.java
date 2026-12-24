package id.uji.recharged;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.json.JSONArray;
import org.json.JSONObject;

// Cek rilis terbaru di GitHub (port dari Street2-Android UpdateChecker).
final class UpdateChecker {
    static final String DEFAULT_REPO = "Gaaprdn/MSCharged-Android";
    private static final int TIMEOUT_MS = 8000;
    private static final String PREFS = "updates";
    private static final String SKIPPED = "skipped_tag";

    static final class Release {
        String tag;
        String name;
        String page;
        String apk;
        String changes;
    }

    interface Listener {
        void onResult(Release newer, boolean failed);
    }

    private UpdateChecker() {}

    static void check(Context context, boolean manual, Listener listener) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String installed = installedVersion(app);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Release newer = null;
            boolean failed = false;
            try {
                Release r = fetch(DEFAULT_REPO);
                boolean skipped = r != null && !manual && r.tag.equals(prefs.getString(SKIPPED, null));
                if (r != null && !skipped && compare(r.tag, installed) > 0) {
                    newer = r;
                }
            } catch (Exception e) {
                failed = true;
            }
            Release found = newer;
            boolean f = failed;
            main.post(() -> listener.onResult(found, f));
        }, "UpdateCheck").start();
    }

    static void skip(Context context, String tag) {
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(SKIPPED, tag).apply();
    }

    static String installedVersion(Context app) {
        try {
            return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    private static Release fetch(String repo) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(
                "https://api.github.com/repos/" + repo + "/releases/latest").openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "MSCharged-Android");
        try {
            if (c.getResponseCode() != 200) return null;
            JSONObject j = new JSONObject(read(c.getInputStream()));
            Release r = new Release();
            r.tag = j.getString("tag_name");
            r.name = j.optString("name", r.tag);
            if (r.name.isEmpty()) r.name = r.tag;
            r.page = j.optString("html_url", "https://github.com/" + repo + "/releases/latest");
            JSONArray assets = j.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name").toLowerCase().endsWith(".apk")) {
                    r.apk = a.optString("browser_download_url", null);
                    break;
                }
            }
            r.changes = changes(j.optString("body", ""));
            return r;
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0;) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String changes(String body) {
        int at = body.indexOf("## What's Changed");
        if (at < 0) return "";
        StringBuilder sb = new StringBuilder();
        int lines = 0;
        for (String line : body.substring(at).split("\r?\n")) {
            line = line.trim();
            if (line.startsWith("**Full Changelog**") || (line.startsWith("## ") && sb.length() > 0)) break;
            if (!line.startsWith("* ") && !line.startsWith("- ")) continue;
            line = line.substring(2)
                    .replaceAll(" by @\\S+ in https://\\S+$", "")
                    .replaceAll(" in https://\\S+$", "");
            if (++lines > 10) {
                sb.append("• …\n");
                break;
            }
            sb.append("• ").append(line).append('\n');
        }
        return sb.toString().trim();
    }

    static int compare(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int[] parts(String v) {
        if (v == null) return new int[0];
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        int dash = v.indexOf('-');
        if (dash >= 0) v = v.substring(0, dash);
        String[] s = v.split("\\.");
        int[] n = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            try {
                n[i] = Integer.parseInt(s[i].replaceAll("\\D.*", ""));
            } catch (NumberFormatException e) {
                n[i] = 0;
            }
        }
        return n;
    }
}
