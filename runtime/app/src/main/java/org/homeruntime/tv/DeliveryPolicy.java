package org.homeruntime.tv;

/** Persistent notification listeners, independent of the visible dashboard. */
final class DeliveryPolicy {
    private DeliveryPolicy() {}

    static boolean socketMode(String mode) {
        return "ntfy".equals(mode) || MobileChannel.MODE.equals(mode);
    }

    static boolean needsWatcher(String mode, boolean selected, boolean verified) {
        return selected && !"fcm".equals(mode) && !verified;
    }
}
