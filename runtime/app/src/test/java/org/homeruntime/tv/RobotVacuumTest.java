package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class RobotVacuumTest {
    @Test public void resumeContinuesOnlyThePausedCleaning() throws Exception {
        var vacuum = new JSONObject().put("state","paused")
                .put("attributes",new JSONObject().put("supported_features",8192));
        var resume = RobotVacuum.Command.RESUME;
        assertTrue(resume.supported(vacuum));
        assertTrue(resume.available(vacuum));
        assertEquals("start",resume.service);
        assertFalse(RobotVacuum.Command.PAUSE.available(vacuum));
        for (String state : List.of("cleaning","docked","returning","idle","unavailable","unknown")) {
            assertFalse(resume.available(vacuum.put("state",state)));
        }
        vacuum.put("state","docked").getJSONObject("attributes").put("vacuum_state","paused");
        assertTrue(resume.available(vacuum));
        vacuum.getJSONObject("attributes").put("vacuum_state","washing_paused");
        assertFalse(resume.available(vacuum));
        assertTrue(RobotVacuum.washingPaused(vacuum,new JSONObject().put("state","4")));
    }

    @Test public void actualCleaningWinsOverStaleDockFlags() throws Exception {
        var vacuum = new JSONObject("""
                {"state":"docked","attributes":{"vacuum_state":"Sweeping and mopping",
                 "docked":true,"charging":true,"supported_features":8212}}
                """);
        var station = new JSONObject().put("state", "drying");
        assertEquals("sweeping_and_mopping", RobotVacuum.activityState(vacuum, station));
        assertEquals(R.string.robot_sweeping_and_mopping, RobotVacuum.stateLabel("sweeping_and_mopping"));
        assertTrue(RobotVacuum.Command.PAUSE.available(vacuum));
        assertFalse(RobotVacuum.Command.START.available(vacuum));
        vacuum.put("state", "cleaning").getJSONObject("attributes").remove("vacuum_state");
        assertEquals("cleaning", RobotVacuum.activityState(vacuum, null));
        vacuum.put("state", "unavailable");
        assertEquals("unavailable", RobotVacuum.activityState(vacuum, station));
    }

    @Test public void dryingAndWashingOverrideGenericVacuumActivity() throws Exception {
        var vacuum = new JSONObject("""
                {"state":"cleaning","attributes":{"supported_features":8212,"drying":true}}
                """);
        var station = new JSONObject().put("state", "drying");
        assertEquals("drying", RobotVacuum.activityState(vacuum, station));
        assertEquals(R.string.robot_drying_mops, RobotVacuum.stateLabel("drying"));
        assertFalse(RobotVacuum.Command.PAUSE.available(vacuum));
        assertFalse(RobotVacuum.Command.START.available(vacuum));
        assertFalse(RobotVacuum.Command.DOCK.available(vacuum));

        vacuum.getJSONObject("attributes").put("drying", false).put("washing", true);
        assertEquals("washing", RobotVacuum.activityState(vacuum, null));
        vacuum.remove("attributes");
        assertEquals("drying", RobotVacuum.activityState(vacuum, station));
        station.put("state", "2");
        assertEquals("drying", RobotVacuum.activityState(vacuum, station));
        vacuum.put("state", "docked").put("attributes", new JSONObject().put("vacuum_state", "Charging completed"));
        assertEquals("charged", RobotVacuum.activityState(vacuum, null));
        vacuum.getJSONObject("attributes").put("vacuum_state", "Drying");
        assertEquals("drying", RobotVacuum.activityState(vacuum, null));
        vacuum.getJSONObject("attributes").put("vacuum_state", "Washing").put("washing", true);
        assertEquals("drying", RobotVacuum.activityState(vacuum, station));
        station.put("state", "1");
        vacuum.getJSONObject("attributes").put("vacuum_state", "Drying");
        assertEquals("drying", RobotVacuum.activityState(vacuum, station));
        vacuum.put("state", "unavailable");
        assertEquals("unavailable", RobotVacuum.activityState(vacuum, station));
    }

    @Test public void roomsAndSavedRectanglesBelongToTheSelectedMap() throws Exception {
        var attributes = new JSONObject("""
                {"selected_map":"Casa","selected_map_id":2,
                 "rooms":{"Casa":[{"id":4,"name":"Cocina"}],"Otro":[{"id":4,"name":"Garaje"}]},
                 "shortcuts":{
                     "9":{"id":9,"name":"Mesa","map_id":2,"tasks":[[{"task_type":2,"coords":[-1,2,3,4]}]]},
                     "10":{"id":10,"name":"Otro mapa","map_id":3,"tasks":[[{"task_type":2,"coords":[0,0,3,4]}]]},
                     "11":{"id":11,"name":"Mixta","map_id":2,"tasks":[[{"task_type":2,"coords":[0,0,3,4]}, {"task_type":1}]]}
                 }}
                """);
        var details = new RobotVacuum.Details(new JSONObject().put("attributes", attributes), List.of(), true, Map.of());
        assertEquals(Map.of(4, "Cocina"), details.rooms());
        assertEquals(Map.of(9, new RobotVacuum.Zone("Mesa", List.of(List.of(-1, 2, 3, 4)))), details.zones());
        assertTrue(details.repeatSupported(RobotVacuum.Scope.ROOMS));
        attributes.put("customized_cleaning", true);
        assertFalse(details.repeatSupported(RobotVacuum.Scope.ROOMS));
    }

    @Test public void globalCleaningModeDoesNotResolveToARoomOrAnotherRobot() throws Exception {
        var registry = new JSONArray("""
                [{"entity_id":"vacuum.tomasa","device_id":"tomasa","platform":"dreame_vacuum"},
                 {"entity_id":"select.cleaning_mode","device_id":"tomasa","translation_key":"cleaning_mode","unique_id":"device_cleaning_mode"},
                 {"entity_id":"select.room_mode","device_id":"tomasa","translation_key":"cleaning_mode","unique_id":"device_room_5_cleaning_mode"},
                 {"entity_id":"select.other_mode","device_id":"otro","translation_key":"cleaning_mode","unique_id":"other_cleaning_mode"}]
                """);
        var states = new JSONArray("""
                [{"entity_id":"vacuum.tomasa","state":"docked"},
                 {"entity_id":"select.cleaning_mode","state":"sweeping"},
                 {"entity_id":"select.room_mode","state":"mopping"},
                 {"entity_id":"select.other_mode","state":"mopping"}]
                """);
        var details = RobotVacuum.details("vacuum.tomasa", states, RobotVacuum.owners(registry, states, Set.of()), registry);
        assertEquals("select.cleaning_mode", details.settings().get("cleaning_mode").getString("entity_id"));
    }

    @Test public void initialModeUsesTheSelectOrFallsBackToTheRobotAttribute() throws Exception {
        var state = new JSONObject("""
                {"state":"docked","attributes":{"cleaning_mode":"Sweeping and mopping"}}
                """);
        var selector = new JSONObject("""
                {"entity_id":"select.tomasa_cleaning_mode","state":"mopping_after_sweeping",
                 "attributes":{"options":["sweeping","mopping_after_sweeping","Mopping"]}}
                """);
        var details = new RobotVacuum.Details(state, List.of(), true, Map.of("cleaning_mode", selector));
        assertEquals(RobotVacuum.CleaningMode.MOP_AFTER_SWEEP, details.activeMode());
        assertEquals("Mopping", details.modeOption(RobotVacuum.CleaningMode.MOP));
        assertEquals("", details.modeOption(RobotVacuum.CleaningMode.SWEEP_AND_MOP));
        selector.put("state", "unavailable");
        assertEquals(RobotVacuum.CleaningMode.SWEEP_AND_MOP, details.activeMode());
        assertEquals("", details.modeOption(RobotVacuum.CleaningMode.MOP));
    }
}
