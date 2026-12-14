package org.homeruntime.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

public class KettleTest {
    @Test public void europeanProfilesShareTheNumericTemperatureSetting() throws Exception {
        var entity = number(40, 100, 1, "°C");
        assertArrayEquals(new double[]{40, 60, 75, 85, 100},
                Kettle.numberSettings(Kettle.Control.KEEP_WARM_TEMPERATURE, entity), 1e-8);
    }

    @Test public void maintenanceOmitsCelsiusSettingsRejectedByTheEntity() throws Exception {
        var entity = number(40, 95, 10, "°C");
        assertArrayEquals(new double[]{40, 60},
                Kettle.numberSettings(Kettle.Control.KEEP_WARM_TEMPERATURE, entity), 1e-8);
        org.junit.Assert.assertFalse(Kettle.HeatingPreset.BOIL.supported(entity));
    }

    @Test public void durationEndsAtTheEntityMaximumAndRetainsHalfHourSteps() throws Exception {
        var entity = number(1, 12, 0.5, "h");
        double[] positions = Kettle.numberSettings(Kettle.Control.KEEP_WARM_TIME_LIMIT, entity);
        assertEquals(23, positions.length);
        assertEquals(1.5, positions[1], 1e-8);
        assertEquals(12, positions[positions.length - 1], 1e-8);
    }

    private JSONObject number(double min, double max, double step, String unit) throws Exception {
        return new JSONObject().put("attributes", new JSONObject().put("min", min).put("max", max)
                .put("step", step).put("unit_of_measurement", unit));
    }
}
