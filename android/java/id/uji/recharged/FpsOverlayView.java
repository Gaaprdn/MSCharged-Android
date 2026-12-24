package id.uji.recharged;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileReader;

// Overlay performa/FPS dengan 2 pilihan tampilan: SIMPLE dan MARIO (plus OFF).
// - Tap singkat pada bar: ganti cepat antara SIMPLE <-> MARIO.
// - Tahan lama (long-press): pilih mode (Simple / Mario / Off) lewat dialog.
// - Geser (drag): pindahkan posisi bar di layar (posisi disimpan otomatis).
public final class FpsOverlayView extends View implements Choreographer.FrameCallback {
    public static final int STYLE_OFF = 0;
    public static final int STYLE_SIMPLE = 1;
    public static final int STYLE_MARIO = 2;

    private static final String PREFS = "mscharged_fps";
    private static final String KEY_STYLE = "style";
    private static final String KEY_POS_X = "pos_x";
    private static final String KEY_POS_Y = "pos_y";

    private static final long STATS_INTERVAL_MS = 1000L;
    private static final long LONG_PRESS_MS = 550L;

    private final SharedPreferences prefs;
    private int style;
    private float posX = -1f, posY = -1f; // fraksi relatif layar (0..1)
    private float barW, barH, barLeft, barTop;

    private boolean running;
    private int frameCount;
    private long lastFpsNs;
    private int fpsValue = 60;
    private int tempC = -1;
    private int gpuPct = -1;
    private int cpuPct = -1;
    private String resLabel = "FHD+";

    private long prevCpuTotal = -1, prevCpuIdle = -1;
    private long prevProcTicks = -1, prevWallMs = -1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statsTask = new Runnable() {
        @Override public void run() {
            if (!running) return;
            readStats();
            invalidate();
            handler.postDelayed(this, STATS_INTERVAL_MS);
        }
    };

