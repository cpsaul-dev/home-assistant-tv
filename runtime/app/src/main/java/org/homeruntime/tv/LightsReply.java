package org.homeruntime.tv;

enum LightsReply {
    STALE, KEEP, OFF;

    static LightsReply resolve(String request, String pending, boolean approved) {
        if (request == null || request.isEmpty() || !request.equals(pending)) return STALE;
        return approved ? OFF : KEEP;
    }
}
