package id.uji.recharged;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

// Mode dev: berlaku sampai aplikasi ditutup.
final class DevDialog {
    private static final String CODE = "29061998";

    private DevDialog() {}

    static void show(Context context) {
        EditText input = new EditText(context);
        input.setHint("Kode");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Mode Dev")
                .setView(input)
                .setPositiveButton("AKTIFKAN", null)
                .setNegativeButton("BATAL", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!CODE.equals(input.getText().toString())) {
                input.setError("Kode salah");
                return;
            }
            NativeBridge.enableDev();
            dialog.dismiss();
            showTools(context);
        });
    }

    private static void showTools(Context context) {
        new AlertDialog.Builder(context)
                .setTitle("Mode Dev aktif")
                .setMessage("Opsi DEVELOPER ada di Settings > Gameplay.")
                .setPositiveButton("BAGIKAN LOG", (d, w) -> {
                    try {
                        String text = StrikersStorage.collectAndSaveLogs(context);
                        context.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share Log"));
                    } catch (Exception e) {
                        Toast.makeText(context, "Gagal: " + e, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("TUTUP", null)
                .show();
    }
}
