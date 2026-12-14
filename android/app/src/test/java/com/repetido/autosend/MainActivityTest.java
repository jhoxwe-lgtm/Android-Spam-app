package com.repetido.autosend;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Pruebas de la pantalla principal con Robolectric: no hace falta emulador
 * ni teléfono. Comprueban el aviso de accesibilidad, el consentimiento, el
 * diálogo de confirmación y el enlace de privacidad.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MainActivityTest {

    private static final String PRIVACY_URL = "https://mensaje-repetido-j71atq.freebuff.site/privacidad.html";
    private static final String PREFS = "repetido";
    private static final String CONSENT = "acc_consent";

    private ActivityController<MainActivity> controller;
    private MainActivity activity;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        ReflectionHelpers.setStaticField(AutoSendService.class, "instance", null);
    }

    private void launch() {
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        activity = controller.get();
    }

    private AlertDialog dialog() {
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private String dialogText(AlertDialog dialog) {
        TextView message = dialog.findViewById(android.R.id.message);
        assertNotNull("El diálogo no tiene texto", message);
        return message.getText().toString();
    }

    private void click(int id) {
        activity.findViewById(id).performClick();
        idleMainLooper();
    }

    /** Los botones del diálogo atienden el clic en la cola del hilo principal. */
    private void clickButton(AlertDialog dialog, int which) {
        dialog.getButton(which).performClick();
        idleMainLooper();
    }

    private void idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private Intent nextStartedActivity() {
        return Shadows.shadowOf(activity).getNextStartedActivity();
    }

    @Test
    public void elAvisoDeAccesibilidadSaleEnElPrimerInicio() throws Exception {
        launch();

        AlertDialog dialog = dialog();
        assertNotNull("No salió el aviso de accesibilidad", dialog);
        assertTrue(dialog.isShowing());
        assertEquals("Permiso de accesibilidad", Shadows.shadowOf(dialog).getTitle());
        String text = dialogText(dialog);
        assertTrue(text.contains("servicio de accesibilidad"));
        assertTrue(text.contains("WhatsApp"));
        assertTrue(text.contains("Ajustes > Accesibilidad"));
        assertTrue("El aviso debe decir qué pasa con los datos", text.contains("Nada sale de tu teléfono"));

        // Los dos botones del aviso, en el orden que pide Play.
        assertEquals("Acepto y abrir Ajustes",
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals("Ahora no",
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());

        saveDialog(dialog, "01-aviso-accesibilidad.png");
    }

    @Test
    public void ahoraNoNoAbreAjustesNiGuardaConsentimiento() {
        launch();
        clickButton(dialog(), AlertDialog.BUTTON_NEGATIVE);

        assertFalse("Negarse no debe guardar el consentimiento", prefs.getBoolean(CONSENT, false));
        assertNull("Negarse no debe abrir Ajustes", nextStartedActivity());
    }

    @Test
    public void aceptarGuardaConsentimientoYAbreAjustes() {
        launch();
        clickButton(dialog(), AlertDialog.BUTTON_POSITIVE);

        assertTrue("Aceptar debe guardar el consentimiento", prefs.getBoolean(CONSENT, true));
        Intent intent = nextStartedActivity();
        assertNotNull("Aceptar debe abrir Ajustes", intent);
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, intent.getAction());
    }

    @Test
    public void elBotonDeAccesibilidadPideConsentimientoAntesDeAbrirAjustes() {
        launch();
        dialog().dismiss();

        click(R.id.accessibility);

        AlertDialog dialog = dialog();
        assertNotNull("El botón debe mostrar el aviso si no hay consentimiento", dialog);
        assertTrue(dialog.isShowing());
        assertNull("Sin consentimiento no se abre Ajustes", nextStartedActivity());

        clickButton(dialog, AlertDialog.BUTTON_POSITIVE);

        assertTrue(prefs.getBoolean(CONSENT, true));
        Intent intent = nextStartedActivity();
        assertNotNull("Tras aceptar sí se abre Ajustes", intent);
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, intent.getAction());
    }

    @Test
    public void conConsentimientoElBotonAbreAjustesSinAviso() {
        prefs.edit().putBoolean(CONSENT, true).commit();
        launch();

        assertNull("Con consentimiento no debe salir el aviso", dialog());

        click(R.id.accessibility);

        Intent intent = nextStartedActivity();
        assertNotNull("Con consentimiento se abre Ajustes directamente", intent);
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, intent.getAction());
    }

    @Test
    public void laConfirmacionMuestraMensajeNumeroYVeces() throws Exception {
        prefs.edit().putBoolean(CONSENT, true).commit();
        ReflectionHelpers.setStaticField(AutoSendService.class, "instance",
                Robolectric.buildService(AutoSendService.class).create().get());
        launch();

        ((TextView) activity.findViewById(R.id.msg)).setText("Hola, ¿cómo estás?");
        ((TextView) activity.findViewById(R.id.phone)).setText("521 55 1234 5678");
        ((TextView) activity.findViewById(R.id.times)).setText("3");
        ((TextView) activity.findViewById(R.id.every)).setText("5");

        click(R.id.start);

        AlertDialog dialog = dialog();
        assertNotNull("No salió la confirmación", dialog);
        assertEquals("Confirmar envío", Shadows.shadowOf(dialog).getTitle());
        String text = dialogText(dialog);
        assertTrue("Falta el mensaje: " + text, text.contains("«Hola, ¿cómo estás?»"));
        assertTrue("Faltan las veces: " + text, text.contains("Veces: 3"));
        assertTrue("Falta el número: " + text, text.contains("Destino: +5215512345678"));
        assertTrue("Falta el intervalo: " + text, text.contains("Cada: 5 s"));

        // Todavía no se abrió WhatsApp: primero se confirma.
        assertNull("No debe abrir WhatsApp antes de confirmar", nextStartedActivity());

        saveDialog(dialog, "03-confirmacion.png");
    }

    @Test
    public void sinNumeroLaConfirmacionDiceQueAbresElChatATuManera() {
        prefs.edit().putBoolean(CONSENT, true).commit();
        ReflectionHelpers.setStaticField(AutoSendService.class, "instance",
                Robolectric.buildService(AutoSendService.class).create().get());
        launch();

        ((TextView) activity.findViewById(R.id.msg)).setText("Hola");
        ((TextView) activity.findViewById(R.id.phone)).setText("");
        click(R.id.start);

        String text = dialogText(dialog());
        assertTrue(text.contains("Destino: el chat que abras a mano en WhatsApp"));
    }

    @Test
    public void elEnlaceDePrivacidadAbreLaPolitica() {
        prefs.edit().putBoolean(CONSENT, true).commit();
        launch();

        click(R.id.privacy);

        Intent intent = nextStartedActivity();
        assertNotNull("El enlace de privacidad no abrió nada", intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertNotNull(intent.getData());
        assertEquals(PRIVACY_URL, intent.getData().toString());
    }

    @Test
    public void laPantallaPrincipalSeDibujaCompleta() throws Exception {
        prefs.edit().putBoolean(CONSENT, true).commit();
        launch();

        saveFull(activity.findViewById(R.id.content), "02-pantalla-principal.png");
    }

    // --- capturas ---

    private static File shotsDir() {
        File dir = new File(System.getProperty("screens.dir", "screenshots"));
        dir.mkdirs();
        return dir;
    }

    private static void saveDialog(AlertDialog dialog, String name) throws Exception {
        View decor = dialog.getWindow().getDecorView();
        int width = 1080;
        int heightSpec = View.MeasureSpec.makeMeasureSpec(3200, View.MeasureSpec.AT_MOST);
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), heightSpec);
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        save(decor, decor.getMeasuredWidth(), decor.getMeasuredHeight(), name, Color.rgb(11, 20, 26));
    }

    private static void saveFull(View content, String name) throws Exception {
        int width = 1080;
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST));
        content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        save(content, content.getMeasuredWidth(), content.getMeasuredHeight(), name, Color.rgb(11, 20, 26));
    }

    private static void save(View view, int width, int height, String name, int background) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(background);
        view.draw(canvas);
        File out = new File(shotsDir(), name);
        try (FileOutputStream stream = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
        System.out.println("Captura: " + out.getAbsolutePath() + " (" + width + "x" + height + ")");
    }
}
