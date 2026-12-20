package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class LiveStatesTest {
    private static JSONObject event(String json) throws Exception {
        return new JSONObject(json);
    }

    private static JSONObject find(JSONArray states, String id) {
        for (int i = 0; i < states.length(); i++) {
            var state = states.optJSONObject(i);
            if (id.equals(state.optString("entity_id"))) return state;
        }
        return null;
    }

    @Test public void firstEventBuildsApiStatesShape() throws Exception {
        var live = new LiveStates();
        long session = live.attach();
        assertNull(live.states());
        live.apply(session, event("{\"a\":{\"light.desk\":{\"s\":\"on\",\"a\":{\"brightness\":200,"
                + "\"friendly_name\":\"Desk\"},\"c\":\"ctx1\",\"lc\":1700000000.5}}}"));
        assertTrue(live.ready());
        var desk = find(live.states(), "light.desk");
        assertEquals("on", desk.getString("state"));
        assertEquals(200, desk.getJSONObject("attributes").getInt("brightness"));
        assertEquals("2023-11-14T22:13:20.500Z", desk.getString("last_changed"));
        assertEquals(desk.getString("last_changed"), desk.getString("last_updated"));
        assertEquals("ctx1", desk.getJSONObject("context").getString("id"));
    }

    @Test public void differencesPatchStateAndAttributesWithoutChangingEarlierArrays() throws Exception {
        var live = new LiveStates();
        long session = live.attach();
        live.apply(session, event("{\"a\":{\"light.desk\":{\"s\":\"on\",\"a\":{\"brightness\":200,\"color_mode\":\"xy\"},"
                + "\"lc\":1700000000}}}"));
        var before = live.states();
        var changed = live.apply(session, event("{\"c\":{\"light.desk\":{\"+\":{\"s\":\"off\",\"lc\":1700000060,"
                + "\"a\":{\"color_mode\":null}},\"-\":{\"a\":[\"brightness\"]}}}}"));
        assertEquals(Set.of("light.desk"), changed);
        var desk = find(live.states(), "light.desk");
        assertEquals("off", desk.getString("state"));
        assertFalse(desk.getJSONObject("attributes").has("brightness"));
        assertTrue(desk.getJSONObject("attributes").isNull("color_mode"));
        assertEquals("2023-11-14T22:14:20Z", desk.getString("last_changed"));
        // Readers holding the previous array keep a consistent view.
        assertEquals("on", find(before, "light.desk").getString("state"));
        assertEquals(200, find(before, "light.desk").getJSONObject("attributes").getInt("brightness"));
    }

    @Test public void onlyUpdatedTimeMovesLastUpdated() throws Exception {
        var live = new LiveStates();
        long session = live.attach();
        live.apply(session, event("{\"a\":{\"sensor.t\":{\"s\":\"20\",\"a\":{},\"lc\":1700000000}}}"));
        live.apply(session, event("{\"c\":{\"sensor.t\":{\"+\":{\"lu\":1700000010}}}}"));
        var t = find(live.states(), "sensor.t");
        assertEquals("2023-11-14T22:13:20Z", t.getString("last_changed"));
        assertEquals("2023-11-14T22:13:30Z", t.getString("last_updated"));
    }

    @Test public void removalsAndNewEntitiesAreApplied() throws Exception {
        var live = new LiveStates();
        long session = live.attach();
        live.apply(session, event("{\"a\":{\"light.a\":{\"s\":\"on\"},\"light.b\":{\"s\":\"off\"}}}"));
        var changed = live.apply(session, event("{\"r\":[\"light.a\"],\"a\":{\"light.c\":{\"s\":\"on\"}}}"));
        assertEquals(Set.of("light.a", "light.c"), changed);
        assertNull(find(live.states(), "light.a"));
        assertEquals(2, live.states().length());
    }

    @Test public void unchangedListIsReusedAndDiffForUnknownEntityIsIgnored() throws Exception {
        var live = new LiveStates();
        long session = live.attach();
        live.apply(session, event("{\"a\":{\"light.a\":{\"s\":\"on\"}}}"));
        var first = live.states();
        assertTrue(live.apply(session, event("{\"c\":{\"light.zz\":{\"+\":{\"s\":\"on\"}}}}")).isEmpty());
        assertSame(first, live.states());
    }

    @Test public void staleSessionCannotWriteOrDetach() throws Exception {
        var live = new LiveStates();
        long old = live.attach();
        long current = live.attach();
        assertTrue(live.apply(old, event("{\"a\":{\"light.a\":{\"s\":\"on\"}}}")).isEmpty());
        assertFalse(live.ready());
        live.apply(current, event("{\"a\":{\"light.a\":{\"s\":\"on\"}}}"));
        live.detach(old);
        assertTrue(live.ready());
        live.detach(current);
        assertFalse(live.ready());
        assertNull(live.states());
    }

    @Test public void differencesBeforeTheFullListAreIgnored() throws Exception {
        var live = new LiveStates();
        long session = live.attach();
        assertTrue(live.apply(session, event("{\"c\":{\"light.a\":{\"+\":{\"s\":\"on\"}}}}")).isEmpty());
        assertFalse(live.ready());
    }
}
