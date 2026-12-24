package id.uji.recharged;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.Locale;

// MarioSplashScreen: adaptasi StreetScreen dari Street2-Android dengan skin Mario Strikers Charged.
// Menampilkan artwork assets/splash/bg_start.jpg fullscreen, teks opsional, banner update/notifikasi,
// pelat path folder + tombol SALIN, serta baris tombol bawah (GITHUB merah berbingkai emas,
// DONASI hijau berbingkai emas, dan tombol utama LANJUT oranye-merah berbingkai emas).
final class MarioSplashScreen {
    static final String GITHUB_URL = "https://github.com/Gaaprdn/MSCharged-Android";
    static final String DONATE_URL = "https://sociabuzz.com/prdnid";

    private static final float DH = 672f;

    static final int ICON_NONE = 0;
    static final int ICON_PLAY = 1;
    static final int ICON_GITHUB = 2;
    static final int ICON_HEART = 3;
    static final int ICON_DOWNLOAD = 4;
    static final int ICON_BACK = 5;

    private final Activity activity;
    private final Dialog dialog;
    private final float u;
    private final Typeface bold, medium;

    private CharSequence title = "";
    private CharSequence text = "";
    private boolean links = true;
    private CharSequence bannerTitle, bannerSub, bannerButton;
    private int bannerIcon = ICON_DOWNLOAD;
    private Runnable bannerRun, backRun, onDismiss;
    private CharSequence label1, label2, label3;
    private int icon1;
    private Runnable run1, run2, run3;
    private boolean dismissed;
    private boolean stays;
    private View first;
    private String pathText = "";
    private CharSequence pathCopy = "SALIN", pathCopied = "Lokasi folder disalin", tailText = "";

    private FrameLayout root;

