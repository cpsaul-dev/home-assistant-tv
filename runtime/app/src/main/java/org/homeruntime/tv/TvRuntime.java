package org.homeruntime.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.content.pm.PackageManager;

record TvRuntime(boolean starting, int port) {
    static final TvRuntime NONE = new TvRuntime(false, 0);
    static boolean local(String url) { return url.matches("http://127[.]0[.]0[.]1:[0-9]{4,5}"); }

    static TvRuntime read(Context context, String url) {
        if (!local(url)) return NONE;
        try {
            var pm = context.getPackageManager();
            var provider = pm.resolveContentProvider("org.casa.runtimecore.endpoint", 0);
            if (provider == null || !"org.casa.runtimecore".equals(provider.packageName)
                    || pm.checkSignatures(context.getPackageName(), provider.packageName) != PackageManager.SIGNATURE_MATCH)
                return NONE;
            var data = context.getContentResolver().call(Uri.parse("content://org.casa.runtimecore.endpoint"), "status", null, null);
            if (data == null) return NONE;
            if (data.getBoolean("starting")) return new TvRuntime(true, 0);
            int next = data.getInt("port");
            if (next >= 1024 && next <= 65535 && next != Uri.parse(url).getPort()) return new TvRuntime(false, next);
        } catch (RuntimeException ignored) { }
        return NONE;
    }
}
