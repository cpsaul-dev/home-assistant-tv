package org.homeruntime.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.fingerprint.FingerprintManager;
import android.os.CancellationSignal;
import android.widget.Toast;

/** One gesture, one fingerprint and one operation. A screen unlock is never sufficient. */
@SuppressWarnings("deprecation")
final class RingFingerprint {
    private AlertDialog prompt;
    void cancel() {
        if (prompt != null) prompt.dismiss();
        prompt = null;
    }

    void request(Activity host, Runnable open) {
        if (prompt != null || host.isFinishing()) return;
        var reader = host.getSystemService(FingerprintManager.class);
        if (reader == null || !reader.isHardwareDetected() || !reader.hasEnrolledFingerprints()) {
            Toast.makeText(host,R.string.ring_finger,Toast.LENGTH_LONG).show();
            return;
        }
        var cancel = new CancellationSignal();
        var dialog = new AlertDialog.Builder(host).setTitle(R.string.ring_door)
                .setMessage(R.string.ring_finger).setNegativeButton(android.R.string.cancel,null).create();
        prompt = dialog;
        dialog.setOnDismissListener(d -> {
            cancel.cancel();
            if (prompt == dialog) prompt = null;
        });
        dialog.show();
        reader.authenticate(null,cancel,0,new FingerprintManager.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(FingerprintManager.AuthenticationResult result) {
                if (prompt != dialog || !dialog.isShowing() || host.isFinishing() || host.isDestroyed()) return;
                cancel();
                open.run();
            }
            @Override public void onAuthenticationError(int code, CharSequence error) {
                if (prompt != dialog) return;
                cancel();
                Toast.makeText(host,error,Toast.LENGTH_LONG).show();
            }
            @Override public void onAuthenticationFailed() { dialog.setMessage(host.getString(R.string.ring_retry)); }
        },null);
    }
}
