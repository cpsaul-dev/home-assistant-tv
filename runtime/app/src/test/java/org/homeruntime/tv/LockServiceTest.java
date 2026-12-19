package org.homeruntime.tv;

import java.net.ServerSocket;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;

public class LockServiceTest {
    private final CopyOnWriteArrayList<String> commands = new CopyOnWriteArrayList<>();
    private ServerSocket server;
    private Thread responder;
    private HomeAssistant home;
    private volatile int features, status=200;
    private volatile String state="locked";

    @Before public void setup() throws Exception {
        server=new ServerSocket();
        server.bind(new InetSocketAddress("127.0.0.1",0));
        responder=new Thread(()->{
            while(!server.isClosed()) {
                try(var socket=server.accept()) {
                    socket.setSoTimeout(3000);
                    var in=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
                    String request=in.readLine();
                    int length=0;
                    for(String line=in.readLine();line!=null&&!line.isEmpty();line=in.readLine()){
                        if(line.regionMatches(true,0,"Content-Length:",0,15)) length=Integer.parseInt(line.substring(15).trim());
                    }
                    String response="";
                    int code=200;
                    if(request.startsWith("GET /api/states/lock.test ")) {
                        response="{\"state\":\""+state+"\",\"attributes\":{\"supported_features\":"+features+"}}";
                    } else {
                        char[] data=new char[length];
                        for(int offset=0;offset<length;){
                            int n=in.read(data,offset,length-offset);
                            if(n<0) throw new IOException();
                            offset+=n;
                        }
                        String id=new JSONObject(new String(data)).getString("entity_id");
                        commands.add(request.substring(0,request.lastIndexOf(' '))+" "+id);
                        code=status;
                    }
                    String reply="HTTP/1.1 "+code+" Test\r\nConnection: close\r\nContent-Length: "+response.length()+"\r\n\r\n"+response;
                    socket.getOutputStream().write(reply.getBytes(StandardCharsets.US_ASCII));
                } catch(Exception failure) {
                    if(!server.isClosed()) commands.add("fixture failed");
                }
            }
        });
        responder.start();
        home=new HomeAssistant("http://127.0.0.1:"+server.getLocalPort(),"test-only",true);
    }
    @After public void close() throws Exception {server.close();responder.join(4000);}
    @Test public void normalLockUsesUnlock() throws Exception {
        assertEquals(CardQuickAction.UNLOCK,CardQuickAction.OPEN.supported(home.lockDetails("lock.test").canOpen()));
        assertEquals(CardQuickAction.UNLOCK,CardQuickAction.UNLOCK_AND_OPEN.supported(false));
        assertEquals(CardQuickAction.LOCK,CardQuickAction.LOCK.supported(false));
        assertEquals(CardQuickAction.RING_OPEN,CardQuickAction.RING_OPEN.supported(false));
        home.unlock("lock.test");
        assertEquals(java.util.List.of("POST /api/services/lock/unlock lock.test"),commands);
    }
    @Test public void unlatchOnlyOnce() throws Exception {
        features=1;
        assertEquals(CardQuickAction.OPEN,CardQuickAction.OPEN.supported(home.lockDetails("lock.test").canOpen()));
        home.openLock("lock.test");
        assertEquals(java.util.List.of("POST /api/services/lock/open lock.test"),commands);
    }
    @Test public void lostCapabilityNeverChangesOrder() {
        assertThrows(HomeAssistant.UnsupportedLatch.class,()->home.openLock("lock.test"));
        state="unavailable";
        assertThrows(HomeAssistant.LockOffline.class,()->home.openLock("lock.test"));
        assertTrue(commands.isEmpty());
    }
    @Test public void rejectedDoesNotRetry() {
        features=1;
        status=403;
        var error=assertThrows(IOException.class,()->home.openLock("lock.test"));
        assertEquals(R.string.lock_permission,HomeAssistant.lockFailure(error));
        assertEquals(java.util.List.of("POST /api/services/lock/open lock.test"),commands);
    }
}
