package org.homeruntime.tv;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class MatterQrDecoderTest {
    @Test public void readsPaddedCameraFramesWithEitherPolarity() throws Exception {
        String payload = "MT:TEST-ONLY";
        int size = 448, stride = size + 8;
        var qr = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size);
        var decoder = new MatterQrDecoder();
        for (boolean inverted : new boolean[]{false, true}) {
            var frame = ByteBuffer.allocate(stride * size);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    frame.put(y * stride + x, (byte) (qr.get(x, y) != inverted ? 0 : 255));
                }
            }
            assertEquals(payload, decoder.decode(frame, size, size, stride, 1));
            frame.limit(size);
            assertEquals("", decoder.decode(frame, size, size, stride, 1));
        }
    }
}
