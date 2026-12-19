# Privacy notice for Home (Hogar) and Casa Server

[Español](privacidad.md) · Reviewed 19 December 2026 · Home 0.3.102 and Casa Server 0.2.22 for Android

## At a glance

**Controller for personal data received by the project** — Saúl Castellano · [hello@cpsaul.com](mailto:hello@cpsaul.com). Use this address for support, privacy questions and rights requests.

- **Your installation.** Home displays and controls devices on the Home Assistant instance you select. Casa Server can host that instance on your Android device. The project does not automatically receive copies of your credentials, locations, camera feeds, maps, calls or household history.
- **What we receive.** If you contact us, we process your contact details and what you send to assist you. Our legitimate interest is resolving issues. We also process rights requests to meet legal obligations. The email provider handles delivery and storage.
- **Diagnostics.** Local logging in Home starts enabled. These releases do not automatically send reports to the project or Sentry. We do not sell personal data or include advertising or usage analytics in these apps.
- **Other recipients.** Depending on the features you enable, your home administrator, Google, device providers, remote access services and export destinations may process data. Some may process it outside the European Economic Area (EEA).
- **Your choices.** You can restrict permissions, turn features off and request access, correction or deletion, among other rights. Sections 6 and 7 explain how to do so and where to complain.

## 1. Who makes decisions about your data

Home is an independent client. The Home Assistant administrator chooses accounts, permissions, integrations, automations, history and backups. If someone else or an organisation manages the home, ask its administrator who can see your data, the legal basis for using it and how long it is kept. Distributing the software gives the project no administrative access.

Data comes from your input, Android and its sensors, connected devices, Home Assistant and configured integrations. It may concern household members, children, visitors or intercom callers. Light, lock and sensor activity can reveal routines and absences. If you administer the installation, inform those affected, restrict access and check that you have a valid basis for processing or sharing their data. Android permission is not a substitute for that basis.

## 2. What each feature uses and where the data goes

| Feature | Data, purpose and destination |
| --- | --- |
| Connection and controls | Address and port, session, user, device and entity IDs, names, rooms, states, consumption, history, maps, images and commands. Home uses the connection and session to query and control your server. It keeps settings and cached data on the device. Controlling the home requires an authorised connection. |
| Automations and NFC | Names, rules, conditions, actions, tag identifiers and payloads. Home reads or writes tags and reports events and confirmations to Home Assistant to run rules. Physical tags may retain data readable by other readers. |
| Optional zone and proximity features | **Home can use precise location in the background, even when the app is closed or not in use**, to detect arrivals and departures. It stores the home zone coordinates and radius on the phone, compares location with that zone and may use physical activity, steps, Bluetooth identifiers and signal strength to find a nearby lock. It sends zone events or confirmations to the configured server. |
| Locks, intercom and widget | Android checks biometrics. Home receives the result without the fingerprint image or template. It can send confirmation or an opening command to the server. Widgets and alerts may expose information to anyone who can see the lock screen. |
| Pairing | The camera reads QR codes. For a new Matter accessory, Google Play services handle setup on Thread or Wi-Fi. Home sends the local address and setup code to Home Assistant over an encrypted connection. It can also use a code shared by another platform. |
| Intercom and cameras | Configured integrations may transmit images, audio, doorbell events and connection data. When you speak, microphone audio is transmitted through the calling service. You can choose to save a separate WAV diagnostic sample. It is not attached to the technical report. |
| Casa Server | Hosts configuration, accounts, integration credentials, database, logs and backups you create. It can handle Matter, Bluetooth advertisements, tunnels and alerts. Local linking passes the port to Home. Subsequent data access depends on the session. |

## 3. Android permissions

These permissions are declared in the reviewed APKs. Android grants some automatically and may request others when you enable a feature. Settings names vary by device. Denying an optional permission limits the associated feature. For example, viewing lights does not require location or microphone access.

| App | Permission or access | Purpose |
| --- | --- | --- |
| Both | Internet and network state | Connect to the server and configured services and detect connectivity changes. |
| Both | Scan for and connect to Bluetooth devices | Discover accessories. Home can assess proximity. Casa Server can act as a Bluetooth bridge. |
| Both | Run at startup, foreground services and special use | Restore enabled features after a restart, run server services or listen for alerts and calls. Android may show a persistent indicator. |
| Home | Approximate, precise and background location, activity recognition, connected device service | Detect zone and movement and run proximity scans while the screen is locked. |
| Home | Camera and NFC | Scan codes and read or program tags. |
| Home | Microphone and audio settings | Talk through the intercom, route sound and capture samples on request. |
| Home | Biometrics and fingerprint | Request system authentication for protected actions. |
| Home | Notifications, vibration, full-screen intents, Google message reception and wake locks | Deliver alerts, process messages and show incoming calls subject to system settings. |
| Home | Request package installation | Launch the Casa Server installer if you choose to. Android controls approval. |
| Casa Server | Wi-Fi multicast | Discover services on the local network. |

Internal permissions for local linking and event receivers restrict which apps can invoke those components. Android’s file picker lets you choose files to import or export.

## 4. Notifications and third parties

You can choose one channel per phone. Home connects to your server from another device using HTTPS or secure WebSocket. On the same Android device it can use loopback. Your server can read the content. All phones linked to the recipient account may receive the alert. In all three channels, pressing an action sends its identifier to Home Assistant using your session. Automation traces may retain the message and response.

