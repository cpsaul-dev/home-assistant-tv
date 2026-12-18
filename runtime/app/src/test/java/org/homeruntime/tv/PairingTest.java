package org.homeruntime.tv;

import static org.junit.Assert.*;
import java.net.InetAddress;
import java.io.IOException;
import org.junit.Test;

public final class PairingTest {
    @Test public void newDeviceUsesAddressAndPin() throws Exception {
        var address = InetAddress.getByName("fd00::345");
        var data = HomeAssistant.matterNetworkCommand(20202021L, address);
        assertEquals("matter/commission_on_network", data.getString("type"));
        assertEquals(20202021L, data.getLong("pin"));
        assertEquals(address, InetAddress.getByName(data.getString("ip_addr")));
        assertFalse(data.has("code"));
        assertThrows(IllegalArgumentException.class, () -> HomeAssistant.matterNetworkCommand(0, address));
        assertThrows(IllegalArgumentException.class, () -> HomeAssistant.matterNetworkCommand(1, InetAddress.getLoopbackAddress()));
    }

    @Test public void diagnosticsExcludeRequestData() {
        assertEquals("pairing_timeout", HomeSocket.pairingFailure(new IOException("ignored",
                new java.util.concurrent.TimeoutException())));
        assertEquals("pairing_rejected", HomeSocket.pairingFailure(new IOException("Home Assistant rejected the request")));
        assertEquals("pairing_dns_failed", HomeSocket.pairingFailure(new java.net.UnknownHostException("test.invalid")));
        assertEquals("pairing_socket_closed", HomeSocket.pairingFailure(new java.net.SocketException()));
        assertEquals("pairing_tls_failed", HomeSocket.pairingFailure(new javax.net.ssl.SSLException("ignored")));
        assertEquals("accessory_pairing_unconfirmed", HomeSocket.pairingFailure(new Exception("MT:DO_NOT_LOG")));
    }
}