    private float downRawX, downRawY, startLeft, startTop;
    private boolean dragging, longPressFired;
    private final Runnable longPressTask = () -> {
        if (!dragging) {
            longPressFired = true;
            showStyleMenu();
        }
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Typeface bold, heavy;

    public FpsOverlayView(Context ctx) {
        super(ctx);
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        style = prefs.getInt(KEY_STYLE, STYLE_SIMPLE);
        posX = prefs.getFloat(KEY_POS_X, -1f);
        posY = prefs.getFloat(KEY_POS_Y, -1f);

        bold = loadFont(ctx, "fonts/Roboto-Bold.ttf", Typeface.DEFAULT_BOLD);
        heavy = loadFont(ctx, "fonts/RobotoCondensed-Bold.ttf", bold);

        strokePaint.setStyle(Paint.Style.STROKE);
        textPaint.setTypeface(bold);
        textPaint.setTextAlign(Paint.Align.CENTER);

        computeResLabel(ctx);
    }

    public int getStyle() {
        return style;
    }

    public void setStyle(int newStyle) {
        style = newStyle;
        prefs.edit().putInt(KEY_STYLE, style).apply();
        invalidate();
    }

    public void start() {
        if (running) return;
        running = true;
        lastFpsNs = System.nanoTime();
        frameCount = 0;
        Choreographer.getInstance().postFrameCallback(this);
        handler.post(statsTask);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(statsTask);
        handler.removeCallbacks(longPressTask);
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override public void doFrame(long frameTimeNanos) {
        if (!running) return;
        frameCount++;
        long dt = frameTimeNanos - lastFpsNs;
        if (dt >= 500_000_000L) {
            fpsValue = Math.max(0, Math.min(240, Math.round(frameCount * 1_000_000_000f / dt)));
            frameCount = 0;
            lastFpsNs = frameTimeNanos;
            if (style != STYLE_OFF) invalidate();
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Proporsional terhadap tinggi layar landscape (~7.2% tinggi layar, lebar ~6.8x tinggi).
        barH = Math.max(42f, h * 0.082f);
        barW = Math.min(w * 0.62f, barH * 6.95f);
        layoutBar(w, h);
    }

    private void layoutBar(int w, int h) {
        if (posX >= 0f && posY >= 0f) {
            barLeft = posX * Math.max(1f, w - barW);
            barTop = posY * Math.max(1f, h - barH);
        } else {
            barLeft = (w - barW) * 0.5f;
            barTop = h * 0.028f;
        }
        clampBar(w, h);
    }

    private void clampBar(int w, int h) {
        barLeft = Math.max(0f, Math.min(Math.max(0f, w - barW), barLeft));
        barTop = Math.max(0f, Math.min(Math.max(0f, h - barH), barTop));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (style == STYLE_OFF) return false;
        float x = e.getX(), y = e.getY();
        int action = e.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            if (x >= barLeft && x <= barLeft + barW && y >= barTop && y <= barTop + barH) {
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                startLeft = barLeft;
                startTop = barTop;
                dragging = false;
                longPressFired = false;
                handler.removeCallbacks(longPressTask);
                handler.postDelayed(longPressTask, LONG_PRESS_MS);
                return true;
            }
            return false; // biarkan sentuhan di luar bar lewat ke TouchControlsOverlay / game
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = e.getRawX() - downRawX;
            float dy = e.getRawY() - downRawY;
            if (!dragging && Math.hypot(dx, dy) > 14f) {
                dragging = true;
                handler.removeCallbacks(longPressTask);
            }
            if (dragging) {
                barLeft = startLeft + dx;
                barTop = startTop + dy;
                clampBar(getWidth(), getHeight());
                invalidate();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(longPressTask);
            if (dragging) {
                float denomW = Math.max(1f, getWidth() - barW);
                float denomH = Math.max(1f, getHeight() - barH);
                posX = barLeft / denomW;
                posY = barTop / denomH;
                prefs.edit().putFloat(KEY_POS_X, posX).putFloat(KEY_POS_Y, posY).apply();
            } else if (!longPressFired && action == MotionEvent.ACTION_UP) {
                int next = (style == STYLE_SIMPLE) ? STYLE_MARIO : STYLE_SIMPLE;
                setStyle(next);
                Toast.makeText(getContext(),
                        next == STYLE_MARIO ? "FPS: Mario" : "FPS: Simple",
                        Toast.LENGTH_SHORT).show();
            }
            dragging = false;
            return true;
        }
        return false;
    }

    private void showStyleMenu() {
        final String[] items = {"Simple", "Mario", "Off"};
        int checked = (style == STYLE_SIMPLE) ? 0 : (style == STYLE_MARIO ? 1 : 2);
        try {
            new android.app.AlertDialog.Builder(getContext())
                    .setTitle("Tampilan FPS")
                    .setSingleChoiceItems(items, checked, (d, which) -> {
                        int s = (which == 0) ? STYLE_SIMPLE : (which == 1 ? STYLE_MARIO : STYLE_OFF);
                        setStyle(s);
                        d.dismiss();
                    })
                    .show();
        } catch (Throwable ignored) {}
    }

    @Override protected void onDraw(Canvas c) {
        if (style == STYLE_OFF || barW <= 0f || barH <= 0f) return;
        c.save();
        c.translate(barLeft, barTop);
        if (style == STYLE_MARIO) drawMario(c, barW, barH);
        else drawSimple(c, barW, barH);
        c.restore();
    }

    // ---- Tampilan 1: SIMPLE (gelap minimalis, divider vertikal, badge PRDN TEAM kiri)
    private void drawSimple(Canvas c, float w, float h) {
        float r = h * 0.28f;
        rect.set(0, 0, w, h);

        // Background gelap lembut dengan border tipis terang
        paint.setShader(new LinearGradient(0, 0, 0, h, 0xEC2B3038, 0xEC181B20, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        strokePaint.setColor(0xAA68707C);
        strokePaint.setStrokeWidth(Math.max(1.5f, h * 0.025f));
        c.drawRoundRect(rect, r, r, strokePaint);

        // Badge kiri PRDN TEAM
        float badgePad = h * 0.08f;
        float badgeW = w * 0.175f;
        rect.set(badgePad, badgePad, badgePad + badgeW, h - badgePad);
        paint.setShader(new LinearGradient(0, badgePad, 0, h - badgePad, 0xFF39404B, 0xFF23272E, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, r * 0.72f, r * 0.72f, paint);
        paint.setShader(null);
        strokePaint.setColor(0x99707A88);
        strokePaint.setStrokeWidth(Math.max(1f, h * 0.02f));
        c.drawRoundRect(rect, r * 0.72f, r * 0.72f, strokePaint);

        c.save();
        float bcx = badgePad + badgeW * 0.5f;
        float bcy = h * 0.5f;
        c.rotate(-7f, bcx, bcy);
        textPaint.setTypeface(heavy);
        textPaint.setTextSize(h * 0.30f);
        textPaint.setColor(0xFFFFFFFF);
        c.drawText("PRDN", bcx, bcy - h * 0.02f, textPaint);
        textPaint.setTextSize(h * 0.21f);
        textPaint.setColor(0xFF56DCE8);
        c.drawText("TEAM", bcx, bcy + h * 0.23f, textPaint);
        c.restore();

        // 5 kolom metrik
        String[] labels = {"FPS", "RES", "TEMP", "GPU", "CPU"};
        String[] vals = {
                String.valueOf(fpsValue),
                resLabel,
                tempC >= 0 ? (tempC + "°C") : "--",
                gpuPct >= 0 ? (gpuPct + "%") : "--",
                cpuPct >= 0 ? (cpuPct + "%") : "--"
        };
        int[] colors = {0xFF55DAE6, 0xFFD68DFF, 0xFFFF784E, 0xFF66B2FF, 0xFFFFD447};

        float startX = badgePad + badgeW + h * 0.14f;
        float colW = (w - startX - h * 0.10f) / 5f;
        paint.setColor(0x666E7682);
        for (int i = 0; i < 5; i++) {
            float cx = startX + colW * (i + 0.5f);
            if (i > 0) {
                float dx = startX + colW * i;
                c.drawRect(dx - 0.8f, h * 0.22f, dx + 0.8f, h * 0.78f, paint);
            }
            textPaint.setTypeface(bold);
            textPaint.setTextSize(h * 0.20f);
            textPaint.setColor(0xFFC2C8D0);
            c.drawText(labels[i], cx, h * 0.37f, textPaint);

            textPaint.setTypeface(heavy);
            textPaint.setTextSize(h * 0.36f);
            textPaint.setColor(colors[i]);
            c.drawText(vals[i], cx, h * 0.79f, textPaint);
        }
    }

    // ---- Tampilan 2: MARIO (panel miring warna-warni, pembatas emas berpaku, batu bata & pipa hijau)
    private void drawMario(Canvas c, float w, float h) {
        float r = h * 0.28f;
        float skew = h * 0.22f;

        // Klip seluruh bar dalam bentuk pill membulat
        c.save();
        path.reset();
        rect.set(0, 0, w, h);
        path.addRoundRect(rect, r, r, Path.Direction.CW);
        c.clipPath(path);

        // Background dasar bata coklat gelap
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF7A3818);
        c.drawRect(0, 0, w, h, paint);

        float badgeW = w * 0.185f;
        float panelsStart = badgeW;
        float panelW = (w - panelsStart) / 5f;

        // 5 panel miring warna-warni
        int[][] grads = {
                {0xFF21A687, 0xFF0E6853}, // FPS: emerald teal
                {0xFF9342CE, 0xFF5D1D8D}, // RES: purple
                {0xFFE53E29, 0xFFA41A10}, // TEMP: red
                {0xFF1F7ED9, 0xFF104B94}, // GPU: blue
                {0xFFF5BC22, 0xFFC68908}, // CPU: gold yellow
        };
        int[] valColors = {0xFF58F2EC, 0xFFF0BCFF, 0xFFFFB24A, 0xFF7CC8FF, 0xFFFFEA66};
        String[] labels = {"FPS", "RES", "TEMP", "GPU", "CPU"};
        String[] vals = {
                String.valueOf(fpsValue),
                resLabel,
                tempC >= 0 ? (tempC + "°C") : "--",
                gpuPct >= 0 ? (gpuPct + "%") : "--",
                cpuPct >= 0 ? (cpuPct + "%") : "--"
        };

        for (int i = 0; i < 5; i++) {
            float x0 = panelsStart + i * panelW;
            float x1 = (i == 4) ? w + skew : x0 + panelW;
            path.reset();
            path.moveTo(x0 + skew * 0.45f, 0);
            path.lineTo(x1 + skew * 0.45f, 0);
            path.lineTo(x1 - skew * 0.45f, h);
            path.lineTo(x0 - skew * 0.45f, h);
            path.close();

            paint.setShader(new LinearGradient(x0, 0, x0, h, grads[i][0], grads[i][1], Shader.TileMode.CLAMP));
            c.drawPath(path, paint);
            paint.setShader(null);

            // Ikon kecil khas Mario di tiap panel
            drawPanelAccent(c, i, x0, panelW, h);

            float cx = x0 + panelW * 0.5f;
            // Label atas dengan bayangan hitam tipis
            textPaint.setTypeface(bold);
            textPaint.setTextSize(h * 0.21f);
            drawOutlinedText(c, labels[i], cx, h * 0.36f, 0xFFFFFFFF, 0xFF1A1A1A, Math.max(2f, h * 0.045f));

            // Nilai utama besar dengan outline hitam agar sangat jelas
            textPaint.setTypeface(heavy);
            textPaint.setTextSize(h * 0.37f);
            drawOutlinedText(c, vals[i], cx, h * 0.79f, valColors[i], 0xFF161616, Math.max(2.5f, h * 0.055f));
        }

        // Garis pembatas emas diagonal berpaku di antara panel
        float barThick = Math.max(3.5f, h * 0.075f);
        for (int i = 0; i < 5; i++) {
            float x = panelsStart + i * panelW;
            path.reset();
            path.moveTo(x + skew * 0.45f - barThick * 0.5f, 0);
            path.lineTo(x + skew * 0.45f + barThick * 0.5f, 0);
            path.lineTo(x - skew * 0.45f + barThick * 0.5f, h);
            path.lineTo(x - skew * 0.45f - barThick * 0.5f, h);
            path.close();
            paint.setColor(0xFFF6C642);
            c.drawPath(path, paint);
            strokePaint.setColor(0xFF704200);
            strokePaint.setStrokeWidth(1.2f);
            c.drawPath(path, strokePaint);
            // Paku kecil (rivets)
            paint.setColor(0xFF9E6200);
            c.drawCircle(x + skew * 0.32f, h * 0.16f, barThick * 0.22f, paint);
            c.drawCircle(x - skew * 0.32f, h * 0.84f, barThick * 0.22f, paint);
        }

        // Strip batu bata tipis di atas dan bawah untuk sentuhan Mario
        float brickH = h * 0.085f;
        paint.setColor(0xFFB55024);
        c.drawRect(0, 0, w, brickH, paint);
        c.drawRect(0, h - brickH, w, h, paint);
        paint.setColor(0xFF5E240D);
        for (float bx = 0; bx < w; bx += h * 0.24f) {
            c.drawRect(bx, 0, bx + 1.5f, brickH, paint);
            c.drawRect(bx + h * 0.12f, h - brickH, bx + h * 0.12f + 1.5f, h, paint);
        }

        // Badge kiri PRDN TEAM (langit biru + bukit hijau + bingkai emas)
        float pad = h * 0.09f;
        rect.set(pad, pad, badgeW - pad * 0.7f, h - pad);
        paint.setShader(new LinearGradient(0, pad, 0, h - pad, 0xFF66C8FF, 0xFFD2F3FF, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, h * 0.18f, h * 0.18f, paint);
        paint.setShader(null);
        // Bukit hijau kecil di bawah badge
        paint.setColor(0xFF39B54A);
        c.drawCircle(rect.left + rect.width() * 0.26f, rect.bottom + h * 0.04f, h * 0.25f, paint);
        c.drawCircle(rect.right - rect.width() * 0.22f, rect.bottom + h * 0.08f, h * 0.28f, paint);
        strokePaint.setColor(0xFFF6C642);
        strokePaint.setStrokeWidth(Math.max(2f, h * 0.045f));
        c.drawRoundRect(rect, h * 0.18f, h * 0.18f, strokePaint);

        c.save();
        float bcx = rect.centerX();
        float bcy = rect.centerY();
        c.rotate(-6f, bcx, bcy);
        textPaint.setTypeface(heavy);
        textPaint.setTextSize(h * 0.30f);
        drawOutlinedText(c, "PRDN", bcx, bcy - h * 0.01f, 0xFFFF5038, 0xFF1A1A1A, Math.max(2.5f, h * 0.055f));
        textPaint.setTextSize(h * 0.21f);
        drawOutlinedText(c, "TEAM", bcx, bcy + h * 0.23f, 0xFF38A8FF, 0xFF1A1A1A, Math.max(2f, h * 0.045f));
        c.restore();

        c.restore();

        // Border emas luar mengelilingi pill
        rect.set(0, 0, w, h);
        strokePaint.setColor(0xFFF6C642);
        strokePaint.setStrokeWidth(Math.max(2f, h * 0.045f));
        c.drawRoundRect(rect, r, r, strokePaint);
    }

    private void drawPanelAccent(Canvas c, int index, float x0, float pw, float h) {
        if (index == 0) {
            // Koin emas di kiri atas + jamur merah kecil di kanan atas
            paint.setColor(0xFFFFD83B);
            c.drawCircle(x0 + pw * 0.17f, h * 0.28f, h * 0.075f, paint);
            paint.setColor(0xFFE52828);
            c.drawCircle(x0 + pw * 0.84f, h * 0.26f, h * 0.068f, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(x0 + pw * 0.84f, h * 0.25f, h * 0.025f, paint);
        } else if (index == 1) {
            // Bintang kecil kiri atas
            paint.setColor(0xFFFFE042);
            c.drawCircle(x0 + pw * 0.20f, h * 0.27f, h * 0.075f, paint);
            // Blok bata kecil kanan atas
            paint.setColor(0xFFC25C2A);
            c.drawRect(x0 + pw * 0.72f, h * 0.19f, x0 + pw * 0.88f, h * 0.34f, paint);
        } else if (index == 2) {
            // Api kecil kanan atas
            paint.setColor(0xFFFFB22E);
            c.drawCircle(x0 + pw * 0.83f, h * 0.29f, h * 0.075f, paint);
            paint.setColor(0xFFFFE86E);
            c.drawCircle(x0 + pw * 0.83f, h * 0.31f, h * 0.04f, paint);
        } else if (index == 3) {
            // Telur Yoshi kiri atas
            paint.setColor(0xFFF6F6F6);
            c.drawCircle(x0 + pw * 0.18f, h * 0.27f, h * 0.072f, paint);
            paint.setColor(0xFF42C44B);
            c.drawCircle(x0 + pw * 0.16f, h * 0.26f, h * 0.03f, paint);
            // Pipa hijau kecil kanan atas
            paint.setColor(0xFF2CB546);
            c.drawRect(x0 + pw * 0.78f, h * 0.08f, x0 + pw * 0.90f, h * 0.28f, paint);
        } else if (index == 4) {
            // Blok '?' kecil kanan atas
            float bx = x0 + pw * 0.72f, by = h * 0.18f, bs = h * 0.17f;
            paint.setColor(0xFFFFD84D);
            c.drawRect(bx, by, bx + bs, by + bs, paint);
            strokePaint.setColor(0xFF7A4B00);
            strokePaint.setStrokeWidth(1.2f);
            c.drawRect(bx, by, bx + bs, by + bs, strokePaint);
        }
    }

    private void drawOutlinedText(Canvas c, String text, float x, float y, int fill, int outline, float width) {
        textPaint.setStyle(Paint.Style.STROKE);
        textPaint.setStrokeWidth(width);
        textPaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setColor(outline);
        c.drawText(text, x, y, textPaint);

        textPaint.setStyle(Paint.Style.FILL);
        textPaint.setColor(fill);
        c.drawText(text, x, y, textPaint);
    }

    // ---- Pembacaan metrik perangkat
    private void computeResLabel(Context ctx) {
        int w = ctx.getResources().getDisplayMetrics().widthPixels;
        int h = ctx.getResources().getDisplayMetrics().heightPixels;
        int shortSide = Math.min(w, h);
        int longSide = Math.max(w, h);
        if (shortSide >= 1400) resLabel = "QHD+";
        else if (shortSide >= 1000 && longSide > 2000) resLabel = "FHD+";
        else if (shortSide >= 1000) resLabel = "1080P";
        else if (shortSide >= 700 && longSide > 1400) resLabel = "HD+";
        else resLabel = shortSide + "P";
    }

    private void readStats() {
        // Suhu baterai (selalu boleh dibaca Android tanpa izin root)
        try {
            Intent i = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int raw = i != null ? i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) : -1;
            if (raw > 0) tempC = Math.round(raw / 10f);
        } catch (Throwable ignored) {}

        // GPU (Adreno kgsl jika diizinkan kernel)
        gpuPct = readFirstInt("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage");

        // CPU (sistem /proc/stat atau fallback beban proses sendiri)
        int sysCpu = readSystemCpu();
        cpuPct = sysCpu >= 0 ? sysCpu : readProcessCpu();
    }

    private int readFirstInt(String file) {
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line = br.readLine();
            if (line == null) return -1;
            String num = line.trim().replaceAll("[^0-9].*", "");
            return num.isEmpty() ? -1 : Math.max(0, Math.min(100, Integer.parseInt(num)));
        } catch (Throwable t) {
            return -1;
        }
    }

    private int readSystemCpu() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/stat"))) {
            String line = br.readLine();
            if (line == null || !line.startsWith("cpu ")) return -1;
            String[] p = line.trim().split("\\s+");
            if (p.length < 5) return -1;
            long total = 0;
            for (int i = 1; i < p.length; i++) total += Long.parseLong(p[i]);
            long idle = Long.parseLong(p[4]) + (p.length > 5 ? Long.parseLong(p[5]) : 0);
            int res = -1;
            if (prevCpuTotal >= 0 && total > prevCpuTotal) {
                long dTotal = total - prevCpuTotal;
                long dIdle = idle - prevCpuIdle;
                res = Math.max(0, Math.min(100, (int) Math.round(100.0 * (dTotal - dIdle) / dTotal)));
            }
            prevCpuTotal = total;
            prevCpuIdle = idle;
            return res;
        } catch (Throwable t) {
            return -1;
        }
    }

    private int readProcessCpu() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/stat"))) {
            String line = br.readLine();
            if (line == null) return -1;
            int close = line.lastIndexOf(')');
            if (close < 0) return -1;
            String[] p = line.substring(close + 2).split("\\s+");
            if (p.length < 13) return -1;
            long ticks = Long.parseLong(p[11]) + Long.parseLong(p[12]);
            long now = System.currentTimeMillis();
            int res = -1;
            if (prevProcTicks >= 0 && now > prevWallMs) {
                long dTicks = ticks - prevProcTicks;
                long dMs = now - prevWallMs;
                int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
                double pct = (dTicks * 10.0) / (dMs * cores) * 100.0;
                res = Math.max(0, Math.min(100, (int) Math.round(pct)));
            }
            prevProcTicks = ticks;
            prevWallMs = now;
            return res;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static Typeface loadFont(Context ctx, String asset, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), asset);
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
