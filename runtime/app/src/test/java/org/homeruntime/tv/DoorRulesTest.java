package org.homeruntime.tv;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Test;

public final class DoorRulesTest {
    @Test public void onlyEnabledTriggersForTheCalibratedLockMatch() throws Exception {
        var trigger = new JSONObject().put("event_type", DoorProximity.AUTOMATION_EVENT)
                .put("event_data", HomeAssistant.confirmedProximityData("lock.test"));
        var config = new JSONObject().put("triggers", new JSONArray().put(trigger));
        assertTrue(DoorRules.matches(config, "lock.test"));
        assertTrue(DoorRules.matches(new JSONObject().put("trigger", trigger), "lock.test"));
        assertFalse(DoorRules.matches(config, "lock.other"));
        trigger.put("enabled", false);
        assertFalse(DoorRules.matches(config, "lock.test"));
        trigger.put("enabled", true).put("event_type", "tag_scanned");
        assertFalse(DoorRules.matches(config, "lock.test"));
        assertFalse(DoorRules.matches(new JSONObject(), "lock.test"));
    }

    @Test public void approachBridgesRestButCannotExtendTwice() {
        assertTrue(DoorWalkWindow.approaching(-85, -78, -65));
        assertTrue(DoorWalkWindow.approaching(0, -70, -65));
        assertFalse(DoorWalkWindow.approaching(-80, -81, -65));
        assertTrue(DoorWalkWindow.extend(1000, 9000, 8700, 7500));
        assertFalse(DoorWalkWindow.extend(1000, 15000, 14700, 14500));
        assertFalse(DoorWalkWindow.extend(1000, 9000, 2000, 7500));
        assertFalse(DoorWalkWindow.extend(1000, 9000, 8600, 0));
        assertFalse(DoorWalkWindow.extend(1000, 9000, 8600, 3000));
    }

    @Test public void twoVisitsInsideOneMinuteAndNoDuplicatesDuringOneVisit() {
        var visit = DoorApproach.EMPTY.sample(1000,-60,-65).sample(2000,-59,-65);
        assertEquals(2000, visit.lastNotice());
        var away = visit.sample(3000,-85,-65).sample(4000,-86,-65);
        assertFalse(away.near());
        var first = away.sample(5000,-60,-65);
        assertFalse(first.near());
        var second = first.sample(6000,-58,-65);
        assertEquals(6000, second.lastNotice());
        assertEquals(6000, second.sample(7000,-59,-65).lastNotice());
    }
}
