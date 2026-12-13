package org.homeruntime.tv;

import android.content.Intent;
import android.nfc.FormatException;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class NfcDoorTag {
    static final String MIME = "application/vnd.homeruntime.casa.action";
    private static final byte[] TYPE = MIME.getBytes(StandardCharsets.US_ASCII);

    private NfcDoorTag() {}

    static final class WriteFailure extends IOException {
        final int message;

        WriteFailure(int message) {
            this.message = message;
        }
    }

    record Scan(byte[] payload, byte[] uid) {
        boolean encrypted() {
            return payload.length == 61 && payload[0] == 1;
        }
    }

    static NdefMessage payload(String action, String password, byte[] uid) throws java.security.GeneralSecurityException {
        var uuid = java.util.UUID.fromString(action);
        byte[] id = java.nio.ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits()).array();
        byte[] data = password.isEmpty() ? id : encrypt(id, password, uid);
        return new NdefMessage(NdefRecord.createMime(MIME, data));
    }

    static byte[] encrypt(byte[] id, String password, byte[] uid) throws java.security.GeneralSecurityException {
        var random = new java.security.SecureRandom();
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        random.nextBytes(salt);
        random.nextBytes(iv);
        var cipher = cipher(javax.crypto.Cipher.ENCRYPT_MODE, password, salt, iv, uid);
        return java.nio.ByteBuffer.allocate(61).put((byte) 1).put(salt).put(iv).put(cipher.doFinal(id)).array();
    }

    private static javax.crypto.Cipher cipher(int mode, String password, byte[] salt, byte[] iv, byte[] uid)
            throws java.security.GeneralSecurityException {
        var keySpec = new javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 600_000, 256);
        byte[] key = null;
        try {
            key = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(keySpec).getEncoded();
            var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                    new javax.crypto.spec.GCMParameterSpec(128, iv));
            cipher.updateAAD(uid);
            return cipher;
        } finally {
            keySpec.clearPassword();
            if (key != null) Arrays.fill(key, (byte) 0);
        }
    }

    static void write(Tag tag, NdefMessage message) throws IOException, FormatException {
        try (Ndef ndef = Ndef.get(tag)) {
            if (ndef != null) {
                ndef.connect();
                if (!ndef.isWritable()) throw new WriteFailure(R.string.nfc_tag_read_only);
                if (ndef.getMaxSize() < message.toByteArray().length) {
                    throw new WriteFailure(R.string.nfc_tag_capacity);
                }
                ndef.writeNdefMessage(message);
                return;
            }
        }
        try (NdefFormatable blank = NdefFormatable.get(tag)) {
            if (blank == null) throw new WriteFailure(R.string.nfc_tag_unsupported);
            blank.connect();
            blank.format(message);
        }
    }

    @SuppressWarnings("deprecation")
    static Scan scan(Intent intent) throws IOException, FormatException {
        if (!NfcAdapter.ACTION_NDEF_DISCOVERED.equals(intent.getAction()) || !MIME.equals(intent.getType())) return null;
        Tag tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG);
        if (tag == null || tag.getId() == null) return null;
        NdefMessage message;
        try (Ndef ndef = Ndef.get(tag)) {
            if (ndef == null) return null;
            ndef.connect();
            // The dispatch already includes an NDEF snapshot. Validate contact, then avoid a second RF read.
            message = ndef.getCachedNdefMessage();
            if (message == null) message = ndef.getNdefMessage();
        }
        if (message == null) return null;
        NdefRecord[] records = message.getRecords();
        if (records.length != 1 || records[0].getTnf() != NdefRecord.TNF_MIME_MEDIA
                || !Arrays.equals(records[0].getType(), TYPE)) return null;
        return new Scan(records[0].getPayload(), tag.getId());
    }

    static String action(Scan scan, String password) throws java.security.GeneralSecurityException {
        if (scan == null) return null;
        byte[] payload = scan.payload();
        if (scan.encrypted()) {
            var nonce = java.nio.ByteBuffer.wrap(payload);
            nonce.get();
            byte[] salt = new byte[16];
            byte[] iv = new byte[12];
            nonce.get(salt).get(iv);
            var cipher = cipher(javax.crypto.Cipher.DECRYPT_MODE, password, salt, iv, scan.uid());
            payload = cipher.doFinal(payload, nonce.position(), nonce.remaining());
        }
        if (payload.length == 16) {
            var bytes = java.nio.ByteBuffer.wrap(payload);
            return new java.util.UUID(bytes.getLong(), bytes.getLong()).toString();
        }
        if (payload.length != 36) return null;
        String id = new String(payload, StandardCharsets.US_ASCII);
        return id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") ? id : null;
    }
}
