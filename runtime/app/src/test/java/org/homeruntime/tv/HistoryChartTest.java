package org.homeruntime.tv;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class HistoryChartTest {
    @Test public void meanWeighsByDuration() {
        var points = List.of(new HistoryChart.Point(0, 10), new HistoryChart.Point(3000, 20));
        assertEquals(12.5, HistoryChart.timeWeightedMean(points, 4000), 1e-9);
        assertEquals(7, HistoryChart.timeWeightedMean(List.of(new HistoryChart.Point(5, 7)), 5), 1e-9);
    }

    @Test public void flatLinesGetAir() {
        var range = HistoryChart.range(List.of(new HistoryChart.Point(0, 21), new HistoryChart.Point(1, 21)));
        assertTrue(range[0] < 21 && range[1] > 21);
    }

    @Test public void playerOffersPreviousAndNextOnlyWhenSupported() throws Exception {
        var playing = new JSONObject().put("entity_id", "media_player.tv").put("state", "playing")
                .put("attributes", new JSONObject().put("supported_features", 1 | 16 | 32 | 16384));
        var services = Appliance.actions("media_player.tv", playing).stream().map(Appliance.Action::service).toList();
        assertEquals(List.of("media_previous_track", "media_pause", "media_next_track"), services);
        var basic = new JSONObject().put("entity_id", "media_player.tv").put("state", "playing")
                .put("attributes", new JSONObject().put("supported_features", 1));
        assertEquals(1, Appliance.actions("media_player.tv", basic).size());
    }
}
