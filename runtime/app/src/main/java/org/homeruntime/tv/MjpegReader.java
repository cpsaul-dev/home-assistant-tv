package org.homeruntime.tv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Reads JPEG frames from Home Assistant's camera_proxy_stream (multipart/x-mixed-replace).
 * Frames are cut at the JPEG start and end markers, so it works with or without Content-Length.
 */
final class MjpegReader {
    static final int MAX_FRAME = 6 * 1024 * 1024;
    private final InputStream input;
    private final byte[] buffer = new byte[16 * 1024];
    private int length;
    private int position;

    MjpegReader(InputStream input) {
        this.input = input;
    }

    /** The next whole JPEG, or null at the end of the stream. */
    byte[] next() throws IOException {
        var frame = new ByteArrayOutputStream();
        int previous = -1;
        boolean inside = false;
        while (true) {
            int value = read();
            if (value < 0) return null;
            if (!inside) {
                if (previous == 0xFF && value == 0xD8) {
                    inside = true;
                    frame.reset();
                    frame.write(0xFF);
                    frame.write(0xD8);
                }
            } else {
                frame.write(value);
                if (frame.size() > MAX_FRAME) throw new IOException("Frame too large");
                if (previous == 0xFF && value == 0xD9) return frame.toByteArray();
            }
            previous = value;
        }
    }

    private int read() throws IOException {
        if (position >= length) {
            length = input.read(buffer);
            position = 0;
            if (length <= 0) return -1;
        }
        return buffer[position++] & 0xFF;
    }
}
