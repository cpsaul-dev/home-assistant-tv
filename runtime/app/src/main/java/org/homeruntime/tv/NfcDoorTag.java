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

    static void write(Tag tag, String action) throws IOException, FormatException {
        var message = new NdefMessage(NdefRecord.createMime(MIME, action.getBytes(StandardCharsets.US_ASCII)));
        try (Ndef ndef = Ndef.get(tag)) {
            if (ndef != null) {
                ndef.connect();
                if (!ndef.isWritable()) throw new WriteFailure(R.string.nfc_tag_read_only);
                if (ndef.getMaxSize() < message.toByteArray().length) {
                    throw new WriteFailure(R.string.nfc_tag_capacity);
                }
                NdefMessage previous = ndef.getNdefMessage();
                if (previous != null) {
                    for (NdefRecord record : previous.getRecords()) {
                        if (record.getTnf() != NdefRecord.TNF_EMPTY) {
                            throw new WriteFailure(R.string.nfc_tag_has_data);
                        }
                    }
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
    static String action(Intent intent) throws IOException, FormatException {
        if (!NfcAdapter.ACTION_NDEF_DISCOVERED.equals(intent.getAction()) || !MIME.equals(intent.getType())) return null;
        Tag tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG);
        if (tag == null) return null;
        NdefMessage message;
        try (Ndef ndef = Ndef.get(tag)) {
            if (ndef == null) return null;
            ndef.connect();
            message = ndef.getNdefMessage();
        }
        if (message == null) return null;
        NdefRecord[] records = message.getRecords();
        if (records.length != 1 || records[0].getTnf() != NdefRecord.TNF_MIME_MEDIA
                || !Arrays.equals(records[0].getType(), TYPE) || records[0].getPayload().length != 36) return null;
        String id = new String(records[0].getPayload(), StandardCharsets.US_ASCII);
        return id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") ? id : null;
    }
}
