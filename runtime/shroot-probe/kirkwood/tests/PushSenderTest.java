package org.casa.runtimecore;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class PushSenderTest {
    public static void main(String[] args) throws Exception {
        var pool = Executors.newFixedThreadPool(4);
        var now = new AtomicLong(1_000_000);
        var tokens = new AtomicInteger();
        var calls = new AtomicInteger();
        PushSender.Authorizer authorizer = () -> new PushSender.Token("t" + tokens.incrementAndGet(), 3600);
        PushSender.Delivery delivery = (bearer, phone) -> {
            calls.incrementAndGet();
            if (phone.equals("slow")) Thread.sleep(3_000);
            else if (phone.equals("gone")) throw new PushSender.Rejected(404);
            else if (phone.equals("expired") && bearer.equals("t1")) throw new PushSender.Rejected(401);
        };
        var sender = new PushSender(System::currentTimeMillis, authorizer);

        // Ten sends reuse one access token.
        for (int i = 0; i < 10; i++) sender.send(pool, java.util.Map.of("a", "ok"), 2_000, delivery);
        check(tokens.get() == 1);

        // A slow phone does not hold back the others, and a gone phone is reported for removal.
        var phones = new LinkedHashMap<String, String>();
        phones.put("u.1", "ok");
        phones.put("u.2", "slow");
        phones.put("u.3", "gone");
        long started = System.currentTimeMillis();
        var result = sender.send(pool, phones, 1_000, delivery);
        long took = System.currentTimeMillis() - started;
        check(result.sent() == 1 && result.failed() == 2);
        check(result.unregistered().equals(List.of("u.3")));
        check(took < 2_000);

        // A 401 renews the token once and retries that phone.
        var renew = new PushSender(now::get, authorizer);
        tokens.set(0);
        var retried = renew.send(pool, java.util.Map.of("u.4", "expired"), 2_000, delivery);
        check(retried.sent() == 1 && tokens.get() == 2);

        // The token is renewed five minutes before it expires.
        tokens.set(0);
        var clocked = new PushSender(now::get, authorizer);
        clocked.send(pool, java.util.Map.of("a", "ok"), 2_000, delivery);
        now.addAndGet(3600_000 - PushSender.REFRESH_MARGIN_MS - 1);
        clocked.send(pool, java.util.Map.of("a", "ok"), 2_000, delivery);
        check(tokens.get() == 1);
        now.addAndGet(2);
        clocked.send(pool, java.util.Map.of("a", "ok"), 2_000, delivery);
        check(tokens.get() == 2);

        pool.shutdownNow();
        System.out.println("6 push sender checks passed");
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
