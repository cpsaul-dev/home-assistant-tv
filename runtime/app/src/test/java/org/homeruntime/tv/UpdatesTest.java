package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class UpdatesTest {
    private static JSONObject update(String id, String state, JSONObject attributes) throws Exception {
        return new JSONObject().put("entity_id", id).put("state", state).put("attributes", attributes);
    }

    @Test public void listsAvailableAndInstallingUpdatesOnly() throws Exception {
        var states = new JSONArray()
                .put(update("update.dreame", "on", new JSONObject().put("title", "Dreame Vacuum")
                        .put("installed_version", "2.0.0b19").put("latest_version", "2.0.0b20")
                        .put("supported_features", 1 | 4)))
                .put(update("update.bulb", "on", new JSONObject().put("friendly_name", "Bombilla salón")
                        .put("in_progress", true).put("update_percentage", 45).put("supported_features", 5)))
                .put(update("update.up_to_date", "off", new JSONObject()))
                .put(update("update.gone", "unavailable", new JSONObject()))
                .put(update("light.salon", "on", new JSONObject()))
                .put(update("update.home_assistant_core_update", "on", new JSONObject().put("title", "Home Assistant Core")
                        .put("supported_features", 0).put("release_url", "https://example.org/notes")));
        var items = Updates.items(states);
        assertEquals(3, items.size());
        assertTrue(items.get(0).core());
        assertFalse(items.get(0).installable());
        assertEquals("Bombilla salón", items.get(1).title());
        assertTrue(items.get(1).installing());
        assertEquals(45, items.get(1).percent());
        assertEquals("Dreame Vacuum", items.get(2).title());
        assertTrue(items.get(2).installable());
        assertEquals("2.0.0b20", items.get(2).latest());
    }

    @Test public void oldNumericProgressCountsAsInstalling() throws Exception {
        var items = Updates.items(new JSONArray().put(update("update.x", "off",
                new JSONObject().put("in_progress", 30))));
        assertTrue(items.get(0).installing());
        assertEquals(30, items.get(0).percent());
    }

    @Test public void pendingCountsOnlyForAdmins() {
        var item = new Updates.Item("update.a", "A", "1", "2", true, false, -1, true, "", false);
        assertEquals(1, new Updates.Summary(true, "2026.12.3", List.of(item), false, null).pending());
        assertEquals(0, new Updates.Summary(false, "", List.of(item), true, null).pending());
        assertFalse(new Updates.Summary(false, "", List.of(item), true, null).attention());
        assertTrue(new Updates.Summary(true, "", List.of(), true, null).attention());
        assertEquals(2, new Updates.Summary(true, "", List.of(item), false,
                new Updates.CasaRelease("0.2.24", "0.2.25", "")).pending());
    }

    @Test public void restartIssueIsDetected() throws Exception {
        var issues = new JSONArray().put(new JSONObject().put("issue_id", "restart_required").put("ignored", false)
                .put("dismissed_version", JSONObject.NULL));
        assertTrue(Updates.restartNeeded(issues));
        var ignored = new JSONArray().put(new JSONObject().put("issue_id", "restart_required").put("ignored", true));
        assertFalse(Updates.restartNeeded(ignored));
        var other = new JSONArray().put(new JSONObject().put("issue_id", "deprecated_yaml"));
        assertFalse(Updates.restartNeeded(other));
    }

    @Test public void findsNewerCasaServerRelease() throws Exception {
        var releases = new JSONArray()
                .put(new JSONObject().put("tag_name", "hogar-v0.4.9").put("html_url", "h"))
                .put(new JSONObject().put("tag_name", "casa-server-v0.2.24").put("html_url", "a"))
                .put(new JSONObject().put("tag_name", "casa-server-v0.2.30").put("html_url", "b").put("draft", true))
                .put(new JSONObject().put("tag_name", "casa-server-v0.2.25").put("html_url", "c"));
        var newer = Updates.newerCasa(releases, "0.2.24");
        assertEquals("0.2.25", newer.latest());
        assertEquals("c", newer.url());
        assertNull(Updates.newerCasa(releases, "0.2.25"));
        assertNull(Updates.newerCasa(releases, ""));
    }

    @Test public void comparesVersionsByNumber() {
        assertTrue(Updates.compareVersions("0.2.10", "0.2.9") > 0);
        assertEquals(0, Updates.compareVersions("1.0", "1.0.0"));
        assertTrue(Updates.compareVersions("0.2.24", "0.2.24b1") == 0);
    }
}
