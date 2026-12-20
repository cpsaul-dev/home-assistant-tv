package org.casa.runtimecore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Sends one notice to several phones in parallel and reuses the Google access token. */
final class PushSender {
    interface Authorizer {
        /** Returns a fresh access token and its lifetime in seconds. */
        Token authorize() throws Exception;
    }

    interface Delivery {
        /** Sends to one phone. Throws {@link Rejected} with the HTTP status when FCM refuses it. */
        void send(String bearer, String phoneToken) throws Exception;
    }

    static final class Token {
        private final String value;
        private final long lifetimeSeconds;
        Token(String value, long lifetimeSeconds) {
            this.value = value;
            this.lifetimeSeconds = lifetimeSeconds;
        }
        String value() { return value; }
        long lifetimeSeconds() { return lifetimeSeconds; }
    }

    static final class Rejected extends IOException {
        final int status;
        Rejected(int status) {
            super("FCM HTTP " + status);
            this.status = status;
        }
    }

    static final class Result {
        private final int sent;
        private final int failed;
        private final List<String> unregistered;
        Result(int sent, int failed, List<String> unregistered) {
            this.sent = sent;
            this.failed = failed;
            this.unregistered = unregistered;
        }
        int sent() { return sent; }
        int failed() { return failed; }
        List<String> unregistered() { return unregistered; }
    }

    interface Clock { long millis(); }

    static final long REFRESH_MARGIN_MS = 5 * 60_000;
    private final Authorizer authorizer;
    private final Clock clock;
    private String bearer;
    private long expiresAt;

    PushSender(Clock clock, Authorizer authorizer) {
        this.authorizer = authorizer;
        this.clock = clock;
    }

    synchronized void forget() {
        bearer = null;
        expiresAt = 0;
    }

    private synchronized String bearer(boolean renew) throws Exception {
        long now = clock.millis();
        if (renew || bearer == null || now >= expiresAt - REFRESH_MARGIN_MS) {
            Token token = authorizer.authorize();
            bearer = token.value();
            expiresAt = now + Math.max(0, token.lifetimeSeconds()) * 1000;
        }
        return bearer;
    }

    /** {@code phones} maps a phone key to its FCM token. Waits at most {@code deadlineMs} in total. */
    Result send(ExecutorService pool, Map<String, String> phones, long deadlineMs, Delivery delivery)
            throws InterruptedException {
        if (phones.isEmpty()) return new Result(0, 0, List.of());
        final String first;
        try {
            first = bearer(false);
        } catch (Exception error) {
            return new Result(0, phones.size(), List.of());
        }
        var keys = new ArrayList<String>();
        var tasks = new ArrayList<Future<Integer>>();
        for (var phone : phones.entrySet()) {
            keys.add(phone.getKey());
            tasks.add(pool.submit(() -> deliver(delivery, first, phone.getValue())));
        }
        long end = clock.millis() + deadlineMs;
        int sent = 0, failed = 0;
        var unregistered = new ArrayList<String>();
        for (int i = 0; i < tasks.size(); i++) {
            int outcome;
            try {
                outcome = tasks.get(i).get(Math.max(1, end - clock.millis()), TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException error) {
                tasks.get(i).cancel(true);
                outcome = 0;
            }
            if (outcome == 1) sent++;
            else {
                failed++;
                if (outcome == 404) unregistered.add(keys.get(i));
            }
        }
        return new Result(sent, failed, unregistered);
    }

    /** 1 when delivered, 404 when the phone no longer exists, 0 for any other failure. */
    private int deliver(Delivery delivery, String token, String phone) {
        try {
            try {
                delivery.send(token, phone);
            } catch (Rejected rejected) {
                if (rejected.status != 401) throw rejected;
                delivery.send(bearer(true), phone);
            }
            return 1;
        } catch (Rejected rejected) {
            return rejected.status == 404 ? 404 : 0;
        } catch (Exception error) {
            return 0;
        }
    }
}
