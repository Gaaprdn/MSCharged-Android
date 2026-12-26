package id.uji.recharged;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import org.libsdl.app.SDLActivity;

public final class TouchControlsOverlay extends View {
    private static final int STICK_W = KeyEvent.KEYCODE_W;
    private static final int STICK_A = KeyEvent.KEYCODE_A;
    private static final int STICK_S = KeyEvent.KEYCODE_S;
    private static final int STICK_D = KeyEvent.KEYCODE_D;

    private static final float REF_W = 1492f, REF_H = 672f;
    private static final float STICK_X = 162.5f, STICK_Y = 490.5f, STICK_RADIUS = 100f, KNOB_HALF = 58.5f;

    private static final String PREFS = "mscharged_touch";
    private static final String KEY_OPACITY = "opacity";
    private static final int DEFAULT_OPACITY = 65; // Default 65% sesuai permintaan
    private static final long PAD_LONG_PRESS_MS = 500L;

    private static final int SEL_NONE = -2;
    private static final int SEL_STICK = -1;

    private static final class Btn {
        final String icon;
        final int key;
        final float x, y, radius;
        final boolean right, isToggle;
        float cx, cy, r;
        float customFx = -1f, customFy = -1f; // posisi relatif layar jika sudah digeser
        float sizeMul = 1.0f;                  // pengali ukuran 0.5 .. 1.8
        boolean down;
        Bitmap bitmap;

        Btn(String icon, int key, float x, float y, float radius, boolean right, boolean isToggle) {
            this.icon = icon; this.key = key;
            this.x = x; this.y = y; this.radius = radius;
            this.right = right; this.isToggle = isToggle;
        }
    }

    private final Btn[] buttons = new Btn[] {
        new Btn("menu",  KeyEvent.KEYCODE_F1,         89.5f,   67.5f,  45.5f, false, false),
        new Btn("pad",   -1,                          1283f,   67f,    42f,   true,  true),
        new Btn("pause", KeyEvent.KEYCODE_Z,          1402.5f, 67.5f,  45.5f, true,  false),
        new Btn("a",     KeyEvent.KEYCODE_ENTER,      1253.5f, 523.5f, 69.5f, true,  false),
        new Btn("b",     KeyEvent.KEYCODE_ESCAPE,     1372f,   402f,   70.5f, true,  false),
        new Btn("c",     KeyEvent.KEYCODE_C,          1379f,   218.5f, 53.5f, true,  false),
        new Btn("z",     KeyEvent.KEYCODE_V,          1252.5f, 282f,   53.5f, true,  false),
        new Btn("skill", KeyEvent.KEYCODE_DPAD_UP,    1133.5f, 402f,   54f,   true,  false),
        new Btn("hit",   KeyEvent.KEYCODE_E,          1044.5f, 537.5f, 55.5f, true,  false),
        new Btn("sw",    KeyEvent.KEYCODE_Q,          1388f,   578f,   53f,   true,  false),
    };

    private final SharedPreferences prefs;
    private int opacity = DEFAULT_OPACITY; // 10..100
    private float stickFx = -1f, stickFy = -1f;
    private float stickSizeMul = 1.0f;

    private Bitmap stickBase, stickKnob;
    private float scale = 1f;
    private final RectF dst = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean controlsVisible = true;
    private boolean inMatch = false;
    private boolean menuOpen = false;
    private boolean goalieSave = false; // strike mode: kiper menangkap bola
    private boolean menuMouseDown = false;
    private boolean polling = false;
    private boolean editMode = false;
    private int selected = SEL_NONE;
    private int dragTarget = SEL_NONE;
    private float dragOffsetX, dragOffsetY;

