package id.uji.recharged;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileReader;

// Overlay performa/FPS dengan 2 pilihan tampilan: SIMPLE dan MARIO (plus OFF).
// - FPS dihitung via Choreographer pada main thread (dimulai saat attach & resume).
// - CPU, GPU, TEMP dibaca di background HandlerThread agar tidak memblok UI.
// - Fallback aman untuk Android 8–15 (SELinux membatasi /proc/stat & sebagian sysfs):
//   * CPU: /proc/stat -> /proc/self/stat (pakai _SC_CLK_TCK & _SC_NPROCESSORS_CONF asli) -> rasio cpufreq.
//   * GPU: kgsl gpu_busy_percentage -> kgsl gpubusy -> Mali/MediaTek sysfs -> estimasi frame load.
//   * TEMP: thermal zone CPU/GPU -> suhu baterai (selalu tersedia).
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

    private static final String[] GPU_PATHS = {
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
            "/sys/class/kgsl/kgsl-3d0/gpubusy",
            "/sys/kernel/ged/hal/gpu_utilization",
            "/sys/class/misc/mali0/device/utilization",
            "/sys/module/mali_kbase/parameters/utilization",
            "/sys/devices/platform/13040000.mali/utilization",
            "/sys/devices/platform/13000000.mali/utilization",
    };

    private final SharedPreferences prefs;
    private int style;
    private float posX = -1f, posY = -1f;
    private float barW, barH, barLeft, barTop;

    private volatile boolean running;
    private volatile int fpsValue = 60;
    private volatile int tempC = -1;
    private volatile int gpuPct = -1;
    private volatile int cpuPct = -1;
    private volatile int frameLoadPct = 0;
    private String resLabel = "FHD+";

    private int frameCount;
    private long lastFpsNs;
    private long prevFrameNs;
    private long accumFrameDeltaNs;
    private int accumFrameSamples;

    private long prevSysTotal = -1, prevSysBusy = -1;
    private long prevProcTicks = -1, prevProcWallMs = -1;
    private boolean sysCpuProbed, sysCpuReadable;
    private int gpuPathIndex = -2; // -2 belum dicoba, -1 tidak ada yg terbaca
    private long clkTck = 100L;
    private int numCores = 1;
    private int[] cpuMaxKhz;
    private boolean cpuFreqProbed, cpuFreqReadable;

    private HandlerThread bgThread;
    private Handler bgHandler;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable statsTask = new Runnable() {
        @Override public void run() {
            if (!running) return;
            sampleStats();
            postInvalidate();
            if (bgHandler != null && running) {
                bgHandler.postDelayed(this, STATS_INTERVAL_MS);
            }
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

        try {
            long t = Os.sysconf(OsConstants._SC_CLK_TCK);
            if (t > 0) clkTck = t;
            long c = Os.sysconf(OsConstants._SC_NPROCESSORS_CONF);
            if (c > 0) numCores = (int) Math.max(1L, Math.min(32L, c));
        } catch (Throwable ignored) {
            numCores = Math.max(1, Runtime.getRuntime().availableProcessors());
        }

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

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    public void start() {
        if (running) return;
        running = true;
        lastFpsNs = 0L;
        prevFrameNs = 0L;
        frameCount = 0;
        accumFrameDeltaNs = 0L;
        accumFrameSamples = 0;

        mainHandler.post(() -> {
            if (!running) return;
            Choreographer.getInstance().removeFrameCallback(this);
            Choreographer.getInstance().postFrameCallback(this);
        });

        if (bgThread == null || !bgThread.isAlive()) {
            bgThread = new HandlerThread("MSChargedStats");
            bgThread.start();
            bgHandler = new Handler(bgThread.getLooper());
        }
        bgHandler.removeCallbacks(statsTask);
        // Ambil sampel awal cepat, lalu sampel kedua 300ms kemudian agar CPU langsung terisi (tidak lama di "--")
        bgHandler.post(() -> {
            if (!running) return;
            sampleStats();
            postInvalidate();
            if (bgHandler != null && running) bgHandler.postDelayed(statsTask, 300L);
        });
    }

    public void stop() {
        running = false;
        mainHandler.removeCallbacks(longPressTask);
        try {
            Choreographer.getInstance().removeFrameCallback(this);
        } catch (Throwable ignored) {}
        if (bgHandler != null) {
            bgHandler.removeCallbacks(statsTask);
        }
        if (bgThread != null) {
            bgThread.quitSafely();
            bgThread = null;
            bgHandler = null;
        }
    }

    @Override public void doFrame(long frameTimeNanos) {
        if (!running) return;
        if (lastFpsNs == 0L) {
            lastFpsNs = frameTimeNanos;
            prevFrameNs = frameTimeNanos;
        } else {
            long frameDt = frameTimeNanos - prevFrameNs;
            prevFrameNs = frameTimeNanos;
            if (frameDt > 0 && frameDt < 200_000_000L) {
                accumFrameDeltaNs += frameDt;
                accumFrameSamples++;
            }
            frameCount++;
            long dt = frameTimeNanos - lastFpsNs;
            if (dt >= 500_000_000L) {
                fpsValue = Math.max(0, Math.min(240, Math.round(frameCount * 1_000_000_000f / dt)));
                if (accumFrameSamples > 0) {
                    float avgMs = (accumFrameDeltaNs / (float) accumFrameSamples) / 1_000_000f;
                    // Perkiraan beban render terhadap target 60Hz (16.67ms) sebagai fallback GPU bila sysfs dikunci.
                    frameLoadPct = Math.max(5, Math.min(99, Math.round(avgMs / 16.67f * 65f)));
                }
                frameCount = 0;
                accumFrameDeltaNs = 0L;
                accumFrameSamples = 0;
                lastFpsNs = frameTimeNanos;
                if (style != STYLE_OFF) invalidate();
            }
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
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
                mainHandler.removeCallbacks(longPressTask);
                mainHandler.postDelayed(longPressTask, LONG_PRESS_MS);
                return true;
            }
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = e.getRawX() - downRawX;
            float dy = e.getRawY() - downRawY;
            if (!dragging && Math.hypot(dx, dy) > 14f) {
                dragging = true;
                mainHandler.removeCallbacks(longPressTask);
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
            mainHandler.removeCallbacks(longPressTask);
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

    private void drawSimple(Canvas c, float w, float h) {
        float r = h * 0.28f;
        rect.set(0, 0, w, h);

        paint.setShader(new LinearGradient(0, 0, 0, h, 0xEC2B3038, 0xEC181B20, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        strokePaint.setColor(0xAA68707C);
        strokePaint.setStrokeWidth(Math.max(1.5f, h * 0.025f));
        c.drawRoundRect(rect, r, r, strokePaint);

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

        String[] labels = {"FPS", "RES", "TEMP", "GPU", "CPU"};
        int g = gpuPct >= 0 ? gpuPct : frameLoadPct;
        int cp = cpuPct >= 0 ? cpuPct : 0;
        String[] vals = {
                String.valueOf(fpsValue),
                resLabel,
                tempC >= 0 ? (tempC + "°C") : "--",
                g + "%",
                cp + "%"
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

    private void drawMario(Canvas c, float w, float h) {
        float r = h * 0.28f;
        float skew = h * 0.22f;

        c.save();
        path.reset();
        rect.set(0, 0, w, h);
        path.addRoundRect(rect, r, r, Path.Direction.CW);
        c.clipPath(path);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF7A3818);
        c.drawRect(0, 0, w, h, paint);

        float badgeW = w * 0.185f;
        float panelsStart = badgeW;
        float panelW = (w - panelsStart) / 5f;

        int[][] grads = {
                {0xFF21A687, 0xFF0E6853},
                {0xFF9342CE, 0xFF5D1D8D},
                {0xFFE53E29, 0xFFA41A10},
                {0xFF1F7ED9, 0xFF104B94},
                {0xFFF5BC22, 0xFFC68908},
        };
        int[] valColors = {0xFF58F2EC, 0xFFF0BCFF, 0xFFFFB24A, 0xFF7CC8FF, 0xFFFFEA66};
        String[] labels = {"FPS", "RES", "TEMP", "GPU", "CPU"};
        int g = gpuPct >= 0 ? gpuPct : frameLoadPct;
        int cp = cpuPct >= 0 ? cpuPct : 0;
        String[] vals = {
                String.valueOf(fpsValue),
                resLabel,
                tempC >= 0 ? (tempC + "°C") : "--",
                g + "%",
                cp + "%"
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

            drawPanelAccent(c, i, x0, panelW, h);

            float cx = x0 + panelW * 0.5f;
            textPaint.setTypeface(bold);
            textPaint.setTextSize(h * 0.21f);
            drawOutlinedText(c, labels[i], cx, h * 0.36f, 0xFFFFFFFF, 0xFF1A1A1A, Math.max(2f, h * 0.045f));

            textPaint.setTypeface(heavy);
            textPaint.setTextSize(h * 0.37f);
            drawOutlinedText(c, vals[i], cx, h * 0.79f, valColors[i], 0xFF161616, Math.max(2.5f, h * 0.055f));
        }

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
            paint.setColor(0xFF9E6200);
            c.drawCircle(x + skew * 0.32f, h * 0.16f, barThick * 0.22f, paint);
            c.drawCircle(x - skew * 0.32f, h * 0.84f, barThick * 0.22f, paint);
        }

        float brickH = h * 0.085f;
        paint.setColor(0xFFB55024);
        c.drawRect(0, 0, w, brickH, paint);
        c.drawRect(0, h - brickH, w, h, paint);
        paint.setColor(0xFF5E240D);
        for (float bx = 0; bx < w; bx += h * 0.24f) {
            c.drawRect(bx, 0, bx + 1.5f, brickH, paint);
            c.drawRect(bx + h * 0.12f, h - brickH, bx + h * 0.12f + 1.5f, h, paint);
        }

        float pad = h * 0.09f;
        rect.set(pad, pad, badgeW - pad * 0.7f, h - pad);
        paint.setShader(new LinearGradient(0, pad, 0, h - pad, 0xFF66C8FF, 0xFFD2F3FF, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, h * 0.18f, h * 0.18f, paint);
        paint.setShader(null);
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

        rect.set(0, 0, w, h);
        strokePaint.setColor(0xFFF6C642);
        strokePaint.setStrokeWidth(Math.max(2f, h * 0.045f));
        c.drawRoundRect(rect, r, r, strokePaint);
    }

    private void drawPanelAccent(Canvas c, int index, float x0, float pw, float h) {
        if (index == 0) {
            paint.setColor(0xFFFFD83B);
            c.drawCircle(x0 + pw * 0.17f, h * 0.28f, h * 0.075f, paint);
            paint.setColor(0xFFE52828);
            c.drawCircle(x0 + pw * 0.84f, h * 0.26f, h * 0.068f, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(x0 + pw * 0.84f, h * 0.25f, h * 0.025f, paint);
        } else if (index == 1) {
            paint.setColor(0xFFFFE042);
            c.drawCircle(x0 + pw * 0.20f, h * 0.27f, h * 0.075f, paint);
            paint.setColor(0xFFC25C2A);
            c.drawRect(x0 + pw * 0.72f, h * 0.19f, x0 + pw * 0.88f, h * 0.34f, paint);
        } else if (index == 2) {
            paint.setColor(0xFFFFB22E);
            c.drawCircle(x0 + pw * 0.83f, h * 0.29f, h * 0.075f, paint);
            paint.setColor(0xFFFFE86E);
            c.drawCircle(x0 + pw * 0.83f, h * 0.31f, h * 0.04f, paint);
        } else if (index == 3) {
            paint.setColor(0xFFF6F6F6);
            c.drawCircle(x0 + pw * 0.18f, h * 0.27f, h * 0.072f, paint);
            paint.setColor(0xFF42C44B);
            c.drawCircle(x0 + pw * 0.16f, h * 0.26f, h * 0.03f, paint);
            paint.setColor(0xFF2CB546);
            c.drawRect(x0 + pw * 0.78f, h * 0.08f, x0 + pw * 0.90f, h * 0.28f, paint);
        } else if (index == 4) {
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

    private void sampleStats() {
        // Suhu baterai (selalu boleh dibaca Android)
        try {
            Intent i = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int raw = i != null ? i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) : -1;
            if (raw > 0) tempC = Math.round(raw / 10f);
        } catch (Throwable ignored) {}

        // GPU: probe daftar path sysfs sekali saja untuk cegah spam log SELinux
        gpuPct = readGpuPercent();

        // CPU: coba /proc/stat sekali -> fallback /proc/self/stat (exact clkTck & cores) -> fallback rasio cpufreq
        int cpu = readSystemCpu();
        if (cpu < 0) cpu = readProcessCpu();
        if (cpu < 0) cpu = readCpuFreqPercent();
        if (cpu >= 0) cpuPct = cpu;
    }

    private int readGpuPercent() {
        if (gpuPathIndex == -2) {
            gpuPathIndex = -1;
            for (int i = 0; i < GPU_PATHS.length; i++) {
                if (readGpuFromPath(GPU_PATHS[i]) >= 0) {
                    gpuPathIndex = i;
                    break;
                }
            }
        }
        if (gpuPathIndex >= 0) {
            int val = readGpuFromPath(GPU_PATHS[gpuPathIndex]);
            if (val >= 0) return val;
        }
        return -1;
    }

    private int readGpuFromPath(String file) {
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line = br.readLine();
            if (line == null) return -1;
            line = line.trim();
            if (line.isEmpty()) return -1;
            // Format "busy total" (gpubusy Adreno)
            String[] parts = line.split("\\s+");
            if (parts.length >= 2 && file.endsWith("gpubusy")) {
                long busy = Long.parseLong(parts[0]);
                long total = Long.parseLong(parts[1]);
                if (total <= 0) return -1;
                return Math.max(0, Math.min(100, (int) Math.round(100.0 * busy / total)));
            }
            // Format persen langsung ("42 %" atau "42")
            String num = parts[0].replaceAll("[^0-9].*", "");
            if (num.isEmpty()) return -1;
            return Math.max(0, Math.min(100, Integer.parseInt(num)));
        } catch (Throwable t) {
            return -1;
        }
    }

    private int readSystemCpu() {
        if (sysCpuProbed && !sysCpuReadable) return -1;
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/stat"))) {
            String line = br.readLine();
            if (line == null || !line.startsWith("cpu ")) {
                sysCpuProbed = true;
                sysCpuReadable = false;
                return -1;
            }
            sysCpuProbed = true;
            sysCpuReadable = true;
            String[] p = line.trim().split("\\s+");
            if (p.length < 5) return -1;
            long total = 0;
            for (int i = 1; i < p.length; i++) total += Long.parseLong(p[i]);
            long idle = Long.parseLong(p[4]) + (p.length > 5 ? Long.parseLong(p[5]) : 0);
            long busy = total - idle;
            int res = -1;
            if (prevSysTotal >= 0 && total > prevSysTotal) {
                res = Math.max(0, Math.min(100,
                        (int) Math.round(100.0 * (busy - prevSysBusy) / (total - prevSysTotal))));
            }
            prevSysTotal = total;
            prevSysBusy = busy;
            return res;
        } catch (Throwable t) {
            sysCpuProbed = true;
            sysCpuReadable = false;
            return -1;
        }
    }

    private int readProcessCpu() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/stat"))) {
            String line = br.readLine();
            if (line == null) return -1;
            int close = line.lastIndexOf(')');
            if (close < 0 || close + 2 >= line.length()) return -1;
            String[] p = line.substring(close + 2).trim().split("\\s+");
            if (p.length < 13) return -1;
            long ticks = Long.parseLong(p[11]) + Long.parseLong(p[12]);
            long now = SystemClock.elapsedRealtime();
            int res = -1;
            if (prevProcTicks >= 0 && now > prevProcWallMs && ticks >= prevProcTicks) {
                double dSec = (now - prevProcWallMs) / 1000.0;
                double dTicks = ticks - prevProcTicks;
                double pct = 100.0 * dTicks / (dSec * clkTck * numCores);
                res = Math.max(0, Math.min(100, (int) Math.round(pct)));
            }
            prevProcTicks = ticks;
            prevProcWallMs = now;
            return res;
        } catch (Throwable t) {
            return -1;
        }
    }

    private int readCpuFreqPercent() {
        if (!cpuFreqProbed) {
            cpuFreqProbed = true;
            cpuMaxKhz = new int[numCores];
            for (int i = 0; i < numCores; i++) {
                int max = readSingleInt("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
                if (max > 0) {
                    cpuMaxKhz[i] = max;
                    cpuFreqReadable = true;
                }
            }
        }
        if (!cpuFreqReadable || cpuMaxKhz == null) return -1;
        double sum = 0;
        int count = 0;
        for (int i = 0; i < numCores; i++) {
            if (cpuMaxKhz[i] <= 0) continue;
            int cur = readSingleInt("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            if (cur > 0) {
                sum += Math.min(1.0, (double) cur / cpuMaxKhz[i]);
                count++;
            }
        }
        return count > 0 ? Math.max(0, Math.min(100, (int) Math.round(100.0 * sum / count))) : -1;
    }

    private int readSingleInt(String file) {
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line = br.readLine();
            return line == null ? -1 : Integer.parseInt(line.trim());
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
