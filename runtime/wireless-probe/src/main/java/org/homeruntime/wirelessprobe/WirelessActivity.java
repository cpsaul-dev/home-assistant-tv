package org.homeruntime.wirelessprobe;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;
import javax.security.auth.x500.X500Principal;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;

public final class WirelessActivity extends Activity {
    private static final String LOCAL = "127.0.0.1";
    private static final String KEY = "casa-wireless-lab";
    // It only reports the version of the installed runtime. No installation or server changes.
    private static final String VERSION_REQUEST = "shell:/data/local/tmp/hr03/bin/shroot --version";
    private ProbeConnection connection;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        var scroll = new ScrollView(this);
        var panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int inset = (int) (24 * getResources().getDisplayMetrics().density);
        panel.setPadding(inset, inset, inset, inset);
        scroll.addView(panel);
        setContentView(scroll);
        var instructions = new TextView(this);
        instructions.setText("Autoriza Casa en Depuración inalámbrica de Android. Usa solo los datos que muestra este televisor.");
        panel.addView(instructions);
        var settings = new Button(this);
        settings.setText("Abrir opciones de desarrollador");
        panel.addView(settings);
        var pairPort = digits(panel, "Puerto de emparejamiento", 5, false);
        var code = digits(panel, "Código temporal de seis cifras", 6, true);
        var pair = new Button(this);
        pair.setText("Autorizar emparejamiento local");
        panel.addView(pair);
        var connectPort = digits(panel, "Puerto de depuración inalámbrica", 5, false);
        var probe = new Button(this);
        probe.setText("Comprobar versión de Shroot");
        panel.addView(probe);
        var status = new TextView(this);
        panel.addView(status);
        settings.requestFocus();
        settings.setOnClickListener(view -> {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
            } catch (ActivityNotFoundException exception) {
                status.setText("Abre Opciones de desarrollador desde los ajustes de Android.");
            }
        });
        pair.setOnClickListener(view -> {
            int port = port(pairPort);
            String pairingCode = code.getText().toString();
            if (port == 0 || !pairingCode.matches("[0-9]{6}")) {
                status.setText("Introduce el puerto y las seis cifras que muestra Android.");
                return;
            }
            code.setText("");
            runCheck(pair, probe, status, () -> manager().pair(LOCAL, port, pairingCode)
                    ? "Emparejamiento autorizado." : "Android no confirmó el emparejamiento.");
        });
        probe.setOnClickListener(view -> {
            int port = port(connectPort);
            if (port == 0) {
                status.setText("Introduce el puerto de depuración que muestra Android.");
                return;
            }
            runCheck(pair, probe, status, () -> {
                ProbeConnection manager = manager();
                try {
                    if (!manager.connect(LOCAL, port)) return "Android no confirmó la conexión.";
                    try (var stream = manager.openStream(VERSION_REQUEST);
                         var input = stream.openInputStream()) {
                        String version = new String(input.readNBytes(512), StandardCharsets.UTF_8).trim();
                        return version.isEmpty() ? "Shroot no devolvió su versión." : version;
                    }
                } finally {
                    manager.disconnect();
                }
            });
        });
    }

    private EditText digits(LinearLayout panel, String label, int limit, boolean secret) {
        var field = new EditText(this);
        field.setHint(label);
        field.setContentDescription(label);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | (secret ? InputType.TYPE_NUMBER_VARIATION_PASSWORD : 0));
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        panel.addView(field);
        return field;
    }

    private static int port(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString());
            return value >= 1024 && value <= 65535 ? value : 0;
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private void runCheck(Button pair, Button probe, TextView status,
                          java.util.concurrent.Callable<String> check) {
        pair.setEnabled(false);
        probe.setEnabled(false);
        status.setText("Comprobando…");
        new Thread(() -> {
            String result;
            try {
                result = check.call();
            } catch (Exception exception) {
                Throwable failure = exception;
                while (failure.getCause() != null && failure.getCause() != failure) failure = failure.getCause();
                result = "Android no completó la operación. Comprueba el puerto y la autorización. ("
                        + failure.getClass().getSimpleName()
                        + (failure instanceof android.system.ErrnoException ? " " + ((android.system.ErrnoException) failure).errno : "") + ")";
            }
            String message = result;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                status.setText(message);
                pair.setEnabled(true);
                probe.setEnabled(true);
            });
        }, "casa-wireless-probe").start();
    }

    private ProbeConnection manager() throws Exception {
        if (connection != null) return connection;
        var store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY)) {
            var generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                            KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                            KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .setCertificateSubject(new X500Principal("CN=Casa Wireless Lab"))
                    .build());
            generator.generateKeyPair();
        }
        connection = new ProbeConnection((PrivateKey) store.getKey(KEY, null), store.getCertificate(KEY));
        return connection;
    }

    private static final class ProbeConnection extends AbsAdbConnectionManager {
        private final PrivateKey key;
        private final Certificate certificate;

        ProbeConnection(PrivateKey key, Certificate certificate) {
            this.key = key;
            this.certificate = certificate;
            setApi(Build.VERSION.SDK_INT);
            setTimeout(12, TimeUnit.SECONDS);
        }

        @Override protected PrivateKey getPrivateKey() { return key; }
        @Override protected Certificate getCertificate() { return certificate; }
        @Override protected String getDeviceName() { return "Casa Wireless Lab"; }
    }
}
