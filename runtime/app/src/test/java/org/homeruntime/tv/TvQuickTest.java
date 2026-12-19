package org.homeruntime.tv;
import org.junit.Test;
import org.json.*;
import java.util.Set;
import static org.junit.Assert.*;

public class TvQuickTest {
    @Test public void restrictsDiscoveryToLocalRuntime(){
        assertTrue(TvRuntime.local("http://127.0.0.1:18127"));
        assertFalse(TvRuntime.local("http://127.0.0.1:18127@example.org"));
        assertFalse(TvRuntime.local("https://example.org"));
    }
    @Test public void restrictsCommands() throws Exception {
        assertTrue(TvQuick.safeAutomation(new JSONObject("{actions:[{action:'light.turn_on'}]}")));
        assertFalse(TvQuick.safeAutomation(new JSONObject("{actions:[{action:'light.turn_on'},{action:'lock.unlock'}]}")));
        assertFalse(TvQuick.safeAutomation(new JSONObject("{action:[{service:'script.open'}]}")));
        assertTrue(TvQuick.safeScene(new JSONObject("{entity_id:['light.a']}")));
        assertFalse(TvQuick.safeScene(new JSONObject("{entity_id:['light.a','lock.door']}")));
        assertTrue(TvQuick.list(new JSONArray("[{entity_id:'automation.a',state:'on',attributes:{}},{entity_id:'automation.b',state:'off',attributes:{}}]"),Set.of("automation.a")).isEmpty());
    }
    @Test public void ringDoesNotNotifyOnMotion() throws Exception {
        var row=new JSONObject("{entity_id:'event.a',platform:'ring',translation_key:'motion'}");
        assertFalse(HomeAssistant.isTvRingEvent("event.a","motion",row));
        assertTrue(HomeAssistant.isTvRingEvent("event.a","doorbell",row.put("translation_key","ding")));
        assertFalse(HomeAssistant.isTvRingEvent("event.b","doorbell",row));
    }
    @Test public void alertEdges() throws Exception {
        var ha=new HomeAssistant("https://example.org","test",false);
        var event=new JSONObject("{data:{entity_id:'sensor.a',old_state:{state:'21'},new_state:{state:'20',attributes:{device_class:'battery',unit_of_measurement:'%'}}}}");
        assertEquals(R.string.tv_battery,ha.tvAlert(event,Set.of()));
        assertEquals(0,ha.tvAlert(event,Set.of("sensor.a")));
        event.getJSONObject("data").getJSONObject("old_state").put("state","19");
        assertEquals(0,ha.tvAlert(event,Set.of()));
        var smoke=new JSONObject("{data:{entity_id:'binary_sensor.a',old_state:{state:'off'},new_state:{state:'on',attributes:{device_class:'smoke'}}}}");
        assertEquals(R.string.tv_smoke,ha.tvAlert(smoke,Set.of()));
    }
}
