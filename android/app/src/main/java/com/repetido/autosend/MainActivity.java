package com.repetido.autosend;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final String PRIVACY_URL = "https://mensaje-repetido-j71atq.freebuff.site/privacidad.html";
    private static final String KEY_CONSENT = "acc_consent";

    private EditText msgInput;
    private EditText phoneInput;
    private EditText timesInput;
    private EditText everyInput;
    private TextView statusView;
    private SharedPreferences prefs;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            handler.postDelayed(this, 800);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences("repetido", MODE_PRIVATE);

        msgInput = findViewById(R.id.msg);
        phoneInput = findViewById(R.id.phone);
        timesInput = findViewById(R.id.times);
        everyInput = findViewById(R.id.every);
        statusView = findViewById(R.id.status);

        loadSettings();
        applyInsets();

        findViewById(R.id.start).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onStartClicked();
            }
        });
        findViewById(R.id.stop).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AutoSendService.stopSequence();
                saveStatus("Detenido por ti.");
            }
        });
        findViewById(R.id.accessibility).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestAccessibility();
            }
        });
        findViewById(R.id.privacy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPrivacyPolicy();
            }
        });

        // Aviso de accesibilidad la primera vez, como pide Google Play:
        // dentro de la app, en el uso normal y con una acción clara de aceptación.
        if (!prefs.getBoolean(KEY_CONSENT, false)) {
            showDisclosure();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(poll);
        saveSettings();
    }

    /** Android 16 dibuja el contenido bajo las barras del sistema: deja espacio. */
    private void applyInsets() {
        final View content = findViewById(R.id.content);
        if (content == null) {
            return;
        }
        final int base = Math.round(20 * getResources().getDisplayMetrics().density);
        content.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    top = bars.top;
                    bottom = bars.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(base, base + top, base, base + bottom);
                return insets;
            }
        });
        content.requestApplyInsets();
    }

    private void requestAccessibility() {
        if (prefs.getBoolean(KEY_CONSENT, false)) {
            openAccessibilitySettings();
        } else {
            showDisclosure();
        }
    }

    /** Aviso claro y consentimiento antes de pedir el permiso de accesibilidad. */
    private void showDisclosure() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.acc_title)
                .setMessage(R.string.acc_body)
                .setPositiveButton(R.string.acc_accept, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        prefs.edit().putBoolean(KEY_CONSENT, true).apply();
                        openAccessibilitySettings();
                    }
                })
                .setNegativeButton(R.string.acc_later, null)
                .show();
    }

    private void onStartClicked() {
        final String message = msgInput.getText().toString().trim();
        if (message.isEmpty()) {
            Toast.makeText(this, "Escribe un mensaje primero.", Toast.LENGTH_SHORT).show();
            msgInput.requestFocus();
            return;
        }
        if (!AutoSendService.isReady()) {
            new AlertDialog.Builder(this)
                    .setTitle("Falta un permiso")
                    .setMessage("Activa \"Repetido\" en Accesibilidad. Sin ese permiso la app no puede pulsar Enviar por ti.")
                    .setPositiveButton("Abrir ajustes", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            requestAccessibility();
                        }
                    })
                    .setNegativeButton("Cerrar", null)
                    .show();
            return;
        }

        final int times = parseInt(timesInput, 3, 1, 99);
        final double seconds = parseDouble(everyInput, 5.0, 0.5, 3600.0);
        timesInput.setText(String.valueOf(times));
        everyInput.setText(seconds == Math.rint(seconds) ? String.valueOf((int) seconds) : String.valueOf(seconds));

        final String phone = phoneInput.getText().toString().replaceAll("[^0-9]", "");
        saveSettings();

        // Confirmación con el mensaje, el destino y las veces, antes de enviar nada.
        new AlertDialog.Builder(this)
                .setTitle(R.string.confirm_title)
                .setMessage(confirmText(message, times, seconds, phone))
                .setPositiveButton("Enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        AutoSendService.startSequence(message, times, (long) (seconds * 1000));
                        openWhatsApp(phone);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private String confirmText(String message, int times, double seconds, String phone) {
        String shown = message.length() > 80 ? message.substring(0, 80) + "…" : message;
        String interval = seconds == Math.rint(seconds)
                ? String.valueOf((int) seconds) + " s"
                : String.valueOf(seconds) + " s";
        String destino = phone.isEmpty()
                ? "el chat que abras a mano en WhatsApp"
                : "+" + phone;
        return "Se enviará este mensaje:\n«" + shown + "»\n\n"
                + "Veces: " + times + "\n"
                + "Cada: " + interval + "\n"
                + "Destino: " + destino + "\n\n"
                + "Al continuar se abre WhatsApp. No cierres el chat mientras dura la secuencia.";
    }

    private void openWhatsApp(String phone) {
        String url = phone.isEmpty() ? "https://wa.me/" : "https://wa.me/" + phone;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No pude abrir WhatsApp.", Toast.LENGTH_LONG).show();
        }
    }

    private void openPrivacyPolicy() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, PRIVACY_URL, Toast.LENGTH_LONG).show();
        }
    }

    private void openAccessibilitySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Toast.makeText(this, "Busca \"Repetido\" y actívalo.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Abre Ajustes > Accesibilidad a mano.", Toast.LENGTH_LONG).show();
        }
    }

    private void refreshStatus() {
        String status = prefs.getString("status", "Servicio inactivo.");
        boolean ready = AutoSendService.isReady();
        statusView.setText((ready ? "" : "⛔ Accesibilidad desactivada.\n") + status);
    }

    private void loadSettings() {
        msgInput.setText(prefs.getString("msg", ""));
        phoneInput.setText(prefs.getString("phone", ""));
        timesInput.setText(prefs.getString("times", "3"));
        everyInput.setText(prefs.getString("every", "5"));
        refreshStatus();
    }

    private void saveSettings() {
        prefs.edit()
                .putString("msg", msgInput.getText().toString().trim())
                .putString("phone", phoneInput.getText().toString().trim())
                .putString("times", timesInput.getText().toString().trim())
                .putString("every", everyInput.getText().toString().trim())
                .apply();
    }

    private void saveStatus(String text) {
        prefs.edit().putString("status", text).apply();
        refreshStatus();
    }

    private int parseInt(EditText input, int fallback, int min, int max) {
        int value;
        try {
            value = Integer.parseInt(input.getText().toString().trim());
        } catch (Exception e) {
            value = fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    private double parseDouble(EditText input, double fallback, double min, double max) {
        double value;
        try {
            value = Double.parseDouble(input.getText().toString().trim().replace(",", "."));
        } catch (Exception e) {
            value = fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