    private static final long STATE_POLL_MS = 60L;
    private final Runnable statePollTask = new Runnable() {
        @Override public void run() {
            if (!polling) return;
            boolean dirty = false;
            if (NativeBridge.takeUnlockRequest()) {
                releaseAll();
                UnlockDialog.show(getContext());
            }
            if (NativeBridge.takeDevRequest()) {
                releaseAll();
                DevDialog.show(getContext());
            }
            if (NativeBridge.takeLayoutEditRequest()) {
                releaseAll();
                editMode = true;
                selected = 3; // Default pilih tombol A
                dirty = true;
            }
            boolean nextInMatch = NativeBridge.isInMatch();
            boolean nextMenuOpen = NativeBridge.isMenuOpen();
            boolean nextGoalieSave = NativeBridge.isGoalieSave();
            if (nextGoalieSave != goalieSave) {
                goalieSave = nextGoalieSave;
                if (!editMode) releaseAll(); // lepas stik/tombol yang masih ditahan
                dirty = true;
            }
            if (nextInMatch != inMatch || nextMenuOpen != menuOpen) {
                boolean wasMenuOpen = menuOpen;
                inMatch = nextInMatch;
                menuOpen = nextMenuOpen;
                if (!editMode && (menuOpen || !inMatch || wasMenuOpen)) {
                    releaseAll();
                }
                dirty = true;
            }
            if (dirty) invalidate();
            postDelayed(this, STATE_POLL_MS);
        }
    };

    private final RectF[] toolRects = new RectF[6];
    private final String[] toolLabels = {"UKUR-", "UKUR+", "OPAC-", "OPAC+", "RESET", "SIMPAN"};

    private float stickCx, stickCy, stickR, stickX, stickY;
    private int stickPointerId = -1;
    private int padPointerId = -1;
    private boolean padLongPressed = false;
    private final Runnable padLongPressTask = () -> {
        if (padPointerId != -1 && !editMode) {
            padLongPressed = true;
            padPointerId = -1;
            showPadMenu();
        }
    };

    private int cursorPointerId = -1;
    private float cursorDownX, cursorDownY, cursorLastX, cursorLastY;
    private long cursorDownTime;
    private boolean cursorDragged;
    private final Runnable releaseClick = () -> sendMouse(0, MotionEvent.ACTION_UP, cursorLastX, cursorLastY);
    private boolean wDown, aDown, sDown, dDown;
    // Saat strike mode tombol A tersembunyi, jadi ketukan layar menggantikannya.
    private final Runnable saveRelease = () -> sendKey(KeyEvent.KEYCODE_ENTER, false);
    private final Runnable savePress = () -> {
        sendKey(KeyEvent.KEYCODE_ENTER, true);
        postDelayed(saveRelease, 80L);
    };
    private final int[] btnPointer = new int[buttons.length];

