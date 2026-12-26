package id.uji.recharged;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import android.os.Environment;
import java.io.*;
public final class StrikersStorage {
    public static File baseDir() {
        return new File(Environment.getExternalStorageDirectory(), "PrdnID/Strikers");
    }
    public static File logsDir() {
        File d = new File(baseDir(), "logs");
        d.mkdirs();
        return d;
    }
    public static boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        // Di bawah Android 11: cukup bila folder bisa ditulis (izin diminta launcher).
        File dir = baseDir();
        return (dir.isDirectory() || dir.mkdirs()) && dir.canWrite();
    }
    private static boolean isDiscExt(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith(".rvz") || lower.endsWith(".iso") || lower.endsWith(".wbfs") || lower.endsWith(".wia");
    }
    public static File findDisc(Context ctx) {
        File[] dirs = new File[] { baseDir(), new File(ctx.getExternalFilesDir(null), "disc") };
        for (File dir : dirs) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.getName().startsWith("R4QP01.") && isDiscExt(f.getName())) return f;
            }
            for (File f : files) {
                if (f.isFile() && isDiscExt(f.getName())) return f;
            }
        }
        return null;
    }
    public static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }
    public static void copyRechargedLog(Context ctx) {
        if (!hasAllFilesAccess()) return;
        try {
            File internalLogs = new File(ctx.getFilesDir(), "logs");
            File outDir = logsDir();
            File src = new File(internalLogs, "recharged.log");
            if (src.isFile()) copyFile(src, new File(outDir, "recharged.log"));
            // Profil PGO (mode generate) agar bisa diambil dari PrdnID/Strikers/logs.
            File[] files = internalLogs.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.getName().endsWith(".profraw")) {
                        File out = new File(outDir, f.getName());
                        copyFile(f, out);
                        // Pindahkan, agar profil lama tidak disalin ulang terus.
                        if (out.length() == f.length()) f.delete();
                    }
                }
            }
        } catch (Throwable t) {
            android.util.Log.e("Recharged", "copyRechargedLog", t);
        }
    }
    public static void appendLogs(File dir, StringBuilder log) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) { appendLogs(f, log); continue; }
            if (!f.getName().endsWith(".log")) continue;
            log.append("\n== ").append(f.getName()).append('\n');
            try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
                in.seek(Math.max(0, in.length() - 30000));
                byte[] data = new byte[(int) (in.length() - in.getFilePointer())];
                in.readFully(data);
                log.append(new String(data, "UTF-8"));
            }
        }
    }
    public static String collectAndSaveLogs(Context ctx) throws IOException {
        Process p = new ProcessBuilder("logcat", "-d", "-t", "5000").redirectErrorStream(true).start();
        StringBuilder log = new StringBuilder(Build.MODEL + " Android " + Build.VERSION.RELEASE + "\n");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String line; (line = r.readLine()) != null; ) log.append(line).append('\n');
        }
        ActivityManager am = ctx.getSystemService(ActivityManager.class);
        if (am != null && Build.VERSION.SDK_INT >= 30) {
            for (ApplicationExitInfo x : am.getHistoricalProcessExitReasons(null, 0, 5))
                log.append("EXIT ").append(x.toString()).append('\n');
        }
        appendLogs(ctx.getFilesDir(), log);
        appendLogs(ctx.getExternalFilesDir(null), log);
        if (hasAllFilesAccess()) {
            File outDir = logsDir();
            copyRechargedLog(ctx);
            try (FileOutputStream out = new FileOutputStream(new File(outDir, "session-logcat.txt"))) {
                out.write(log.toString().getBytes("UTF-8"));
            }
        }
        return log.substring(Math.max(0, log.length() - 100000));
    }
}
