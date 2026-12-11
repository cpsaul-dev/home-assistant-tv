package org.homeruntime.tv;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

final class ShizukuSetup {
    static final String PACKAGE = "moe.shizuku.privileged.api";
    private static final String APK = "shizuku.apk";
    private static final String SHA256 = "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f";

    private ShizukuSetup() {}

    static Intent allowPackageInstall(Activity activity) {
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName()));
    }

    static Intent prepareInstaller(Activity activity) throws IOException {
        File folder = new File(activity.getCacheDir(), "installers");
        Files.createDirectories(folder.toPath());
        File installer = new File(folder, APK);
        final MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
        try (var source = new DigestInputStream(activity.getAssets().open(APK), sha)) {
            Files.copy(source, installer.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        byte[] expected = new byte[32];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = (byte) Integer.parseInt(SHA256.substring(i * 2, i * 2 + 2), 16);
        }
        if (!Arrays.equals(expected, sha.digest())) {
            Files.deleteIfExists(installer.toPath());
            throw new IOException("La copia incluida de Shizuku no coincide con la versión verificada.");
        }
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".packages", installer);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
