package org.homeruntime.tv;

import static org.junit.Assert.*;
import java.io.*;
import org.junit.Test;

public class ServerPackageTest {
    @Test public void acceptsOnlyPinnedSizeAndDigest() throws Exception {
        String digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        var out = new ByteArrayOutputStream();
        ServerPackage.copy(new ByteArrayInputStream("abc".getBytes()),out,3,digest,n -> {});
        assertEquals("abc",out.toString());
        for (String invalid : new String[]{"ab","abcd","abd"})
            assertThrows(IOException.class,() -> ServerPackage.copy(new ByteArrayInputStream(invalid.getBytes()),
                    new ByteArrayOutputStream(),3,digest,n -> {}));
    }
}
