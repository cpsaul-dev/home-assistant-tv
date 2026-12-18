package org.homeruntime.tv;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import com.google.android.gms.common.util.UidVerifier;
import com.google.android.gms.home.matter.commissioning.CommissioningCompleteMetadata;
import com.google.android.gms.home.matter.commissioning.CommissioningRequestMetadata;
import com.google.android.gms.home.matter.commissioning.CommissioningService;

/** Android provisions Thread or Wi-Fi. Only an explicit, one-shot setup can reach HA. */
public final class MatterSetupService extends Service implements CommissioningService.Callback {
    private static Session pending;
    private static final class Session {
        final HomeAssistant server;
        final long expires = SystemClock.elapsedRealtime() + 300_000;
        boolean claimed;
        volatile boolean confirmed;
        Session(HomeAssistant server) { this.server = server; }
    }

    static synchronized boolean begin(HomeAssistant server) {
        if (pending != null && pending.expires > SystemClock.elapsedRealtime()) return false;
        Session session = new Session(server);
        pending = session;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            synchronized (MatterSetupService.class) {
                if (pending == session) pending = null;
            }
        }, 300_000);
        return true;
    }

    static synchronized void cancel(HomeAssistant server) {
        if (pending != null && pending.server == server) pending = null;
    }

    static synchronized int finishSession(boolean success) {
        boolean confirmed = success && pending != null && pending.confirmed;
        pending = null;
        return confirmed ? R.string.home_pair_matter_joined : R.string.matter_unconfirmed;
    }

    private CommissioningService delegate;
    private Session session;

    @Override public IBinder onBind(Intent intent) {
        synchronized (MatterSetupService.class) {
            session = pending;
            if (session == null || session.claimed || session.expires <= SystemClock.elapsedRealtime()) return null;
        }
        delegate = new CommissioningService.Builder(this).setCallback(this).build();
        var target = delegate.asBinder();
        return new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
                if (!UidVerifier.isGooglePlayServicesUid(getApplicationContext(), Binder.getCallingUid())) {
                    throw new SecurityException("Invalid commissioning caller");
                }
                return target.transact(code, data, reply, flags);
            }
        };
    }

    @Override public void onCommissioningRequested(CommissioningRequestMetadata metadata) {
        var current = session;
        var callback = delegate;
        synchronized (MatterSetupService.class) {
            if (pending != current || current == null || current.claimed || current.expires <= SystemClock.elapsedRealtime()) {
                callback.sendCommissioningError(CommissioningService.CommissioningError.OTHER);
                return;
            }
            current.claimed = true;
        }
        new Thread(() -> {
            try {
                Diagnostics.record(this, "matter_android_network_ready");
                current.server.commissionMatter(metadata.getPasscode(), metadata.getNetworkLocation().getIpAddress());
                current.confirmed = true;
                Diagnostics.record(this, "matter_android_confirmed");
                callback.sendCommissioningComplete(new CommissioningCompleteMetadata.Builder().build());
            } catch (Exception error) {
                Diagnostics.record(this, HomeSocket.pairingFailure(error));
                callback.sendCommissioningError(CommissioningService.CommissioningError.OTHER);
            }
        }, "MatterSetup").start();
    }
}
