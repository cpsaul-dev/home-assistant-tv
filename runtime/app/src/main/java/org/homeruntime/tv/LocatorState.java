package org.homeruntime.tv;

import org.json.JSONException;
import org.json.JSONObject;

/** What Hogar remembers of an object that was left behind, and what to do with the latest news about it. */
record LocatorState(long heardAt, Boolean atHome, boolean notified, boolean told, boolean waited) {
    enum Step { NOTHING, WAIT, TELL, BACK }

    /** After leaving home NovaLocate looks again for what was already out of reach there, such as in another room. */
    static final long SEARCH_MS = 3 * 60_000L;
    /** The same sighting may be dated slightly differently after a restart. */
    private static final long SAME_MS = 5_000L;

    record Decision(Step step, LocatorState state) {}

    /** {@code inside} is null when it is not known whether the phone is at home. Times are wall clock. */
    static Decision next(NovaLocate.Item item, LocatorState before, Boolean inside, long departedAt, long now) {
        if (before != null && item.heardAt() > before.heardAt + SAME_MS) {
            if (!item.left()) return new Decision(Step.BACK, null);
            before = null;
        }
        LocatorState state;
        if (item.left()) {
            state = before == null ? new LocatorState(item.heardAt(), item.atHome(), item.notified(), false, false)
                    : new LocatorState(before.heardAt, item.atHome() == null ? before.atHome : item.atHome(),
                    before.notified || item.notified(), before.told, before.waited);
        } else {
            // NovaLocate forgets it when it restarts. Only having heard the object again means that it is back.
            if (before == null || item.heardAt() == 0) return new Decision(Step.NOTHING, before);
            state = before;
        }
        if (state.told) return new Decision(Step.NOTHING, state);
        if (Boolean.FALSE.equals(state.atHome)) return new Decision(Step.TELL, state);
        if (!Boolean.FALSE.equals(inside)) {
            return new Decision(Step.WAIT, new LocatorState(state.heardAt, state.atHome, state.notified, false, true));
        }
        return new Decision(state.waited && now >= departedAt && now < departedAt + SEARCH_MS ? Step.WAIT : Step.TELL, state);
    }

    /** With an unknown place, what was last heard before leaving is taken to be at home. */
    boolean leftAtHome(Boolean inside, long departedAt) {
        return Boolean.FALSE.equals(inside) && (atHome == null ? heardAt <= departedAt : atHome);
    }

    LocatorState asTold() {
        return new LocatorState(heardAt, atHome, notified, true, waited);
    }

    /** Back home: what is still there counts again the next time the phone leaves. */
    LocatorState asArrived() {
        return Boolean.FALSE.equals(atHome) ? this : new LocatorState(heardAt, atHome, notified, false, true);
    }

    JSONObject json() throws JSONException {
        return new JSONObject().put("heard", heardAt).put("home", atHome == null ? JSONObject.NULL : atHome)
                .put("notified", notified).put("told", told).put("waited", waited);
    }

    static LocatorState read(JSONObject data) {
        return data == null ? null : new LocatorState(data.optLong("heard"),
                data.isNull("home") ? null : (Boolean) data.optBoolean("home"),
                data.optBoolean("notified"), data.optBoolean("told"), data.optBoolean("waited"));
    }
}
