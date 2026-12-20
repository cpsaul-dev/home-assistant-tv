package org.casa.runtimecore;

public final class GattSlotsTest {
    public static void main(String[] args) {
        // Android allows about seven LE links and the Streamer remote uses one: Casa offers a few, not all.
        check(GattSlots.LIMIT >= 2 && GattSlots.LIMIT <= 5);

        var slots = new GattSlots<String>(3);
        check(slots.claim("AA:00:00:00:00:01", "kettle").granted);
        check(slots.claim("AA:00:00:00:00:02", "plant").granted);
        check(slots.claim("AA:00:00:00:00:03", "lock").granted);
        check(slots.inUse() == 3);

        // Full: another device is refused and nothing is replaced.
        var refused = slots.claim("AA:00:00:00:00:04", "thermometer");
        check(!refused.granted && refused.replaced == null && slots.inUse() == 3);

        // The same device reconnecting replaces its stale link even when full, whatever the letter case.
        var again = slots.claim("aa:00:00:00:00:01", "kettle-2");
        check(again.granted && "kettle".equals(again.replaced) && slots.inUse() == 3);

        // The stale session ending later does not free the new session's slot.
        slots.release("AA:00:00:00:00:01", "kettle");
        check(slots.inUse() == 3);
        check(!slots.claim("AA:00:00:00:00:04", "thermometer").granted);

        // A real disconnect frees the slot for the next device.
        slots.release("AA:00:00:00:00:02", "plant");
        check(slots.inUse() == 2);
        check(slots.claim("AA:00:00:00:00:04", "thermometer").granted);

        // Closing returns every holder to close and refuses new links.
        var all = slots.closeAll();
        check(all.size() == 3 && all.contains("kettle-2") && all.contains("lock") && all.contains("thermometer"));
        check(!slots.claim("AA:00:00:00:00:05", "late").granted && slots.inUse() == 0);
        System.out.println("12 GATT slot checks passed");
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
