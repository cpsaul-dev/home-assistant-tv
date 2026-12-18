package org.homeruntime.tv;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class TokenStore {
    private static final String ALIAS = "home-runtime-api";
    private final SharedPreferences preferences;

    private final String prefix;

    TokenStore(SharedPreferences preferences) { this(preferences, ""); }

    TokenStore(SharedPreferences preferences, String prefix) {
        this.preferences = preferences;
        this.prefix = prefix;
    }

    private Cipher cipher(int operation, GCMParameterSpec params) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        if (params == null) cipher.init(operation, key());
        else cipher.init(operation, key(), params);
        if (!prefix.isEmpty()) cipher.updateAAD(prefix.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    String read() throws Exception {
        String encoded = preferences.getString(prefix + "ciphertext", "");
        if (encoded.isEmpty()) return "";
        Cipher cipher = cipher(Cipher.DECRYPT_MODE, new GCMParameterSpec(128,
                Base64.decode(preferences.getString(prefix + "iv", ""), Base64.DEFAULT)));
        return new String(cipher.doFinal(Base64.decode(encoded, Base64.DEFAULT)), StandardCharsets.UTF_8);
    }

    void save(SharedPreferences.Editor editor, String token) throws Exception {
        Cipher cipher = cipher(Cipher.ENCRYPT_MODE, null);
        editor.putString(prefix + "iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString(prefix + "ciphertext", Base64.encodeToString(
                        cipher.doFinal(token.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP));
        if (!editor.commit()) throw new IllegalStateException("No se pudo guardar la conexión.");
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }
}
