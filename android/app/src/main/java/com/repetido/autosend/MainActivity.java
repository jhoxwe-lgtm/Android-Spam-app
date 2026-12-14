package com.repetido.autosend;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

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
                openAccessibilitySettings();
            }
        });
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

    private void onStartClicked() {
        String message = msgInput.getText().toString().trim();
        if (message.isEmpty()) {
            Toast.makeText(this, "Escribe un mensaje primero.", Toast.LENGTH_SHORT).show();
            msgInput.requestFocus();
            return;
        }
        if (!AutoSendService.isReady()) {
            new AlertDialog.Builder(this)
                    .setTitle("Falta un permiso")
                    .setMessage("Activa \"Repetido\" en Accesibilidad. Sin ese permiso la app no puede pulsar Enviar por ti.")
                    .setPositiveButton("Abrir ajustes", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            openAccessibilitySettings();
                        }
                    })
                    .setNegativeButton("Cerrar", null)
                    .show();
            return;
        }

        int times = parseInt(timesInput, 3, 1, 99);
        double seconds = parseDouble(everyInput, 5.0, 0.5, 3600.0);
        timesInput.setText(String.valueOf(times));
        everyInput.setText(seconds == Math.rint(seconds) ? String.valueOf((int) seconds) : String.valueOf(seconds));

        String phone = phoneInput.getText().toString().replaceAll("[^0-9]", "");
        saveSettings();

        AutoSendService.startSequence(message, times, (long) (seconds * 1000));
        openWhatsApp(phone);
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
