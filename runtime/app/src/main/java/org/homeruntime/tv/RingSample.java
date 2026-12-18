package org.homeruntime.tv;

import android.media.*;
import android.util.Base64;
import java.io.*;
import java.nio.*;
import static java.nio.charset.StandardCharsets.US_ASCII;

/** A single in-memory sample. Only a user-selected document gets a persistent copy. */
final class RingSample {
    private static final int RATE = 48000, SIZE = RATE * 2 * 5;
    private final byte[] pcm;
    private AudioTrack player;

    RingSample(String encoded) {
        if (encoded.length() != SIZE / 3 * 4) throw new IllegalArgumentException();
        pcm = Base64.decode(encoded,Base64.NO_WRAP);
        if (pcm.length != SIZE) throw new IllegalArgumentException();
    }

    void play() {
        stop();
        player = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(SIZE).build();
        if (player.write(pcm,0,SIZE) != SIZE) throw new IllegalStateException();
        player.play();
    }

    void stop() {
        if (player != null) player.release();
        player = null;
    }

    void write(OutputStream stream) throws IOException {
        var header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes(US_ASCII)).putInt(36+SIZE).put("WAVEfmt ".getBytes(US_ASCII))
              .putInt(16).putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2)
              .putShort((short)2).putShort((short)16).put("data".getBytes(US_ASCII)).putInt(SIZE);
        stream.write(header.array());
        stream.write(pcm);
    }
}
