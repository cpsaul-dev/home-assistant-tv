package org.homeruntime.tv;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.UUID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class NfcDoorTagTest {
    private static final UUID ID = UUID.fromString("1e294a62-0c44-4e1b-afd9-03dfdd61d5b1");
    private static final byte[] UID = {4, 1, 2, 3, 4, 5, 6};
    private static final String PASSWORD = "fixture-door-passphrase";

    @Test public void encryptedPayloadRequiresPasswordAndOriginalTagId() throws Exception {
        byte[] ciphertext = NfcDoorTag.encrypt(uuidBytes(), PASSWORD, UID);
        var scan = new NfcDoorTag.Scan(ciphertext, UID);

        assertTrue(scan.encrypted());
        assertEquals(ID.toString(), NfcDoorTag.action(scan, PASSWORD));
        assertThrows(GeneralSecurityException.class, () -> NfcDoorTag.action(scan, "incorrect-password"));
        byte[] otherTag = {4, 6, 5, 4, 3, 2, 1};
        assertThrows(GeneralSecurityException.class,
                () -> NfcDoorTag.action(new NfcDoorTag.Scan(ciphertext, otherTag), PASSWORD));
    }

    @Test public void readsBothPreviousPayloadRepresentations() throws Exception {
        byte[] legacy = ID.toString().getBytes(StandardCharsets.US_ASCII);
        assertEquals(ID.toString(), NfcDoorTag.action(new NfcDoorTag.Scan(legacy, UID), ""));
        assertEquals(ID.toString(), NfcDoorTag.action(new NfcDoorTag.Scan(uuidBytes(), UID), ""));
    }

    private static byte[] uuidBytes() {
        return ByteBuffer.allocate(16).putLong(ID.getMostSignificantBits())
                .putLong(ID.getLeastSignificantBits()).array();
    }
}
