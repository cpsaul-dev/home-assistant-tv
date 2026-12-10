# Integrated radio strategy

Primary requirement: investigate the Google TV Streamer internal IEEE 802.15.4 radio before external coordinators. No root, bootloader unlock or firmware modification assumed.

1. Identify chipset, firmware, transport, Android HAL and permissions using read-only diagnostics.
2. Determine whether an ordinary APK can access a documented Zigbee coordinator interface or supported multiprotocol firmware.
3. Prefer concurrent Zigbee and Thread only if vendor firmware, scheduling and access explicitly support it. Thread support alone does not establish Zigbee support.
4. Implement a capability-driven radio adapter interface for internal radio, USB and Ethernet. Internal radio is preferred; USB and Ethernet are fallbacks, not mandatory dependencies.
5. Integrate with upstream ZHA or Zigbee2MQTT only when a supported coordinator protocol is available. Preserve existing Thread operation; do not flash firmware automatically.
6. Validate pairing, persistence, coexistence, recovery and permissions on physical hardware before declaring support.

Status: research and hardware validation pending. Android ADB shell privileges do not establish APK access. If internal radio is inaccessible without root or unsupported firmware, report the limitation explicitly.