    MarioSplashScreen(Activity activity) {
        this.activity = activity;
        int h = Math.min(
                activity.getResources().getDisplayMetrics().heightPixels,
                activity.getResources().getDisplayMetrics().widthPixels);
        u = Math.max(0.5f, h / DH);
        bold = face("fonts/Roboto-Bold.ttf", Typeface.DEFAULT_BOLD);
        medium = face("fonts/Roboto-Medium.ttf", Typeface.DEFAULT);

        dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setOnDismissListener(d -> {
            dismissed = true;
            if (onDismiss != null) onDismiss.run();
        });
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            if (Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                        ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(lp);
            }
        }
        dialog.setOnShowListener(d -> {
            hideBars();
            if (first != null) first.requestFocus();
        });
        dialog.setOnKeyListener((d, code, e) -> {
            if (code == KeyEvent.KEYCODE_BACK && backRun != null) {
                if (e.getAction() == KeyEvent.ACTION_UP) press(backRun);
                return true;
            }
            return false;
        });
    }

    MarioSplashScreen title(CharSequence t) { title = t == null ? "" : t; return this; }
    MarioSplashScreen text(CharSequence t) { text = t == null ? "" : t; return this; }
    MarioSplashScreen links(boolean on) { links = on; return this; }
    MarioSplashScreen stays(boolean on) { stays = on; return this; }
    MarioSplashScreen back(Runnable run) { backRun = run; return this; }
    MarioSplashScreen onDismiss(Runnable r) { onDismiss = r; return this; }

    MarioSplashScreen path(String p, CharSequence copyLabel, CharSequence copiedText, CharSequence tail) {
        pathText = p == null ? "" : p;
        pathCopy = copyLabel == null ? "SALIN" : copyLabel;
        pathCopied = copiedText == null ? "Lokasi folder disalin" : copiedText;
        tailText = tail == null ? "" : tail;
        return this;
    }

    MarioSplashScreen banner(CharSequence head, CharSequence sub, CharSequence button, int icon, Runnable run) {
        bannerTitle = head;
        bannerSub = sub;
        bannerButton = button;
        bannerIcon = icon;
        bannerRun = run;
        return this;
    }

    MarioSplashScreen primary(CharSequence label, int icon, Runnable run) {
        label1 = label;
        icon1 = icon;
        run1 = run;
        return this;
    }

    MarioSplashScreen secondary(CharSequence label, Runnable run) {
        label2 = label;
        run2 = run;
        return this;
    }

    MarioSplashScreen extra(CharSequence label, Runnable run) {
        label3 = label;
        run3 = run;
        return this;
    }

    boolean isShowing() {
        return dialog.isShowing();
    }

    MarioSplashScreen show() {
        build();
        dialog.setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        try {
            dialog.show();
        } catch (RuntimeException ignored) {}
        return this;
    }

    void dismiss() {
        if (dismissed) return;
        try {
            dialog.dismiss();
        } catch (RuntimeException ignored) {}
    }

    private void build() {
        first = null;
        root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);

        ImageView bg = new ImageView(activity);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap art = art("splash/bg_start.jpg");
        if (art != null) bg.setImageBitmap(art);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        // Scrim ringan hanya di bawah agar teks/banner tetap terbaca jelas namun karakter Mario tetap terang.
        View scrim = new View(activity);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x00000000, 0x08000000, 0x8A000000}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.BOTTOM);
        int side = (int) (46 * u);
        column.setPadding(side, (int) (26 * u), side, (int) (30 * u));
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        if (title.length() > 0) {
            TextView t = label(title, 34, 0xFFFFFFFF, bold);
            column.addView(t, lp(-2, -2, 0, 0, 0, 8));
        }
        if (text.length() > 0) {
            TextView d = label(text, 18, 0xFFF4ECDF, medium);
            d.setLineSpacing(0, 1.14f);
            d.setMaxWidth((int) (860 * u));
            column.addView(d, lp(-2, -2, 0, 0, 0, 16));
        }
        if (!pathText.isEmpty()) column.addView(pathView(), lp(-2, -2, 0, 0, 0, 10));
        if (tailText.length() > 0) {
            TextView tl = label(tailText, 17, 0xFFE6DACB, medium);
            tl.setMaxWidth((int) (860 * u));
            column.addView(tl, lp(-2, -2, 0, 0, 0, 16));
        }
        if (bannerTitle != null) column.addView(banner(), lp(-1, -2, 0, 0, 0, 16));
        column.addView(bottomRow(), lp(-1, -2, 0, 0, 0, 0));

        if (backRun != null) {
            ImageView back = new ImageView(activity);
            back.setImageDrawable(new VectorIcon(ICON_BACK, Color.WHITE));
            int pad = (int) (18 * u);
            back.setPadding(pad, pad, pad, pad);
            back.setBackground(circle());
            back.setFocusable(true);
            back.setOnClickListener(v -> press(backRun));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams((int) (66 * u), (int) (66 * u));
            p.leftMargin = (int) (46 * u);
            p.topMargin = (int) (30 * u);
            root.addView(back, p);
        }
    }

    private View pathView() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = (int) (16 * u);
        row.setPadding(p, (int) (8 * u), (int) (8 * u), (int) (8 * u));
        row.setBackground(round(0xD8141418, 0x66FFFFFF, 14, 1.5f));
        row.addView(label(pathText, 18, 0xFFFFD86B, medium), lp(-2, -2, 0, 0, 14, 0));
        View c = marioButton(pathCopy, ICON_NONE, 0xFFFF7A18, 0xFFD92B1B, 0xFFFFD95E, 0xFFFFFFFF, 16, 2.0f, 0, 44, 0);
        c.setMinimumWidth((int) (88 * u));
        c.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("path", pathText));
            Toast.makeText(activity, pathCopied, Toast.LENGTH_SHORT).show();
        });
        row.addView(c, new LinearLayout.LayoutParams(-2, (int) (44 * u)));
        return row;
    }

    private View banner() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int p = (int) (20 * u);
        box.setPadding(p, (int) (13 * u), (int) (14 * u), (int) (13 * u));
        box.setBackground(round(0xDC182536, 0x88FFD95E, 18, 1.8f));

        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(label(bannerTitle, 20, 0xFFFFFFFF, bold));
        if (bannerSub != null && bannerSub.length() > 0) {
            words.addView(label(bannerSub, 16, 0xFFD0DAE5, medium), lp(-2, -2, 0, 2, 0, 0));
        }
        box.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));

        if (bannerButton != null && bannerButton.length() > 0) {
            View b = marioButton(bannerButton, bannerIcon, 0xFF1F4568, 0xFF142B42, 0xFFFFB636, 0xFFFFFFFF, 17, 2.0f, 22, 54, 0);
            b.setOnClickListener(v -> { if (bannerRun != null) bannerRun.run(); });
            box.addView(b, lp(-2, (int) (54 * u), 14, 0, 0, 0));
        }
        return box;
    }

    private View bottomRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int h = (int) (60 * u);

        if (links) {
            // Sesuai mockup Mario: GITHUB merah berbingkai emas, DONASI hijau berbingkai emas.
            View g = marioButton("GITHUB", ICON_GITHUB, 0xFFEC3B2F, 0xFFB81612, 0xFFF5D061, 0xFFFFFFFF, 18, 2.4f, 24, 60, 1);
            g.setOnClickListener(v -> open(GITHUB_URL));
            row.addView(g, lp(-2, h, 0, 0, 14, 0));

            View d = marioButton("DONASI", ICON_HEART, 0xFF39C15A, 0xFF188836, 0xFFF5D061, 0xFFFFFFFF, 18, 2.4f, 22, 60, 2);
            d.setOnClickListener(v -> open(DONATE_URL));
            row.addView(d, lp(-2, h, 0, 0, 0, 0));
        }

        row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));

        if (label3 != null) {
            View x = marioButton(label3, ICON_NONE, 0xD024262E, 0xD015171D, 0x88FFFFFF, 0xFFFFFFFF, 17, 1.8f, 0, 56, 0);
            x.setOnClickListener(v -> press(run3));
            row.addView(x, lp(-2, (int) (56 * u), 0, 0, 12, 0));
        }
        if (label2 != null) {
            View s = marioButton(label2, ICON_NONE, 0xD024262E, 0xD015171D, 0x88FFFFFF, 0xFFFFFFFF, 17, 1.8f, 0, 56, 0);
            s.setOnClickListener(v -> press(run2));
            row.addView(s, lp(-2, (int) (56 * u), 0, 0, 14, 0));
        }
        if (label1 != null) {
            // Sesuai mockup Mario: tombol utama LANJUT besar oranye-merah berbingkai emas.
            View p = marioButton(label1, icon1, 0xFFFF8C24, 0xFFD92B1B, 0xFFF5D061, 0xFFFFFFFF, 26, 2.8f, 30, 74, 0);
            p.setMinimumWidth((int) (220 * u));
            p.setOnClickListener(v -> press(run1));
            row.addView(p, lp(-2, (int) (74 * u), 0, 0, 0, 0));
            first = p;
        }
        return row;
    }

    private View marioButton(CharSequence label, int icon, int topColor, int bottomColor, int strokeColor,
                             int ink, float textSize, float strokeW, float iconSize, float heightDp, int badgeType) {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        LinearLayout b = new LinearLayout(activity);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        int px = (int) (24 * u);
        b.setPadding(px, 0, px, 0);
        b.setMinimumWidth((int) (136 * u));

        if (icon != ICON_NONE && iconSize > 0) {
            ImageView iv = new ImageView(activity);
            int iconColor = (icon == ICON_HEART) ? 0xFFFF6B9E : Color.WHITE;
            iv.setImageDrawable(new VectorIcon(icon, iconColor));
            b.addView(iv, lp((int) (iconSize * u), (int) (iconSize * u), 0, 0, 10, 0));
        }
        TextView t = label(String.valueOf(label).toUpperCase(Locale.getDefault()), textSize, ink, bold);
        t.setLetterSpacing(0.06f);
        b.addView(t);

        GradientDrawable pill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {topColor, bottomColor});
        pill.setCornerRadius((heightDp * 0.5f) * u);
        if (strokeW > 0f) {
            pill.setStroke(Math.max(1, Math.round(strokeW * u)), strokeColor);
        }
        b.setBackground(focusable(pill, (heightDp * 0.5f) * u, 0xFFFFFFFF));

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, (int) (heightDp * u));
        wrap.addView(b, blp);

        if (badgeType != 0) {
            // Aksen kecil khas Mario: bintang kuning di sudut tombol GitHub, jamur di sudut Donasi.
            ImageView badge = new ImageView(activity);
            badge.setImageDrawable(new BadgeDrawable(badgeType));
            int sz = (int) (22 * u);
            FrameLayout.LayoutParams bdp = new FrameLayout.LayoutParams(sz, sz, Gravity.TOP | Gravity.END);
            bdp.topMargin = (int) (-6 * u);
            bdp.rightMargin = (int) (-4 * u);
            wrap.addView(badge, bdp);
        }

        wrap.setClickable(true);
        wrap.setFocusable(true);
        if (first == null) first = wrap;
        return wrap;
    }

    private void press(Runnable r) {
        if (!stays) dismiss();
        if (r != null) r.run();
    }

    private void open(String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException ignored) {}
    }

    private TextView label(CharSequence s, float size, int color, Typeface f) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextColor(color);
        t.setTypeface(f);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setIncludeFontPadding(false);
        t.setShadowLayer(4 * u, 0, 1.5f * u, 0xBB000000);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins((int) (l * u), (int) (t * u), (int) (r * u), (int) (b * u));
        return p;
    }

    private GradientDrawable round(int fill, int stroke, float radius, float strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius * u);
        if (strokeW > 0f) g.setStroke(Math.max(1, Math.round(strokeW * u)), stroke);
        return g;
    }

    private GradientDrawable circle() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xA01C1E26);
        g.setStroke(Math.max(1, Math.round(1.8f * u)), 0x99FFFFFF);
        return g;
    }

    private StateListDrawable focusable(GradientDrawable normal, float radiusPx, int ringColor) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(radiusPx);
        ring.setColor(0x00000000);
        ring.setStroke(Math.max(2, Math.round(3f * u)), ringColor);
        StateListDrawable s = new StateListDrawable();
        LayerDrawable lit = new LayerDrawable(new Drawable[] {normal, ring});
        s.addState(new int[] {android.R.attr.state_focused}, lit);
        s.addState(new int[] {android.R.attr.state_pressed}, lit);
        s.addState(new int[] {}, normal);
        return s;
    }

    private Typeface face(String file, Typeface fallback) {
        try {
            return Typeface.createFromAsset(activity.getAssets(), file);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private Bitmap art(String asset) {
        try (InputStream in = activity.getAssets().open(asset)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            opts.inScaled = false;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        Window w = dialog.getWindow();
        if (w == null) return;
        if (Build.VERSION.SDK_INT < 30) {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            return;
        }
        WindowInsetsController c = w.getInsetsController();
        if (c == null) return;
        c.hide(WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    // Ikon vektor sederhana tanpa perlu res/drawable/ agar build_apk.sh tetap ringan.
    private static final class VectorIcon extends Drawable {
        private final int type;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        VectorIcon(int type, int color) {
            this.type = type;
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            float s = Math.min(w, h);
            float cx = b.centerX(), cy = b.centerY();
            if (type == ICON_PLAY) {
                Path path = new Path();
                path.moveTo(cx - s * 0.28f, cy - s * 0.36f);
                path.lineTo(cx + s * 0.38f, cy);
                path.lineTo(cx - s * 0.28f, cy + s * 0.36f);
                path.close();
                c.drawPath(path, p);
            } else if (type == ICON_HEART) {
                Path path = new Path();
                path.moveTo(cx, cy + s * 0.38f);
                path.cubicTo(cx - s * 0.52f, cy + s * 0.05f, cx - s * 0.52f, cy - s * 0.38f, cx, cy - s * 0.14f);
                path.cubicTo(cx + s * 0.52f, cy - s * 0.38f, cx + s * 0.52f, cy + s * 0.05f, cx, cy + s * 0.38f);
                path.close();
                c.drawPath(path, p);
            } else if (type == ICON_GITHUB) {
                // Lingkaran mark sederhana + siluet kucing GitHub ringkas
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, s * 0.44f, p);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setColor(0xFFB81612);
                c.drawCircle(cx, cy + s * 0.08f, s * 0.26f, cut);
                Path ears = new Path();
                ears.moveTo(cx - s * 0.20f, cy - s * 0.04f);
                ears.lineTo(cx - s * 0.22f, cy - s * 0.24f);
                ears.lineTo(cx - s * 0.06f, cy - s * 0.14f);
                ears.moveTo(cx + s * 0.20f, cy - s * 0.04f);
                ears.lineTo(cx + s * 0.22f, cy - s * 0.24f);
                ears.lineTo(cx + s * 0.06f, cy - s * 0.14f);
                c.drawPath(ears, cut);
                c.drawRect(cx - s * 0.08f, cy + s * 0.26f, cx + s * 0.08f, cy + s * 0.44f, cut);
            } else if (type == ICON_DOWNLOAD) {
                p.setStrokeWidth(s * 0.14f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(cx, cy - s * 0.34f, cx, cy + s * 0.12f, p);
                Path arrow = new Path();
                arrow.moveTo(cx - s * 0.24f, cy - s * 0.06f);
                arrow.lineTo(cx, cy + s * 0.18f);
                arrow.lineTo(cx + s * 0.24f, cy - s * 0.06f);
                c.drawPath(arrow, p);
                c.drawLine(cx - s * 0.30f, cy + s * 0.34f, cx + s * 0.30f, cy + s * 0.34f, p);
            } else if (type == ICON_BACK) {
                p.setStrokeWidth(s * 0.14f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                Path arrow = new Path();
                arrow.moveTo(cx + s * 0.16f, cy - s * 0.32f);
                arrow.lineTo(cx - s * 0.18f, cy);
                arrow.lineTo(cx + s * 0.16f, cy + s * 0.32f);
                c.drawPath(arrow, p);
            }
        }

        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class BadgeDrawable extends Drawable {
        private final int type; // 1 = star, 2 = mushroom
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        BadgeDrawable(int type) { this.type = type; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float cx = b.centerX(), cy = b.centerY(), r = Math.min(b.width(), b.height()) * 0.46f;
            if (type == 1) {
                Path star = new Path();
                for (int i = 0; i < 10; i++) {
                    double a = Math.toRadians(-90 + i * 36);
                    float rad = (i % 2 == 0) ? r : r * 0.48f;
                    float x = cx + (float) Math.cos(a) * rad;
                    float y = cy + (float) Math.sin(a) * rad;
                    if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
                }
                star.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFD83B);
                c.drawPath(star, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, r * 0.16f));
                p.setColor(0xFF8C5300);
                c.drawPath(star, p);
            } else {
                // Jamur merah kecil khas Mario
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFF2D6);
                c.drawRoundRect(cx - r * 0.46f, cy - r * 0.05f, cx + r * 0.46f, cy + r * 0.78f, r * 0.25f, r * 0.25f, p);
                p.setColor(0xFFE82626);
                c.drawArc(cx - r * 0.90f, cy - r * 0.85f, cx + r * 0.90f, cy + r * 0.65f, 180, 180, true, p);
                p.setColor(Color.WHITE);
                c.drawCircle(cx, cy - r * 0.34f, r * 0.25f, p);
                c.drawCircle(cx - r * 0.52f, cy - r * 0.18f, r * 0.16f, p);
                c.drawCircle(cx + r * 0.52f, cy - r * 0.18f, r * 0.16f, p);
            }
        }

        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
