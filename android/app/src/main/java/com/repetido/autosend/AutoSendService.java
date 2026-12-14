package com.repetido.autosend;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * Servicio de accesibilidad: escribe el mensaje en el campo de texto de WhatsApp
 * y pulsa el botón Enviar en cada ronda.
 */
public class AutoSendService extends AccessibilityService {

    private static final String TAG = "AutoSend";
    private static final String CHANNEL_ID = "secuencia";
    private static final int NOTIF_ID = 41;

    private static AutoSendService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean running = false;
    private String message = "";
    private int total = 1;
    private int sent = 0;
    private long intervalMs = 5000;
    private int phase = 0;      // 0 = escribir texto, 1 = pulsar Enviar
    private int attempts = 0;
    private int waitRounds = 0;

    public static boolean isReady() {
        return instance != null;
    }

    public static void startSequence(String message, int times, long intervalMs) {
        if (instance != null) {
            instance.begin(message, times, intervalMs);
        }
    }

    public static void stopSequence() {
        if (instance != null) {
            instance.stop("Secuencia detenida.");
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        createChannel();
        setStatus("Servicio de accesibilidad activo. Listo para iniciar.");
        Log.i(TAG, "connected");
    }

    @Override
    public void onDestroy() {
        instance = null;
        running = false;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "interrupted");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // El envío es por temporizador; no hace falta reaccionar a cada evento.
    }

    private void begin(String msg, int times, long interval) {
        message = msg;
        total = times;
        intervalMs = interval;
        sent = 0;
        phase = 0;
        attempts = 0;
        waitRounds = 0;
        running = true;
        handler.removeCallbacksAndMessages(null);
        setStatus("Esperando WhatsApp… ronda 0 de " + total);
        showNotification("Ronda 0 de " + total, "Esperando el chat de WhatsApp.");
        // Da tiempo a que WhatsApp abra el chat antes de la primera ronda.
        handler.postDelayed(loop, 1600);
    }

    private void stop(String status) {
        running = false;
        handler.removeCallbacksAndMessages(null);
        setStatus(status);
        cancelNotification();
    }

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            tick();
        }
    };

    private void tick() {
        if (!running) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            retry("Abre WhatsApp y el chat.");
            return;
        }

        if (phase == 0) {
            AccessibilityNodeInfo entry = findEntry(root);
            if (entry == null) {
                retry("Abre el chat de WhatsApp.");
                return;
            }
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message);
            boolean written = entry.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            if (!written) {
                retry("No pude escribir en el campo de texto.");
                return;
            }
            attempts = 0;
            phase = 1;
            handler.postDelayed(loop, 550); // espera a que aparezca el botón Enviar
            return;
        }

        AccessibilityNodeInfo send = findSend(root);
        boolean clicked = send != null && send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (!clicked) {
            retry("No encontré el botón Enviar.");
            return;
        }

        attempts = 0;
        phase = 0;
        sent++;
        setStatus("Enviado " + sent + " de " + total + ".");
        showNotification("Enviado " + sent + " de " + total,
                sent < total ? "Siguiente en " + (intervalMs / 1000) + " s." : "Secuencia terminada.");

        if (sent >= total) {
            running = false;
            setStatus("Listo: " + total + (total == 1 ? " mensaje enviado." : " mensajes enviados."));
            cancelNotification();
            return;
        }
        handler.postDelayed(loop, intervalMs);
    }

    private void retry(String reason) {
        attempts++;
        // Espera hasta ~30 s a que el usuario abra el chat; luego se rinde.
        if (attempts > 20) {
            running = false;
            setStatus("Detenido: " + reason + " Reinicia la secuencia.");
            cancelNotification();
            return;
        }
        setStatus(reason + " Esperando… (" + attempts + ")");
        handler.postDelayed(loop, 1400);
    }

    private AccessibilityNodeInfo findEntry(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo node = byId(root, "com.whatsapp:id/entry");
        if (node == null) node = byId(root, "com.whatsapp.w4b:id/entry");
        if (node != null) return node;
        return byClass(root);
    }

    private AccessibilityNodeInfo findSend(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo node = byId(root, "com.whatsapp:id/send");
        if (node == null) node = byId(root, "com.whatsapp.w4b:id/send");
        if (node != null) return node;
        return byDescription(root);
    }

    private AccessibilityNodeInfo byId(AccessibilityNodeInfo root, String id) {
        try {
            List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByViewId(id);
            if (list != null && !list.isEmpty()) return list.get(0);
        } catch (Exception e) {
            Log.w(TAG, "byId " + id, e);
        }
        return null;
    }

    private AccessibilityNodeInfo byClass(AccessibilityNodeInfo root) {
        return findEditable(root, 0);
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 18) return null;
        CharSequence cls = node.getClassName();
        if (cls != null && "android.widget.EditText".contentEquals(cls) && node.isEditable()) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findEditable(node.getChild(i), depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo byDescription(AccessibilityNodeInfo root) {
        return findSendButton(root, 0);
    }

    private AccessibilityNodeInfo findSendButton(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 20) return null;
        CharSequence desc = node.getContentDescription();
        CharSequence text = node.getText();
        if (node.isClickable()) {
            if (desc != null && isSendLabel(desc.toString())) return node;
            if (text != null && isSendLabel(text.toString())) return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findSendButton(node.getChild(i), depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    private boolean isSendLabel(String value) {
        String v = value.toLowerCase();
        return v.equals("enviar") || v.equals("send") || v.equals("senden")
                || v.equals("enviar mensaje") || v.equals("send message");
    }

    private void setStatus(String text) {
        SharedPreferences prefs = getSharedPreferences("repetido", Context.MODE_PRIVATE);
        prefs.edit().putString("status", text).putBoolean("running", running).apply();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Secuencia de mensajes", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private void showNotification(String title, String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, flags);

        int icon = android.R.drawable.stat_notify_chat;
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(icon)
                .setOngoing(true)
                .setContentIntent(pending);
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, builder.build());
        } catch (Exception e) {
            Log.w(TAG, "notify", e);
        }
    }

    private void cancelNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Exception ignored) {
        }
    }
}
