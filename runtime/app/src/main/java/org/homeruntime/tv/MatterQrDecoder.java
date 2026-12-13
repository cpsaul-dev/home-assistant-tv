package org.homeruntime.tv;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.nio.ByteBuffer;
import java.util.Map;

final class MatterQrDecoder {
    private final QRCodeReader reader = new QRCodeReader();
    private byte[] luminance = new byte[0];

    String decode(ByteBuffer source, int width, int height, int rowStride, int pixelStride) {
        int start = source.position();
        if (width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0
                || start + (long) (height - 1) * rowStride + (long) (width - 1) * pixelStride >= source.limit()) {
            return "";
        }
        int size = Math.multiplyExact(width, height);
        if (luminance.length != size) luminance = new byte[size];
        var pixels = source.duplicate();
        for (int row = 0; row < height; row++) {
            int offset = start + row * rowStride;
            if (pixelStride == 1) {
                pixels.position(offset);
                pixels.get(luminance, row * width, width);
            } else {
                for (int col = 0; col < width; col++) {
                    luminance[row * width + col] = pixels.get(offset + col * pixelStride);
                }
            }
        }
        var image = new PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false);
        String result = read(image);
        if (!result.isEmpty()) return result;
        result = read(image.invert());
        if (!result.isEmpty()) return result;
        int insetX = width / 8;
        int insetY = height / 8;
        if (insetX == 0 || insetY == 0) return "";
        return read(image.crop(insetX, insetY, width - 2 * insetX, height - 2 * insetY));
    }

    private String read(LuminanceSource source) {
        try {
            return reader.decode(new BinaryBitmap(new HybridBinarizer(source)),
                    Map.of(DecodeHintType.TRY_HARDER, Boolean.TRUE)).getText();
        } catch (ReaderException notDecoded) {
            return "";
        } finally {
            reader.reset();
        }
    }
}