    public TouchControlsOverlay(Context ctx) {
        super(ctx);
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (Btn b : buttons) b.bitmap = load(ctx, b.icon);
        stickBase = load(ctx, "stick_base");
        stickKnob = load(ctx, "stick_knob");
        for (int i = 0; i < btnPointer.length; i++) btnPointer[i] = -1;
        for (int i = 0; i < toolRects.length; i++) toolRects[i] = new RectF();

        ring.setStyle(Paint.Style.STROKE);
        barText.setColor(Color.WHITE);
        barText.setTextAlign(Paint.Align.CENTER);
        barText.setTypeface(Typeface.DEFAULT_BOLD);

        loadPrefs();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!polling) {
            polling = true;
            post(statePollTask);
        }
    }

    @Override protected void onDetachedFromWindow() {
        polling = false;
        removeCallbacks(statePollTask);
        super.onDetachedFromWindow();
    }

    public void releaseBitmaps() {
        polling = false;
        removeCallbacks(statePollTask);
        releaseAll();
        for (Btn b : buttons) {
            if (b.bitmap != null && !b.bitmap.isRecycled()) {
                b.bitmap.recycle();
                b.bitmap = null;
            }
        }
        if (stickBase != null && !stickBase.isRecycled()) {
            stickBase.recycle();
            stickBase = null;
        }
        if (stickKnob != null && !stickKnob.isRecycled()) {
            stickKnob.recycle();
            stickKnob = null;
        }
    }

    private boolean isButtonVisible(Btn b) {
        if (editMode) return true;
        if (menuOpen || goalieSave) return false;
        if (!inMatch) return "menu".equals(b.icon);
        return controlsVisible || b.isToggle || "menu".equals(b.icon) || "pause".equals(b.icon);
    }

    private boolean isStickVisible() {
        return editMode || (!menuOpen && !goalieSave && inMatch && controlsVisible);
    }

    private static Bitmap load(Context ctx, String name) {
        try (InputStream in = ctx.getAssets().open("touch/" + name + ".png")) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            android.util.Log.e("Recharged", "skin " + name, e);
            return null;
        }
    }

    private void loadPrefs() {
        opacity = Math.max(10, Math.min(100, prefs.getInt(KEY_OPACITY, DEFAULT_OPACITY)));
        stickFx = prefs.getFloat("stick_fx", -1f);
        stickFy = prefs.getFloat("stick_fy", -1f);
        stickSizeMul = clampSize(prefs.getFloat("stick_sz", 1.0f));
        for (Btn b : buttons) {
            b.customFx = prefs.getFloat(b.icon + "_fx", -1f);
            b.customFy = prefs.getFloat(b.icon + "_fy", -1f);
            b.sizeMul = clampSize(prefs.getFloat(b.icon + "_sz", 1.0f));
        }
    }

    private void savePrefs() {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putInt(KEY_OPACITY, opacity);
        ed.putFloat("stick_fx", stickFx);
        ed.putFloat("stick_fy", stickFy);
        ed.putFloat("stick_sz", stickSizeMul);
        for (Btn b : buttons) {
            ed.putFloat(b.icon + "_fx", b.customFx);
            ed.putFloat(b.icon + "_fy", b.customFy);
            ed.putFloat(b.icon + "_sz", b.sizeMul);
        }
        ed.apply();
    }

    private void resetLayout() {
        opacity = DEFAULT_OPACITY;
        stickFx = -1f; stickFy = -1f; stickSizeMul = 1.0f;
        for (Btn b : buttons) {
            b.customFx = -1f; b.customFy = -1f; b.sizeMul = 1.0f;
        }
        prefs.edit().clear().putInt(KEY_OPACITY, DEFAULT_OPACITY).apply();
        applyLayout(getWidth(), getHeight());
        invalidate();
        Toast.makeText(getContext(), "Layout direset (transparansi 65%)", Toast.LENGTH_SHORT).show();
    }

    private static float clampSize(float v) {
        return Math.max(0.5f, Math.min(1.8f, v));
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applyLayout(w, h);
    }

    private void applyLayout(int w, int h) {
        if (w <= 0 || h <= 0) return;
        scale = Math.min(h / REF_H, w / 1200f);

        stickR = STICK_RADIUS * scale * stickSizeMul;
        if (stickFx >= 0f && stickFy >= 0f) {
            stickCx = stickFx * w;
            stickCy = stickFy * h;
        } else {
            stickCx = STICK_X * scale;
            stickCy = h - (REF_H - STICK_Y) * scale;
        }
        stickX = stickCx;
        stickY = stickCy;

        for (Btn b : buttons) {
            b.r = b.radius * scale * b.sizeMul;
            if (b.customFx >= 0f && b.customFy >= 0f) {
                b.cx = b.customFx * w;
                b.cy = b.customFy * h;
            } else {
                b.cx = b.right ? w - (REF_W - b.x) * scale : b.x * scale;
                b.cy = b.y < 100f ? b.y * scale : h - (REF_H - b.y) * scale;
            }
        }
        layoutToolbar(w, h);
    }

    private void layoutToolbar(int w, int h) {
        float bh = Math.max(44f, h * 0.088f);
        float bw = Math.min(w * 0.125f, bh * 2.15f);
        float gap = Math.max(6f, h * 0.012f);
        float totalW = bw * toolRects.length + gap * (toolRects.length - 1);
        float x = (w - totalW) * 0.5f;
        float y = h * 0.145f;
        for (int i = 0; i < toolRects.length; i++) {
            toolRects[i].set(x, y, x + bw, y + bh);
            x += bw + gap;
        }
    }

    private void drawSkin(Canvas canvas, Bitmap bitmap, float cx, float cy, float half) {
        if (bitmap == null) return;
        dst.set(cx - half, cy - half, cx + half, cy + half);
        canvas.drawBitmap(bitmap, null, dst, image);
    }

    @Override protected void onDraw(Canvas canvas) {
        int alpha255 = editMode ? Math.max(115, Math.round(opacity * 2.55f)) : Math.round(opacity * 2.55f);
        int bgAlpha = Math.round(0x26 * (alpha255 / 255f));
        image.setAlpha(alpha255);

        if (editMode) {
            fill.setColor(0x44000000);
            canvas.drawRect(0, 0, getWidth(), getHeight(), fill);
        }

        for (int i = 0; i < buttons.length; i++) {
            Btn b = buttons[i];
            if (!isButtonVisible(b)) continue;
            fill.setColor(b.down ? 0x88FFFFFF : (bgAlpha << 24));
            canvas.drawCircle(b.cx, b.cy, b.r, fill);
            float half = b.bitmap == null ? b.r : b.bitmap.getWidth() * 0.5f * scale * b.sizeMul;
            drawSkin(canvas, b.bitmap, b.cx, b.cy, half);

            if (editMode) {
                boolean isSel = (selected == i);
                ring.setColor(isSel ? 0xFFFFD84D : 0x88FFFFFF);
                ring.setStrokeWidth(isSel ? 4.5f : 2.2f);
                canvas.drawCircle(b.cx, b.cy, b.r + 3f, ring);
            }
        }

        if (isStickVisible()) {
            fill.setColor(bgAlpha << 24);
            canvas.drawCircle(stickCx, stickCy, stickR, fill);
            float baseHalf = stickBase == null ? stickR : stickBase.getWidth() * 0.5f * scale * stickSizeMul;
            drawSkin(canvas, stickBase, stickCx, stickCy, baseHalf);
            if (!editMode && stickPointerId >= 0) {
                fill.setColor(Math.round(0x66 * (alpha255 / 255f)) << 24 | 0x00FFFFFF);
                canvas.drawCircle(stickX, stickY, KNOB_HALF * scale * stickSizeMul * 0.85f, fill);
            }
            drawSkin(canvas, stickKnob, stickX, stickY, KNOB_HALF * scale * stickSizeMul);

            if (editMode) {
                boolean isSel = (selected == SEL_STICK);
                ring.setColor(isSel ? 0xFFFFD84D : 0x88FFFFFF);
                ring.setStrokeWidth(isSel ? 4.5f : 2.2f);
                canvas.drawCircle(stickCx, stickCy, stickR + 3f, ring);
            }
        }

        if (editMode) {
            drawToolbar(canvas);
        }
        image.setAlpha(255);
    }

    private void drawToolbar(Canvas canvas) {
        float h = getHeight();
        float infoY = toolRects[0].bottom + h * 0.045f;
        barText.setTextSize(Math.max(18f, h * 0.032f));
        String selName = selected == SEL_STICK ? "ANALOG"
                : (selected >= 0 ? buttons[selected].icon.toUpperCase() : "PILIH TOMBOL");
        int selPct = selected == SEL_STICK ? Math.round(stickSizeMul * 100f)
                : (selected >= 0 ? Math.round(buttons[selected].sizeMul * 100f) : 100);
        String info = "MODE EDIT  •  " + selName + " (" + selPct + "%)  •  Transparansi: " + opacity + "%";
        canvas.drawText(info, getWidth() * 0.5f, infoY, barText);

        barText.setTextSize(Math.max(16f, h * 0.028f));
        for (int i = 0; i < toolRects.length; i++) {
            RectF r = toolRects[i];
            int color = (i == 5) ? 0xEE22A84A : (i == 4 ? 0xEED93B3B : 0xEE262A33);
            barBg.setColor(color);
            canvas.drawRoundRect(r, r.height() * 0.35f, r.height() * 0.35f, barBg);
            ring.setColor(i == 5 ? 0xFF8CFFAC : 0xAAFFFFFF);
            ring.setStrokeWidth(2f);
            canvas.drawRoundRect(r, r.height() * 0.35f, r.height() * 0.35f, ring);
            Paint.FontMetrics fm = barText.getFontMetrics();
            float ty = r.centerY() - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(toolLabels[i], r.centerX(), ty, barText);
        }
    }

    private void showPadMenu() {
        final String[] items = {
                "Edit Layout (Geser & Ubah Ukuran)",
                "Transparansi (" + opacity + "%)",
                controlsVisible ? "Sembunyikan Tombol" : "Tampilkan Tombol",
                "Reset Layout (Default 65%)"
        };
        try {
            new AlertDialog.Builder(getContext())
                    .setTitle("Pengaturan Tombol")
                    .setItems(items, (d, which) -> {
                        if (which == 0) {
                            releaseAll();
                            editMode = true;
                            selected = 3; // Default pilih tombol A
                            invalidate();
                        } else if (which == 1) {
                            showOpacityDialog();
                        } else if (which == 2) {
                            controlsVisible = !controlsVisible;
                            if (!controlsVisible) releaseAll();
                            invalidate();
                        } else if (which == 3) {
                            resetLayout();
                        }
                    })
                    .show();
        } catch (Throwable ignored) {}
    }

    private void showOpacityDialog() {
        Context ctx = getContext();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 32, 48, 16);

        TextView label = new TextView(ctx);
        label.setText("Transparansi Tombol: " + opacity + "%");
        box.addView(label);

        SeekBar sb = new SeekBar(ctx);
        sb.setMax(90); // 10%..100%
        sb.setProgress(Math.max(0, opacity - 10));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                opacity = 10 + p;
                label.setText("Transparansi Tombol: " + opacity + "%");
                invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
        });
        box.addView(sb);

        new AlertDialog.Builder(ctx)
                .setTitle("Transparansi Tombol")
                .setView(box)
                .setPositiveButton("SIMPAN", (d, w) -> savePrefs())
                .setNeutralButton("DEFAULT 65%", (d, w) -> {
                    opacity = DEFAULT_OPACITY;
                    savePrefs();
                    invalidate();
                })
                .show();
    }

    private boolean handleEditTouch(MotionEvent e) {
        int action = e.getActionMasked();
        float x = e.getX(), y = e.getY();
        int w = getWidth(), h = getHeight();

        if (action == MotionEvent.ACTION_DOWN) {
            for (int i = 0; i < toolRects.length; i++) {
                if (toolRects[i].contains(x, y)) {
                    handleToolbarClick(i);
                    return true;
                }
            }
            int hit = SEL_NONE;
            double best = 1.35;
            for (int i = 0; i < buttons.length; i++) {
                double d = Math.hypot(x - buttons[i].cx, y - buttons[i].cy) / Math.max(1f, buttons[i].r);
                if (d <= best) { best = d; hit = i; }
            }
            if (Math.hypot(x - stickCx, y - stickCy) <= stickR * 1.35f && hit == SEL_NONE) {
                hit = SEL_STICK;
            }
            if (hit != SEL_NONE) {
                selected = hit;
                dragTarget = hit;
                if (hit == SEL_STICK) {
                    dragOffsetX = stickCx - x;
                    dragOffsetY = stickCy - y;
                } else {
                    dragOffsetX = buttons[hit].cx - x;
                    dragOffsetY = buttons[hit].cy - y;
                }
                invalidate();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && dragTarget != SEL_NONE) {
            float nx = Math.max(24f, Math.min(w - 24f, x + dragOffsetX));
            float ny = Math.max(24f, Math.min(h - 24f, y + dragOffsetY));
            if (dragTarget == SEL_STICK) {
                stickCx = stickX = nx;
                stickCy = stickY = ny;
                stickFx = nx / Math.max(1f, w);
                stickFy = ny / Math.max(1f, h);
            } else {
                Btn b = buttons[dragTarget];
                b.cx = nx; b.cy = ny;
                b.customFx = nx / Math.max(1f, w);
                b.customFy = ny / Math.max(1f, h);
            }
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragTarget = SEL_NONE;
            savePrefs();
            return true;
        }
        return true;
    }

    private void handleToolbarClick(int idx) {
        if (idx == 0) { // UKUR-
            adjustSelectedSize(-0.10f);
        } else if (idx == 1) { // UKUR+
            adjustSelectedSize(+0.10f);
        } else if (idx == 2) { // OPAC-
            opacity = Math.max(10, opacity - 5);
            savePrefs();
            invalidate();
        } else if (idx == 3) { // OPAC+
            opacity = Math.min(100, opacity + 5);
            savePrefs();
            invalidate();
        } else if (idx == 4) { // RESET
            resetLayout();
        } else if (idx == 5) { // SIMPAN
            savePrefs();
            editMode = false;
            dragTarget = SEL_NONE;
            invalidate();
            Toast.makeText(getContext(), "Layout tombol disimpan", Toast.LENGTH_SHORT).show();
        }
    }

    private void adjustSelectedSize(float delta) {
        if (selected == SEL_STICK) {
            stickSizeMul = clampSize(stickSizeMul + delta);
        } else if (selected >= 0) {
            buttons[selected].sizeMul = clampSize(buttons[selected].sizeMul + delta);
        }
        applyLayout(getWidth(), getHeight());
        savePrefs();
        invalidate();
    }

    private static void sendKey(int keyCode, boolean down) {
        if (keyCode < 0) return;
        try {
            if (down) SDLActivity.onNativeKeyDown(keyCode);
            else SDLActivity.onNativeKeyUp(keyCode);
        } catch (Throwable t) {
            android.util.Log.e("Recharged", "sendKey " + keyCode, t);
        }
    }

    private static void sendMouse(int buttonState, int action, float x, float y) {
        try {
            SDLActivity.onNativeMouse(buttonState, action, x, y, false);
        } catch (Throwable t) {
            android.util.Log.e("Recharged", "sendMouse " + action, t);
        }
    }

    private void updateStick(float x, float y) {
        float dx = x - stickCx, dy = y - stickCy;
        float dist = (float) Math.hypot(dx, dy);
        if (dist > stickR) {
            dx = dx * stickR / dist;
            dy = dy * stickR / dist;
        }
        stickX = stickCx + dx;
        stickY = stickCy + dy;
        float nx = stickR > 0 ? dx / stickR : 0f;
        float ny = stickR > 0 ? dy / stickR : 0f;
        setStickKeys(ny < -0.25f, nx < -0.25f, ny > 0.25f, nx > 0.25f);
    }

    private void setStickKeys(boolean w, boolean a, boolean s, boolean d) {
        if (w != wDown) { wDown = w; sendKey(STICK_W, w); }
        if (a != aDown) { aDown = a; sendKey(STICK_A, a); }
        if (s != sDown) { sDown = s; sendKey(STICK_S, s); }
        if (d != dDown) { dDown = d; sendKey(STICK_D, d); }
    }

    private void releaseAll() {
        removeCallbacks(releaseClick);
        removeCallbacks(padLongPressTask);
        removeCallbacks(savePress);
        removeCallbacks(saveRelease);
        saveRelease.run();
        padPointerId = -1;
        if (cursorPointerId != -1 || menuMouseDown) {
            cursorPointerId = -1;
            menuMouseDown = false;
            sendMouse(0, MotionEvent.ACTION_UP, cursorLastX, cursorLastY);
        }
        stickPointerId = -1;
        stickX = stickCx; stickY = stickCy;
        setStickKeys(false, false, false, false);
        for (int i = 0; i < buttons.length; i++) {
            btnPointer[i] = -1;
            if (buttons[i].down) {
                buttons[i].down = false;
                sendKey(buttons[i].key, false);
            }
        }
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (editMode) return handleEditTouch(e);

        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        if (action == MotionEvent.ACTION_CANCEL) { releaseAll(); return true; }

        if (menuOpen) {
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                if (cursorPointerId == -1) {
                    cursorPointerId = e.getPointerId(idx);
                    cursorLastX = e.getX(idx);
                    cursorLastY = e.getY(idx);
                    menuMouseDown = true;
                    sendMouse(0, MotionEvent.ACTION_HOVER_MOVE, cursorLastX, cursorLastY);
                    sendMouse(MotionEvent.BUTTON_PRIMARY, MotionEvent.ACTION_DOWN, cursorLastX, cursorLastY);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    if (e.getPointerId(i) == cursorPointerId) {
                        cursorLastX = e.getX(i);
                        cursorLastY = e.getY(i);
                        sendMouse(MotionEvent.BUTTON_PRIMARY, MotionEvent.ACTION_MOVE, cursorLastX, cursorLastY);
                        break;
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                if (e.getPointerId(idx) == cursorPointerId) {
                    cursorLastX = e.getX(idx);
                    cursorLastY = e.getY(idx);
                    cursorPointerId = -1;
                    menuMouseDown = false;
                    sendMouse(0, MotionEvent.ACTION_UP, cursorLastX, cursorLastY);
                }
                return true;
            }
            return true;
        }

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int pid = e.getPointerId(idx);
            float x = e.getX(idx), y = e.getY(idx);
            int hit = -1;
            double best = 1.25;
            for (int i = 0; i < buttons.length; i++) {
                if (!isButtonVisible(buttons[i])) continue;
                double d = Math.hypot(x - buttons[i].cx, y - buttons[i].cy) / Math.max(1f, buttons[i].r);
                if (d <= best) { best = d; hit = i; }
            }
            if (hit >= 0) {
                Btn b = buttons[hit];
                if (b.isToggle) {
                    padPointerId = pid;
                    padLongPressed = false;
                    removeCallbacks(padLongPressTask);
                    postDelayed(padLongPressTask, PAD_LONG_PRESS_MS);
                    return true;
                }
                btnPointer[hit] = pid;
                if (!b.down) { b.down = true; sendKey(b.key, true); }
                invalidate();
                return true;
            }
            if (isStickVisible() && stickPointerId == -1 && Math.hypot(x - stickCx, y - stickCy) <= stickR * 1.45f) {
                stickPointerId = pid;
                updateStick(x, y);
                invalidate();
                return true;
            }
            if (cursorPointerId == -1) {
                cursorPointerId = pid;
                cursorDownX = cursorLastX = x;
                cursorDownY = cursorLastY = y;
                cursorDownTime = e.getEventTime();
                cursorDragged = false;
                sendMouse(0, MotionEvent.ACTION_HOVER_MOVE, x, y);
                return true;
            }
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            boolean handled = false;
            float dragThreshold = Math.max(18f, getHeight() * 0.025f);
            for (int i = 0; i < e.getPointerCount(); i++) {
                int pid = e.getPointerId(i);
                if (pid == stickPointerId) {
                    updateStick(e.getX(i), e.getY(i));
                    handled = true;
                } else if (pid == cursorPointerId) {
                    float x = e.getX(i), y = e.getY(i);
                    cursorLastX = x; cursorLastY = y;
                    if (!cursorDragged && Math.hypot(x - cursorDownX, y - cursorDownY) > dragThreshold) {
                        cursorDragged = true;
                    }
                    sendMouse(0, MotionEvent.ACTION_HOVER_MOVE, x, y);
                    handled = true;
                }
            }
            if (handled) invalidate();
            return handled || stickPointerId != -1 || cursorPointerId != -1;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            int pid = e.getPointerId(idx);
            boolean handled = false;
            if (pid == padPointerId) {
                removeCallbacks(padLongPressTask);
                padPointerId = -1;
                if (!padLongPressed) {
                    controlsVisible = !controlsVisible;
                    if (!controlsVisible) releaseAll();
                    invalidate();
                }
                return true;
            }
            if (pid == stickPointerId) {
                stickPointerId = -1;
                stickX = stickCx; stickY = stickCy;
                setStickKeys(false, false, false, false);
                handled = true;
            }
            if (pid == cursorPointerId) {
                float x = e.getX(idx), y = e.getY(idx);
                cursorLastX = x; cursorLastY = y;
                cursorPointerId = -1;
                sendMouse(0, MotionEvent.ACTION_HOVER_MOVE, x, y);
                if (goalieSave) {
                    removeCallbacks(savePress);
                    removeCallbacks(saveRelease);
                    saveRelease.run();
                    postDelayed(savePress, 50L); // tunggu pointer pindah dulu
                } else if (!cursorDragged && (e.getEventTime() - cursorDownTime) < 400L) {
                    removeCallbacks(releaseClick);
                    sendMouse(0, MotionEvent.ACTION_UP, x, y);
                    sendMouse(MotionEvent.BUTTON_PRIMARY, MotionEvent.ACTION_DOWN, x, y);
                    postDelayed(releaseClick, 60L);
                }
                handled = true;
            }
            for (int i = 0; i < buttons.length; i++) {
                if (btnPointer[i] == pid) {
                    btnPointer[i] = -1;
                    if (buttons[i].down) { buttons[i].down = false; sendKey(buttons[i].key, false); }
                    handled = true;
                }
            }
            if (handled) invalidate();
            return handled;
        }
        return false;
    }
}
