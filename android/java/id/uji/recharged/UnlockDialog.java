package id.uji.recharged;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

// Dialog password untuk "Unlock all".
final class UnlockDialog {
    private static final String PASSWORD = "310820";
    private static final String LINK = "t.me/PrdnID";
    private static AlertDialog open;

    private UnlockDialog() {}

    static void show(Context context) {
        if (open != null && open.isShowing()) return;
        int pad = Math.round(20 * context.getResources().getDisplayMetrics().density);

        TextView note = new TextView(context);
        String text = "Disclaimer: password hanya tersedia di Telegram.\n" + LINK;
        SpannableString linked = new SpannableString(text);
        int at = text.indexOf(LINK);
        linked.setSpan(new URLSpan("https://" + LINK), at, at + LINK.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        note.setText(linked);
        note.setMovementMethod(LinkMovementMethod.getInstance());

        EditText input = new EditText(context);
        input.setHint("Password");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(note);
        box.addView(input);

        open = new AlertDialog.Builder(context)
                .setTitle("Unlock all")
                .setView(box)
                .setPositiveButton("BUKA", null)
                .setNegativeButton("BATAL", null)
                .setNeutralButton("TELEGRAM", null)
                .create();
        open.setOnDismissListener(d -> open = null);
        open.show();
        // Listener dipasang setelah show() agar dialog tidak tertutup saat password salah.
        open.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (PASSWORD.equals(input.getText().toString())) {
                NativeBridge.grantUnlock();
                open.dismiss();
            } else {
                input.setError("Password salah");
            }
        });
        open.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + LINK)));
            } catch (Exception e) {
                Toast.makeText(context, LINK, Toast.LENGTH_LONG).show();
            }
        });
    }
}
