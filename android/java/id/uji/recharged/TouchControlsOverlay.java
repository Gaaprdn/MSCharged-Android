package id.uji.recharged;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.io.InputStream;
import org.libsdl.app.SDLActivity;
public final class TouchControlsOverlay extends View {
    private static final int STICK_W = KeyEvent.KEYCODE_W;
    private static final int STICK_A = KeyEvent.KEYCODE_A;
    private static final int STICK_S = KeyEvent.KEYCODE_S;
    private static final int STICK_D = KeyEvent.KEYCODE_D;
    // Ukuran gambar acuan skin; posisi tombol di bawah diambil dari gambar itu.
    private static final float REF_W = 1492f, REF_H = 672f;
    private static final float STICK_X = 164f, STICK_Y = 490.5f, STICK_RADIUS = 103f, KNOB_HALF = 58.5f;
    private static final class Btn {
        final String icon;
        final int key;
        final float x, y, radius;
        final boolean right, isToggle;
        float cx, cy, r;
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
        new Btn("a",     KeyEvent.KEYCODE_ENTER,      1253.5f, 524f,   72.5f, true,  false),
        new Btn("b",     KeyEvent.KEYCODE_ESCAPE,     1372.5f, 403f,   72.5f, true,  false),
        new Btn("c",     KeyEvent.KEYCODE_C,          1133.5f, 403.5f, 55.5f, true,  false),
        new Btn("z",     KeyEvent.KEYCODE_V,          1253.5f, 282.5f, 55.5f, true,  false),
        new Btn("hit",   KeyEvent.KEYCODE_E,          1044.5f, 537.5f, 56.5f, true,  false),
        new Btn("sw",    KeyEvent.KEYCODE_Q,          1387.5f, 578f,   47.5f, true,  false),
        new Btn("up",    KeyEvent.KEYCODE_DPAD_UP,    388f,    430f,   39f,   false, false),
        new Btn("down",  KeyEvent.KEYCODE_DPAD_DOWN,  388f,    578f,   39f,   false, false),
        new Btn("left",  KeyEvent.KEYCODE_DPAD_LEFT,  313.5f,  504f,   39f,   false, false),
        new Btn("right", KeyEvent.KEYCODE_DPAD_RIGHT, 462.5f,  504f,   39f,   false, false),
    };
    private Bitmap stickBase, stickKnob;
    private float scale = 1f;
    private final RectF dst = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private boolean controlsVisible = true;
    private float stickCx, stickCy, stickR, stickX, stickY;
    private int stickPointerId = -1;
    private int cursorPointerId = -1;
    private float cursorDownX, cursorDownY, cursorLastX, cursorLastY;
    private long cursorDownTime;
    private boolean cursorDragged;
    private final Runnable releaseClick = () -> sendMouse(0, MotionEvent.ACTION_UP, cursorLastX, cursorLastY);
    private boolean wDown, aDown, sDown, dDown;
    private final int[] btnPointer = new int[buttons.length];
    public TouchControlsOverlay(Context ctx) {
        super(ctx);
        for (Btn b : buttons) b.bitmap = load(ctx, b.icon);
        stickBase = load(ctx, "stick_base");
        stickKnob = load(ctx, "stick_knob");
        for (int i = 0; i < btnPointer.length; i++) btnPointer[i] = -1;
    }
    private static Bitmap load(Context ctx, String name) {
        try (InputStream in = ctx.getAssets().open("touch/" + name + ".png")) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            android.util.Log.e("Recharged", "skin " + name, e);
            return null;
        }
    }
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Kelompok kiri menempel ke tepi kiri, kelompok kanan ke tepi kanan.
        scale = Math.min(h / REF_H, w / 1200f);
        stickCx = STICK_X * scale;
        stickCy = h - (REF_H - STICK_Y) * scale;
        stickR = STICK_RADIUS * scale;
        stickX = stickCx;
        stickY = stickCy;
        for (Btn b : buttons) {
            b.cx = b.right ? w - (REF_W - b.x) * scale : b.x * scale;
            // Tombol baris atas menempel ke atas, sisanya ke bawah.
            b.cy = b.y < 100f ? b.y * scale : h - (REF_H - b.y) * scale;
            b.r = b.radius * scale;
        }
    }
    private void drawSkin(Canvas canvas, Bitmap bitmap, float cx, float cy, float half) {
        if (bitmap == null) return;
        dst.set(cx - half, cy - half, cx + half, cy + half);
        canvas.drawBitmap(bitmap, null, dst, image);
    }
    @Override protected void onDraw(Canvas canvas) {
        for (Btn b : buttons) {
            if (!controlsVisible && !b.isToggle) continue;
            // Alas tipis supaya garis putih tetap terlihat di lapangan yang terang.
            fill.setColor(b.down ? 0x88FFFFFF : 0x26000000);
            canvas.drawCircle(b.cx, b.cy, b.r, fill);
            // Gambar dipotong dengan jarak 2 piksel di luar lingkaran.
            float half = b.bitmap == null ? b.r : b.bitmap.getWidth() * 0.5f * scale;
            drawSkin(canvas, b.bitmap, b.cx, b.cy, half);
        }
        if (controlsVisible) {
            fill.setColor(0x26000000);
            canvas.drawCircle(stickCx, stickCy, stickR, fill);
            float baseHalf = stickBase == null ? stickR : stickBase.getWidth() * 0.5f * scale;
            drawSkin(canvas, stickBase, stickCx, stickCy, baseHalf);
            if (stickPointerId >= 0) {
                fill.setColor(0x66FFFFFF);
                canvas.drawCircle(stickX, stickY, KNOB_HALF * scale * 0.85f, fill);
            }
            drawSkin(canvas, stickKnob, stickX, stickY, KNOB_HALF * scale);
        }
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
        if (cursorPointerId != -1) {
            cursorPointerId = -1;
        }
        sendMouse(0, MotionEvent.ACTION_UP, cursorLastX, cursorLastY);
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
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        if (action == MotionEvent.ACTION_CANCEL) { releaseAll(); return true; }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int pid = e.getPointerId(idx);
            float x = e.getX(idx), y = e.getY(idx);
            // Jika area sentuh bertumpuk, pilih tombol yang paling dekat.
            int hit = -1;
            double best = 1.25;
            for (int i = 0; i < buttons.length; i++) {
                if (!controlsVisible && !buttons[i].isToggle) continue;
                double d = Math.hypot(x - buttons[i].cx, y - buttons[i].cy) / buttons[i].r;
                if (d <= best) { best = d; hit = i; }
            }
            if (hit >= 0) {
                    int i = hit;
                    Btn b = buttons[i];
                    if (b.isToggle) {
                        controlsVisible = !controlsVisible;
                        if (!controlsVisible) releaseAll();
                        invalidate();
                        return true;
                    }
                    btnPointer[i] = pid;
                    if (!b.down) { b.down = true; sendKey(b.key, true); }
                    invalidate();
                    return true;
            }
            if (controlsVisible && stickPointerId == -1 && Math.hypot(x - stickCx, y - stickCy) <= stickR * 1.45f) {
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
                    cursorLastX = x;
                    cursorLastY = y;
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
            if (pid == stickPointerId) {
                stickPointerId = -1;
                stickX = stickCx; stickY = stickCy;
                setStickKeys(false, false, false, false);
                handled = true;
            }
            if (pid == cursorPointerId) {
                float x = e.getX(idx), y = e.getY(idx);
                cursorLastX = x;
                cursorLastY = y;
                cursorPointerId = -1;
                sendMouse(0, MotionEvent.ACTION_HOVER_MOVE, x, y);
                if (!cursorDragged && (e.getEventTime() - cursorDownTime) < 400L) {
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
