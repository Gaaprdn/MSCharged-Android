package id.uji.recharged;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import org.libsdl.app.SDLActivity;
public final class TouchControlsOverlay extends View {
    private static final int STICK_W = KeyEvent.KEYCODE_W;
    private static final int STICK_A = KeyEvent.KEYCODE_A;
    private static final int STICK_S = KeyEvent.KEYCODE_S;
    private static final int STICK_D = KeyEvent.KEYCODE_D;
    private static final class Btn {
        final String label;
        final int key;
        final float fx, fy, fr;
        final int color;
        final boolean isToggle;
        float cx, cy, r;
        boolean down;
        Btn(String label, int key, float fx, float fy, float fr, int color, boolean isToggle) {
            this.label = label; this.key = key;
            this.fx = fx; this.fy = fy; this.fr = fr;
            this.color = color; this.isToggle = isToggle;
        }
    }
    private final Btn[] buttons = new Btn[] {
        // Top controls (always visible for toggle)
        new Btn("MENU",  KeyEvent.KEYCODE_F1,     0.06f, 0.10f, 0.065f, 0x99334155, false),
        new Btn("PAD",   -1,                      0.86f, 0.10f, 0.060f, 0x99475569, true),
        new Btn("PAUSE", KeyEvent.KEYCODE_Z,      0.94f, 0.10f, 0.065f, 0x99334155, false),
        // Right action buttons (Wii Remote + Nunchuk defaults in Recharged)
        new Btn("A",     KeyEvent.KEYCODE_ENTER,  0.84f, 0.78f, 0.105f, 0xAA16A34A, false),
        new Btn("B",     KeyEvent.KEYCODE_ESCAPE, 0.92f, 0.60f, 0.105f, 0xAADC2626, false),
        new Btn("C",     KeyEvent.KEYCODE_C,      0.76f, 0.60f, 0.080f, 0xAACA8A04, false),
        new Btn("Z",     KeyEvent.KEYCODE_V,      0.84f, 0.42f, 0.080f, 0xAA2563EB, false),
        new Btn("HIT",   KeyEvent.KEYCODE_E,      0.70f, 0.80f, 0.082f, 0xAAEA580C, false),
        new Btn("SW",    KeyEvent.KEYCODE_Q,      0.93f, 0.86f, 0.068f, 0xAA7C3AED, false),
        // Compact D-pad (deke / slide tackle)
        new Btn("▲",     KeyEvent.KEYCODE_DPAD_UP,    0.26f, 0.64f, 0.055f, 0x88475569, false),
        new Btn("▼",     KeyEvent.KEYCODE_DPAD_DOWN,  0.26f, 0.86f, 0.055f, 0x88475569, false),
        new Btn("◀",     KeyEvent.KEYCODE_DPAD_LEFT,  0.21f, 0.75f, 0.055f, 0x88475569, false),
        new Btn("▶",     KeyEvent.KEYCODE_DPAD_RIGHT, 0.31f, 0.75f, 0.055f, 0x88475569, false),
    };
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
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
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(0xAAFFFFFF);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        for (int i = 0; i < btnPointer.length; i++) btnPointer[i] = -1;
    }
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        stickCx = w * 0.11f;
        stickCy = h * 0.73f;
        stickR = h * 0.15f;
        stickX = stickCx;
        stickY = stickCy;
        stroke.setStrokeWidth(Math.max(2f, h * 0.004f));
        for (Btn b : buttons) {
            b.cx = w * b.fx;
            b.cy = h * b.fy;
            b.r = h * b.fr;
        }
    }
    @Override protected void onDraw(Canvas canvas) {
        for (int i = 0; i < buttons.length; i++) {
            Btn b = buttons[i];
            if (!controlsVisible && !b.isToggle) continue;
            fill.setColor(b.down ? 0xDDFFFFFF : b.color);
            canvas.drawCircle(b.cx, b.cy, b.r, fill);
            canvas.drawCircle(b.cx, b.cy, b.r, stroke);
            text.setColor(b.down ? Color.BLACK : Color.WHITE);
            text.setTextSize(b.r * (b.label.length() > 2 ? 0.56f : 0.78f));
            Paint.FontMetrics fm = text.getFontMetrics();
            float ty = b.cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(b.label, b.cx, ty, text);
        }
        if (controlsVisible) {
            fill.setColor(0x55334155);
            canvas.drawCircle(stickCx, stickCy, stickR, fill);
            canvas.drawCircle(stickCx, stickCy, stickR, stroke);
            fill.setColor(stickPointerId >= 0 ? 0xCCFFFFFF : 0xAAFFFFFF);
            canvas.drawCircle(stickX, stickY, stickR * 0.40f, fill);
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
            for (int i = 0; i < buttons.length; i++) {
                Btn b = buttons[i];
                if (!controlsVisible && !b.isToggle) continue;
                if (Math.hypot(x - b.cx, y - b.cy) <= b.r * 1.25f) {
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
