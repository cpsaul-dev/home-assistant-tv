package org.homeruntime.tv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.function.Consumer;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The alarm code kept on this phone for disarming with a fingerprint. It is encrypted with a
 * Keystore key that only a strong biometric can unlock, never leaves the phone and is optional.
 */
final class AlarmFingerprint {
    private static final String ALIAS = "hogar-alarm-code";
    private static final String PREFS = "alarm_fingerprint";

    /** What reading the code gave: the code, nothing (cancelled), or a key that is no longer valid. */
    record Result(String code, boolean invalid) {}

    private AlarmFingerprint() {}

    static boolean supported(Context context) {
        if (Build.VERSION.SDK_INT < 30) return false;
        var manager = context.getSystemService(BiometricManager.class);
        return manager != null && manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                == BiometricManager.BIOMETRIC_SUCCESS;
    }

    static boolean saved(Context context) {
        return Build.VERSION.SDK_INT >= 30 && !prefs(context).getString("ciphertext", "").isEmpty();
    }

    static void forget(Context context) {
        prefs(context).edit().clear().apply();
        try {
            var store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            store.deleteEntry(ALIAS);
        } catch (Exception ignored) {
            // Nothing stored, or the Keystore is unavailable: the preferences are gone either way.
        }
    }

    /** Asks for the fingerprint and stores {@code code} encrypted; reports whether it was saved. */
    static void save(Activity host, String code, Consumer<Boolean> done) {
        if (Build.VERSION.SDK_INT < 30) {
            done.accept(false);
            return;
        }
        Cipher cipher;
        try {
            forget(host);
            cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, newKey());
        } catch (Exception error) {
            done.accept(false);
            return;
        }
        prompt(host, host.getString(R.string.alarm_fingerprint), host.getString(R.string.alarm_fingerprint_save),
                host.getString(R.string.setup_guide_back), cipher, unlocked -> {
                    if (unlocked == null) {
                        done.accept(false);
                        return;
                    }
                    try {
                        byte[] sealed = unlocked.doFinal(code.getBytes(StandardCharsets.UTF_8));
                        prefs(host).edit()
                                .putString("ciphertext", Base64.encodeToString(sealed, Base64.NO_WRAP))
                                .putString("iv", Base64.encodeToString(unlocked.getIV(), Base64.NO_WRAP))
                                .apply();
                        done.accept(true);
                    } catch (Exception error) {
                        done.accept(false);
                    }
                });
    }

    /** Asks for the fingerprint and gives back the stored code. */
    static void read(Activity host, CharSequence subtitle, Consumer<Result> done) {
        if (Build.VERSION.SDK_INT < 30 || !saved(host)) {
            done.accept(new Result(null, false));
            return;
        }
        var stored = prefs(host);
        Cipher cipher;
        try {
            var store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            var key = (SecretKey) store.getKey(ALIAS, null);
            if (key == null) throw new KeyPermanentlyInvalidatedException();
            cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(128, Base64.decode(stored.getString("iv", ""), Base64.NO_WRAP)));
        } catch (KeyPermanentlyInvalidatedException changed) {
            // A fingerprint was added or removed since: the code has to be saved again.
            forget(host);
            done.accept(new Result(null, true));
            return;
        } catch (Exception error) {
            done.accept(new Result(null, false));
            return;
        }
        prompt(host, host.getString(R.string.alarm_fingerprint_disarm_title), subtitle,
                host.getString(R.string.alarm_use_code), cipher, unlocked -> {
                    if (unlocked == null) {
                        done.accept(new Result(null, false));
                        return;
                    }
                    try {
                        byte[] plain = unlocked.doFinal(Base64.decode(stored.getString("ciphertext", ""), Base64.NO_WRAP));
                        done.accept(new Result(new String(plain, StandardCharsets.UTF_8), false));
                    } catch (Exception error) {
                        done.accept(new Result(null, false));
                    }
                });
    }

    @androidx.annotation.RequiresApi(30)
    private static SecretKey newKey() throws Exception {
        var generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build());
        return generator.generateKey();
    }

    @androidx.annotation.RequiresApi(30)
    private static void prompt(Activity host, CharSequence title, CharSequence subtitle, CharSequence negative,
                               Cipher cipher, Consumer<Cipher> done) {
        var signal = new CancellationSignal();
        boolean[] answered = {false};
        Consumer<Cipher> once = value -> {
            if (answered[0]) return;
            answered[0] = true;
            done.accept(value);
        };
        var prompt = new BiometricPrompt.Builder(host)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setConfirmationRequired(false)
                .setNegativeButton(negative, host.getMainExecutor(), (dialog, button) -> once.accept(null))
                .build();
        prompt.authenticate(new BiometricPrompt.CryptoObject(cipher), signal, host.getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        var crypto = result.getCryptoObject();
                        once.accept(crypto == null ? null : crypto.getCipher());
                    }

                    @Override public void onAuthenticationError(int code, CharSequence message) {
                        once.accept(null);
                    }
                });
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
