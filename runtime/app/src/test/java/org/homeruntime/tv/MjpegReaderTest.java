package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class MjpegReaderTest {
    @Test public void cutsFramesBetweenMarkers() throws Exception {
        var stream = new ByteArrayOutputStream();
        stream.write("--frame\r\nContent-Type: image/jpeg\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        stream.write(new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2, 3, (byte) 0xFF, (byte) 0xD9});
        stream.write("\r\n--frame\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        stream.write(new byte[] {(byte) 0xFF, (byte) 0xD8, 9, (byte) 0xFF, (byte) 0xD9});
        var reader = new MjpegReader(new ByteArrayInputStream(stream.toByteArray()));
        assertEquals(7, reader.next().length);
        assertArrayEquals(new byte[] {(byte) 0xFF, (byte) 0xD8, 9, (byte) 0xFF, (byte) 0xD9}, reader.next());
        assertNull(reader.next());
    }

    @Test public void historyKeepsTimedPointsInOrder() throws Exception {
        var answer = new JSONArray().put(new JSONArray()
                .put(new JSONObject().put("state", "20.5").put("last_changed", "2026-12-20T10:00:00+00:00"))
                .put(new JSONObject().put("state", "21").put("last_changed", "bad"))
                .put(new JSONObject().put("state", "21.4").put("last_changed", "2026-12-20T11:00:00.123+00:00")));
        var points = HomeAssistant.parseHistory(answer);
        assertEquals(2, points.size());
        assertEquals("21.4", points.get(1).state());
        assertTrue(points.get(1).time() > points.get(0).time());
        assertTrue(HomeAssistant.parseHistory(new JSONArray()).isEmpty());
    }
}
