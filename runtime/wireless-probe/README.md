# Casa Wireless Lab

This experimental APK tests Android's authorized wireless debugging on the same Android device. It uses a separate package and stores its identity key in Android Keystore. It accepts a temporary pairing code from the TV remote, communicates only with localhost, and exposes one fixed version check against the existing Shroot binary. It does not install Shizuku, start Home Assistant, or change the server's data. It requires the existing Shroot binary only for this version check.

Build with Android SDK 36 using `../gradlew assembleDebug lintDebug`. Install only on a device you control.

1. From the lab app, open Developer options and select Wireless debugging and Pair with pairing code.
2. Use the remote to return to the lab and enter the pairing port and temporary code locally. Return to Android and generate a new code if the prior one expires.
3. Enter the regular wireless debugging port in the lab and select Check Shroot version. The pairing port and regular connection port are different.
4. Remove the lab's paired identity in Android settings when done. Do not remove any entries used by an existing installation.

This check is an intermediate milestone. It does not prove a separate Shroot environment or automated recovery after reboot.

[Android wireless debugging](https://developer.android.com/tools/adb#connect-to-a-device-over-wi-fi) · [LibADB Android 3.1.1](https://github.com/MuntashirAkon/libadb-android/tree/3.1.1)

## Kirkwood result

The signed ARMv7-compatible lab installed and opened on Kirkwood. Android
started its temporary pairing listener with the pairing prompt in the
foreground. When the lab came to the foreground, the same port stopped
listening. Entering both fields and attempting the local connection returned
`ECONNREFUSED` (errno 111). Pairing and the Shroot version check were not
completed. Home Assistant and Matter continued to respond.

The next interaction to test must keep the system pairing prompt active. An
Android-supported notification reply is a candidate if this TV firmware
exposes it to the remote. Do not retain or log the pairing code.
