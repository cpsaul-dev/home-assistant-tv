package org.homeruntime.tv;

import java.io.*;
import java.util.function.IntConsumer;
import java.security.*;
import java.util.Locale;
import java.math.BigInteger;

final class ServerPackage {
    static final String RELEASE = "https://github.com/cpsaul-dev/home-assistant-tv/releases/download/casa-server-v0.2.19/casa-server.apk";
    static final long LENGTH = 968334688L;
    static final String SHA = "3511633535e05c9a936ded5973692d7d510f9abdf38d51327a5907ccdb54dd1a";

    static void copy(InputStream in, OutputStream out, long expected, String hash, IntConsumer report)
            throws IOException, NoSuchAlgorithmException {
        var digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[131072];
        int previous = -1;
        long total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            total += n;
            if (total > expected || Thread.currentThread().isInterrupted()) throw new IOException();
            digest.update(buffer, 0, n);
            out.write(buffer, 0, n);
            int progress = (int)(100L * total / expected);
            if (progress != previous) report.accept(previous = progress);
        }
        if (total != expected || !hash.equals(String.format(Locale.ROOT,"%064x",new BigInteger(1,digest.digest()))))
            throw new IOException("Unexpected server package");
    }
}
