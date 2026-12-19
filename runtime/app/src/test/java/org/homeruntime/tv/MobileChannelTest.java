package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class MobileChannelTest {
    @Test public void registrationUsesOnlyOwnDeviceAndSocket() throws Exception {
        var request=MobileChannel.registration("12345678-9abc","1","16");
        assertEquals("org.homeruntime.tv",request.getString("app_id"));
        assertEquals("Hogar 12345678",request.getString("device_name"));
        var data=request.getJSONObject("app_data");
        assertTrue(data.getBoolean("push_websocket_channel"));
        assertEquals(1,data.length());
        assertNotEquals(MobileChannel.key("a"),MobileChannel.key("b"));
    }

    @Test public void channelAndReceiptUseDifferentIds() throws Exception {
        var join=MobileChannel.subscribe("test");
        assertTrue(join.getBoolean("support_confirm"));
        assertEquals("mobile_app/push_notification_channel",join.getString("type"));
        var ack=MobileChannel.confirm("test","notice",2);
        assertEquals("mobile_app/push_notification_confirm",ack.getString("type"));
        assertEquals("notice",ack.getString("confirm_id"));
        assertEquals(join.getString("webhook_id"),ack.getString("webhook_id"));
        assertNotEquals(join.getInt("id"),ack.getInt("id"));
    }

    @Test(expected=org.json.JSONException.class)
    public void missingRegistrationFailsClosed() throws Exception { MobileChannel.subscribe(""); }

    @Test public void buttonsAreBoundedAndNeverOpenUris() throws Exception {
        assertTrue(MobileChannel.choices(null).isEmpty());
        var actions=new JSONArray().put(new JSONObject().put("action","OPEN").put("uri","file:///").put("title","X"));
        for (String action:new String[]{"URI","REPLY","lock.open","OK","LATER","CANCEL","MORE"})
            actions.put(new JSONObject().put("action",action).put("title","Test"));
        var choices=MobileChannel.choices(new JSONObject().put("actions",actions));
        assertEquals(3,choices.size());
        assertEquals("OK",choices.get(0).action());
        assertEquals("CANCEL",choices.get(2).action());
    }

    @Test public void prioritiesMatchBothFormats() throws Exception {
        String[] names={"min","low","normal","high","urgent"};
        for (int i=1;i<=5;i++) {
            assertEquals(i,MobileChannel.priority(new JSONObject().put("priority",names[i-1])));
            assertEquals(i,MobileChannel.priority(new JSONObject().put("priority",i)));
        }
        assertEquals(3,MobileChannel.priority(null));
        assertEquals(3,MobileChannel.priority(new JSONObject().put("priority",99)));
        assertEquals(5,MobileChannel.priority(new JSONObject().put("priority","MAX")));
    }

    @Test public void staleProviderCannotRespond() {
        for (String provider:new String[]{"ntfy","mobile_app","fcm"}) {
            assertTrue(MobileChannel.accepts(provider,provider));
            assertFalse(MobileChannel.accepts(provider,"off"));
            assertFalse(MobileChannel.accepts(null,provider));
        }
        assertFalse(MobileChannel.accepts("ntfy","fcm"));
        assertFalse(MobileChannel.accepts("off","off"));
    }
}
