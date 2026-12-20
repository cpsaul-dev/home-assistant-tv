package org.homeruntime.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Keeps the short-lived Home Assistant access token between connections and app starts, so the
 * first request after opening Hogar (or a doorbell notice) does not wait for a token exchange.
 *
 * <p>One token per home (scope). Every connection to that home shares it and only one exchange runs
 * at a time. The copy on disk is encrypted with the Android Keystore through {@link TokenStore}, is
 * bound to the scope (which changes with the server and the refresh credential), and is used only
 * while more than {@link #MIN_REMAINING_MS} of its life is left.
 */
final class AccessTokens {
    static final long MIN_REMAINING_MS = 60_000;
    /** Home Assistant issues 30-minute tokens; never trust a saved lifetime longer than a day. */
    static final long MAX_LIFETIME_MS = 24 * 60 * 60 * 1000L;
    private static final long EXPIRY_MARGIN_MS = 30_000;
    private static final int FORMAT = 1;

    interface Vault {
        String read() throws Exception;
        void write(String value) throws Exception;
        void clear();
    }

    interface Source {
        Token fetch() throws IOException;
    }

    static final class Token {
        final String value;
        final long lifetimeSeconds;

        Token(String value, long lifetimeSeconds) {
            this.value = value;
            this.lifetimeSeconds = lifetimeSeconds;
        }
    }

    private static final class Entry {
        final String token;
        final long savedAt;
        final long expiresAt;

        Entry(String token, long savedAt, long expiresAt) {
            this.token = token;
            this.savedAt = savedAt;
            this.expiresAt = expiresAt;
        }

        boolean usable(long now) {
            // A clock set back makes savedAt lie in the future: do not trust the entry then.
            return now >= savedAt && expiresAt - now > MIN_REMAINING_MS;
        }
    }

    private static final ConcurrentHashMap<String, Entry> MEMORY = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Object> LOCKS = new ConcurrentHashMap<>();
    /** Wall clock, because the saved token must survive a restart of the phone. */
    static LongSupplier clock = System::currentTimeMillis;

    private AccessTokens() {}

    static HomeAssistant.Credential cached(String scope, Vault vault, Source source) {
        return () -> access(scope, vault, source);
    }

    static String access(String scope, Vault vault, Source source) throws IOException {
        synchronized (LOCKS.computeIfAbsent(scope, key -> new Object())) {
            long now = clock.getAsLong();
            var entry = MEMORY.get(scope);
            if (entry != null && entry.usable(now)) return entry.token;
            entry = read(scope, vault);
            if (entry != null && entry.usable(now)) {
                remember(scope, entry);
                return entry.token;
            }
            var fresh = source.fetch();
            if (fresh == null || fresh.value == null || fresh.value.isEmpty()) throw new IOException("Missing access token");
            long now2 = clock.getAsLong();
            long life = Math.min(MAX_LIFETIME_MS, Math.max(0, fresh.lifetimeSeconds * 1000 - EXPIRY_MARGIN_MS));
            entry = new Entry(fresh.value, now2, now2 + life);
            remember(scope, entry);
            try {
                vault.write(new JSONObject().put("format", FORMAT).put("scope", scope).put("token", entry.token)
                        .put("saved_at", entry.savedAt).put("expires_at", entry.expiresAt).toString());
            } catch (Exception ignored) {
                // The token still works from memory; the next start exchanges again.
            }
            return entry.token;
        }
    }

    /** Drops every saved token, for example when the user removes the connection. */
    static void forget(Vault vault) {
        MEMORY.clear();
        vault.clear();
    }

    private static void remember(String scope, Entry entry) {
        MEMORY.keySet().removeIf(key -> !key.equals(scope));
        MEMORY.put(scope, entry);
    }

    private static Entry read(String scope, Vault vault) {
        try {
            String saved = vault.read();
            if (saved == null || saved.isEmpty()) return null;
            var value = new JSONObject(saved);
            if (value.optInt("format") != FORMAT || !scope.equals(value.optString("scope"))) {
                vault.clear();
                return null;
            }
            String token = value.optString("token");
            long savedAt = value.optLong("saved_at");
            long expiresAt = value.optLong("expires_at");
            if (token.isEmpty() || expiresAt - savedAt > MAX_LIFETIME_MS) {
                vault.clear();
                return null;
            }
            return new Entry(token, savedAt, expiresAt);
        } catch (JSONException damaged) {
            vault.clear();
            return null;
        } catch (Exception unreadable) {
            // A lost Keystore key (restore to another phone, reset lock screen) makes it unreadable.
            vault.clear();
            return null;
        }
    }

    static Vault vault(android.content.SharedPreferences preferences) {
        var store = new TokenStore(preferences, "access_");
        return new Vault() {
            @Override public String read() throws Exception { return store.read(); }
            @Override public void write(String value) throws Exception { store.save(preferences.edit(), value); }
            @Override public void clear() { preferences.edit().clear().apply(); }
        };
    }
}
