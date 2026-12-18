package org.casa.runtimecore;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class CloudflareTokenStore {
    private static String alias(File directory) {
        return "firebase".equals(directory.getName()) ? "casa.firebase.v1" : "casa.cloudflare.token.v1";
    }
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private CloudflareTokenStore() {}

    static synchronized boolean exists(File directory) {
        return encrypted(directory).getBaseFile().isFile() || legacy(directory).isFile();
    }

    static synchronized void save(File directory, byte[] token) throws IOException {
        if (token.length == 0) {
            Files.deleteIfExists(legacy(directory).toPath());
            encrypted(directory).delete();
            if (encrypted(directory).getBaseFile().isFile()) throw new IOException("Cannot remove tunnel token");
            return;
        }
        try {
            var cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key(directory,true));
            byte[] iv = cipher.getIV();
            if (iv.length != IV_BYTES) throw new GeneralSecurityException("Unexpected IV size");
            byte[] ciphertext = cipher.doFinal(token);
            byte[] encoded = Arrays.copyOf(iv, IV_BYTES + ciphertext.length);
            System.arraycopy(ciphertext, 0, encoded, IV_BYTES, ciphertext.length);
            byte[] verified = decrypt(directory,encoded);
            try {
                if (!Arrays.equals(token, verified)) throw new GeneralSecurityException("Token verification failed");
            } finally {
                Arrays.fill(verified, (byte) 0);
            }
            var file = encrypted(directory);
            var output = file.startWrite();
            try {
                output.write(encoded);
                file.finishWrite(output);
            } catch (IOException | RuntimeException error) {
                file.failWrite(output);
                throw error;
            }
            if (!Arrays.equals(encoded, file.readFully())) throw new IOException("Token write failed");
            Files.deleteIfExists(legacy(directory).toPath());
        } catch (GeneralSecurityException error) {
            throw new IOException("Cannot encrypt tunnel token", error);
        }
    }

    static synchronized byte[] load(File directory) throws IOException {
        var file = encrypted(directory);
        if (file.getBaseFile().isFile()) {
            try {
                byte[] token = decrypt(directory,file.readFully());
                Files.deleteIfExists(legacy(directory).toPath());
                return token;
            } catch (GeneralSecurityException error) {
                throw new IOException("Cannot decrypt tunnel token", error);
            }
        }
        var original = legacy(directory).toPath();
        if (!Files.isRegularFile(original)) return new byte[0];
        byte[] token = Files.readAllBytes(original);
        try {
            save(directory, token);
            android.util.Log.i("CasaCloudflare", "connector_token_migrated");
            return token;
        } catch (IOException | RuntimeException error) {
            Arrays.fill(token, (byte) 0);
            throw error;
        }
    }

    private static byte[] decrypt(File directory, byte[] encoded) throws GeneralSecurityException, IOException {
        if (encoded.length <= IV_BYTES + TAG_BITS / 8) throw new IOException("Invalid encrypted tunnel token");
        var cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key(directory,false), new GCMParameterSpec(TAG_BITS, encoded, 0, IV_BYTES));
        return cipher.doFinal(encoded, IV_BYTES, encoded.length - IV_BYTES);
    }

    private static SecretKey key(File directory, boolean create) throws GeneralSecurityException, IOException {
        var store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        var existing = store.getKey(alias(directory), null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        if (!create) throw new GeneralSecurityException("Tunnel key missing");
        var generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias(directory),
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private static File legacy(File directory) {
        return new File(directory, "cloudflare-token");
    }

    private static AtomicFile encrypted(File directory) {
        return new AtomicFile(new File(directory, "firebase".equals(directory.getName()) ? "registrations.gcm" : "cloudflare-token.gcm"));
    }
}
