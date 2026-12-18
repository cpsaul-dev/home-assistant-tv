package org.homeruntime.tv;

import android.app.Activity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.widget.Toast;
import java.util.function.Consumer;

/** System prompt shared by the lock and the intercom. Never accept device credentials. */
@androidx.annotation.RequiresApi(30)
final class DoorPrompt {
    static void show(Activity host, int title, CharSequence label, CancellationSignal signal,
                     Consumer<Boolean> result) {
        var manager = host.getSystemService(BiometricManager.class);
        int strong = BiometricManager.Authenticators.BIOMETRIC_STRONG;
        if (manager == null || manager.canAuthenticate(strong) != BiometricManager.BIOMETRIC_SUCCESS) {
            Toast.makeText(host,R.string.door_biometric_needed,Toast.LENGTH_LONG).show();
            result.accept(false);
            return;
        }
        var prompt = new BiometricPrompt.Builder(host)
                .setTitle(host.getString(title))
                .setSubtitle(label)
                .setAllowedAuthenticators(strong)
                .setConfirmationRequired(true)
                .setNegativeButton(host.getText(R.string.setup_guide_back),host.getMainExecutor(),
                        (dialog,button) -> result.accept(false))
                .build();
        prompt.authenticate(signal,host.getMainExecutor(),new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult auth) {
                result.accept(!signal.isCanceled() && auth.getAuthenticationType() ==
                        BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC);
            }
            @Override public void onAuthenticationError(int code, CharSequence message) {
                result.accept(false);
            }
        });
    }
}