- **Direct Home Assistant.** The mobile_app integration registers a random ID, a name derived from it and the app and Android versions. Notifications and acknowledgements use the secure connection to your server. The phone stores the channel ID encrypted. Registration remains until removed from Mobile App.
- **ntfy.** The Casa Server service processes the title, text, priority, buttons and user ID locally without sending messages to ntfy.sh or keeping a delivery queue.
- **Firebase Cloud Messaging (FCM).** The administrator chooses their own project. Google processes installation identifiers, token, connection data, priority and a temporary reference. Home retrieves the text from Home Assistant. The reference is valid for 90 seconds. The server discards expired entries from memory on later requests or restart. Casa Server encrypts stored sending credentials and the mapping of tokens, users and random IDs. See [Firebase privacy](https://firebase.google.com/support/privacy).
- **Ring.** For call alerts the server may link the random phone ID, account and doorbell entity. It communicates the entity and event time. Tests use a random reference. The alert contains no audio and does not authorise opening. Direct listening may continue in the background. The call service processes data separately. See the [Ring privacy notice](https://ring.com/privacy-notice).

When you read documentation or download an installer, [GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement) and its delivery network receive data such as your IP address and the requested resource. If you configure a tunnel or proxy such as [Cloudflare](https://www.cloudflare.com/privacypolicy/), its operator may process metadata and, if it terminates TLS, access content. HTTPS does not guarantee end-to-end encryption against that intermediary. Your chosen integrations, [Google services](https://policies.google.com/privacy) and export destinations may have their own terms.

## 5. What the project receives and its legal basis

**Optional support.** If you contact us, we receive your address, name if shown, date, message and attachments you choose to send. We use them to respond, reproduce issues and fix them based on our legitimate interest in maintaining the software and helping users (GDPR Art. 6(1)(f)). You can use Home without sending a report. Insufficient information may prevent us from investigating. Access should be limited to the controller and the email and hosting providers needed to handle the request. We keep this information while necessary for resolution and follow-up, unless required by law or needed to defend a specific claim.

**Rights requests.** We process contact details, your request, our response and, if there are reasonable doubts, the minimum additional information needed to verify identity. The basis is compliance with legal obligations (GDPR Art. 6(1)(c) and Arts. 12–22). We retain necessary evidence of handling the request for applicable statutory periods. We may disclose data to a competent authority when required by law.

**Local diagnostics and export.** Home resets its log at approximately 48 KiB. Entries may include dates, times, exit, connection and pairing codes, Google Play codes and the number of servers detected. This may reveal when you used the app. The report adds the app ID, version, build, Android API level and supported architectures. Export saves a copy at your chosen destination. Share sends it to the selected app. A cloud destination receives the file. Review and remove private information before sending. Avoid passwords, tokens, QR codes, addresses, maps and recordings of others. A public GitHub issue is visible to other people.

**Sentry.** The listed APKs have no reporting endpoint configured. Optional code supports sending a random per-event ID, error code, version, platform, Android API level and severity after opt-in in Diagnostics. The recipient could also see the connection IP address. The local log is not attached. Enabling this processing in another release requires prior information about the provider, region, retention and safeguards, consent (GDPR Art. 6(1)(a)) and withdrawal through the same setting.

**International transfers.** Where services selected by the administrator process data depends on the provider and the installation’s contract. Ask the administrator about destinations and safeguards. For processing under our responsibility, if transfers outside the EEA are subject to the GDPR, we must identify the destination and applicable mechanism, such as an adequacy decision or standard contractual clauses with necessary supplementary measures. You can request details and a copy of safeguards at the contact address.

## 6. How to control and delete data

1. **Permissions and alerts.** In Android → Apps → Home or Casa Server, check Permissions and Notifications. You can hide content on the lock screen. Disable unused automations in Home Assistant.
2. **Unlinking.** Before uninstalling, while connected to the server, go to Settings → Alerts and permissions → Home Assistant alerts and disable alerts. This closes the subscription or attempts to remove the FCM token. Manage Ring separately. A failed connection or account change may leave phone or doorbell records on the server. Ask the administrator to review them. Removing Firebase and its registrations under Notifications in Casa Server affects all linked phones.
3. **Diagnostics.** In Settings → Help and diagnostics → Diagnostics you can disable and clear the local log. Manual reports still include app and system information without events or exit history. This does not erase Android logs or previous copies.
4. **Session and files.** Home encrypts the local credential using AES-GCM and an Android Keystore key. Other settings and cache are stored in private app storage. They may remain until you clear app data or uninstall. Also revoke the session or token in your Home Assistant profile. Separately remove exports, WAV samples, key copies and tag data where applicable.
5. **Server.** Removing Home leaves Casa Server, accounts, history, traces, logs and backups intact. The administrator controls retention through integrations, purge settings and backup rotation. Request deletion at each destination, including external providers you used.

## 7. Your rights

Email [hello@cpsaul.com](mailto:hello@cpsaul.com) with your request and, where relevant, the date or reference of your enquiry. You can request access and a copy, correction, erasure, restriction and, where applicable, portability. You can object to processing based on legitimate interests on grounds relating to your particular situation. Where processing relies on consent, you can withdraw it at any time without affecting the lawfulness of earlier processing. The project does not profile you or make solely automated decisions with legal or similarly significant effects on you.

We will respond without undue delay, generally within one month. If complexity or the number of requests warrants up to two additional months, we will notify you within the first month and explain why. Exercising rights is generally free. You can complain to the [data protection authority](https://www.edpb.europa.eu/about-edpb/about-edpb/members_en) where you usually live, work or where the alleged infringement occurred, and seek a judicial remedy.

We will publish dated revisions here and give notice of material changes before introducing new purposes. See the [GDPR](https://eur-lex.europa.eu/eli/reg/2016/679/oj/eng), especially Articles 12–22 and 44–49.
