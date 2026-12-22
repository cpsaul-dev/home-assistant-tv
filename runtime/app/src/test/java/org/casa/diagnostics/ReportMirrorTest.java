package org.casa.diagnostics;

import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ReportMirrorTest {
    @Rule public TemporaryFolder root=new TemporaryFolder();

    @Test public void restrictLegacyFilesReadReplaceAndRevoke() throws Exception {
        var dir=root.newFolder("technical-reports-core").toPath();
        var state=dir.resolve("state.json");
        var tmp=dir.resolve("state.json.tmp");
        Files.write(state,new byte[]{1});
        Files.setPosixFilePermissions(state,PosixFilePermissions.fromString("rw-r--r--"));
        Files.write(tmp,new byte[]{2});
        TechnicalReports.Mirror.replace(state,new byte[]{3});
        assertEquals("rwx------",PosixFilePermissions.toString(Files.getPosixFilePermissions(dir)));
        assertEquals("rw-------",PosixFilePermissions.toString(Files.getPosixFilePermissions(state)));
        assertArrayEquals(new byte[]{3},Files.readAllBytes(state));
        assertFalse(Files.exists(tmp));
        TechnicalReports.Mirror.replace(state,new byte[]{4});
        assertArrayEquals(new byte[]{4},Files.readAllBytes(state));
        Files.write(tmp,new byte[]{5});
        TechnicalReports.Mirror.replace(state,null);
        TechnicalReports.Mirror.replace(state,null);
        assertFalse(Files.exists(tmp));
        assertFalse(Files.exists(state));
    }
}
