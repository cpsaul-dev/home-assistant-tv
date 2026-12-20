package org.casa.runtimecore;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Run: javac -d out ServerBackup.java tests/ServerBackupTest.java && java -cp out org.casa.runtimecore.ServerBackupTest [file.tar.gz] */
public final class ServerBackupTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("casa-backup-test");
        write(root.resolve("config/configuration.yaml"), "homeassistant:\n");
        write(root.resolve("config/.storage/core.config_entries"), "{\"a\":1}");
        String deep = "config/custom_components/" + "x".repeat(60) + "/" + "y".repeat(60) + "/file.py";
        write(root.resolve(deep), "print('long')\n");
        write(root.resolve("config/backups/old.tar"), "skip me");
        write(root.resolve("matter-lab-data/chip.json"), "{\"fabric\":true}");
        byte[] big = new byte[700_000];
        new java.util.Random(1).nextBytes(big);
        Files.createDirectories(root.resolve("config"));
        Files.write(root.resolve("config/home-assistant_v2.db"), big);

        var archive = new ByteArrayOutputStream();
        int files = ServerBackup.export(root.toFile(), "config", "0.2.26", archive);
        check(files == 5, "five files exported, backups folder skipped: " + files);
        if (args.length > 0) Files.write(Path.of(args[0]), archive.toByteArray());

        // Change the live data, then restore the copy over it.
        write(root.resolve("config/configuration.yaml"), "changed:\n");
        write(root.resolve("matter-lab-data/chip.json"), "{}");
        String staged = ServerBackup.unpack(root.toFile(), new ByteArrayInputStream(archive.toByteArray()));
        check(staged.equals("config"), "configuration found");
        ServerBackup.activate(root.toFile(), staged, "config");
        check(read(root.resolve("config/configuration.yaml")).equals("homeassistant:\n"), "configuration restored");
        check(read(root.resolve("matter-lab-data/chip.json")).equals("{\"fabric\":true}"), "matter restored");
        check(read(root.resolve(deep)).equals("print('long')\n"), "long name restored");
        check(java.util.Arrays.equals(Files.readAllBytes(root.resolve("config/home-assistant_v2.db")), big), "database restored");
        check(read(root.resolve("config.before-restore/configuration.yaml")).equals("changed:\n"), "previous kept");
        check(!Files.exists(root.resolve("restore-staging")), "staging removed");

        // A copy restores into the folder name in use on this device.
        String again = ServerBackup.unpack(root.toFile(), new ByteArrayInputStream(archive.toByteArray()));
        ServerBackup.activate(root.toFile(), again, "migration-config");
        check(Files.isRegularFile(root.resolve("migration-config/configuration.yaml")), "restored into the active layout");

        // Names that leave the allowed folders are refused.
        check(ServerBackup.safeName("config/../../etc/x") == null, "parent refused");
        check(ServerBackup.safeName("/config/x") == null, "absolute refused");
        check(ServerBackup.safeName("library/names/x") == null, "other folder refused");
        check(ServerBackup.safeName("config/.storage/auth") != null, "config file allowed");

        // A truncated copy changes nothing.
        byte[] cut = java.util.Arrays.copyOf(archive.toByteArray(), archive.size() / 2);
        boolean failed = false;
        try { ServerBackup.unpack(root.toFile(), new ByteArrayInputStream(cut)); }
        catch (java.io.IOException expected) { failed = true; }
        ServerBackup.discardStaging(root.toFile());
        check(failed, "truncated copy rejected");
        System.out.println("14 server backup checks passed");
    }

    private static void write(Path path, String text) throws Exception {
        Files.createDirectories(path.getParent());
        Files.write(path, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
