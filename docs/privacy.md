# Privacy policy for Hogar and Casa Server

Last updated: 1 January 2027. [Español](privacidad.md)

This policy explains what data Hogar and Casa Server handle, and what happens to it. Hogar (Home in English) is the app to control your home from your phone, tablet or TV. Casa Server is the app that runs Home Assistant on a Google TV Streamer. It follows Regulation (EU) 2016/679 (GDPR) and Spanish Organic Law 3/2018 (LOPDGDD).

<section class="sum" markdown="1">

## At a glance

- **Do I have to create an account?** Not with the developer. You sign in with the account of your own Home Assistant.
- **Where is my home's data?** On your server and your devices. The developer does not receive it and cannot get into your home.
- **Is my location used?** Only if you turn on a feature that needs it. If the app sends it, it goes to your Home Assistant, not to the developer.
- **Is there advertising?** No, and your data is not sold.
- **What does the developer receive?** What you write to them and, only if you accept, crash reports.
- **Does anything else leave my home?** Only with features that need it, such as Firebase notifications, the Cloudflare tunnel or Ring calls.

</section>

## 1. Who is the data controller?

| | |
|---|---|
| **Controller** | Saúl Castellano Pacheco, developer of Hogar and Casa Server (cpsauldev) |
| **Country** | Spain |
| **Email for privacy matters** | [hello@cpsaul.com](mailto:hello@cpsaul.com) |

There is no data protection officer, because one is not required in this case.

The developer is responsible for the data in section 2. The rest stays in your home or goes to a service you choose, which handles it under its own policy.

## 2. What data does the developer receive, what for and for how long?

### 2.1. Crash reports

They are off until you accept them. Each app asks you separately. If you do not accept, everything works the same. If you accept, the app sends reports when it crashes, when it freezes or when an important part does not work, such as the connection or the server's start-up. They include:

- The type of error, which part of the program it happened in and when.
- The version of the app and, in Casa Server, of Home Assistant.
- The manufacturer, model and type of device, the Android version, and the memory and storage, rounded.
- The type of network (Wi-Fi, cable or mobile data), without addresses.
- The app's last 50 steps, as fixed codes. For example, which screen was opened.
- In Casa Server, the state of each part of the server and the type of integration that failed, for example "mqtt".
- A random number, different in each report.

Each app also sends how long it takes to start, and whether the previous session ended well or unexpectedly.

**Casa Server logs.** When the server fails, the report also carries the last lines of the Casa Server, Home Assistant and Matter logs, up to 300 per file. Before sending them, the app removes IP and MAC addresses, links, emails, keys and the identifiers of your devices. **Names you have given to devices or rooms may remain.** The Diagnostics > Send to Sentry button sends the same when you press it.

Except for what may remain in those logs, reports do not include the error message, your passwords, your server's address, the names or states of your devices, your automations, your location, images or audio. Sentry receives them and stores them on the developer's behalf. Your IP address reaches Sentry with the connection, but it is not stored in the report.

- **Purpose**: to find and fix faults.
- **Legal basis**: your consent (Article 6(1)(a) GDPR). You can withdraw it at any time, in Settings > Privacy in Hogar and in Privacy in Casa Server.
- **Retention**: each report is deleted after 90 days at most.

### 2.2. What you send

If you write to the developer, they receive your email address and what you tell them. Both apps can save a diagnostics file on the device. Saving it does not send it: check it before sharing, because it can contain times of use and system data. On GitHub, anyone can see what you post in an issue.

- **Purpose**: to reply and solve the problem.
- **Legal basis**: the legitimate interest in helping people who write (Article 6(1)(f) GDPR) and, if you exercise a right, the legal obligation to respond (Article 6(1)(c)).
- **Retention**: until your query is solved and one year after that at most, unless a law requires keeping it longer.

### 2.3. Google Play

If you install Hogar from Google Play, once it is available there, Google handles the download data under its [privacy policy](https://policies.google.com/privacy). It shows the developer grouped installation statistics, the reviews you publish and, if you share your Android's usage and diagnostics data with Google, information about crashes. The developer uses them to improve the app, based on legitimate interest (Article 6(1)(f) GDPR).

### 2.4. The website

The website has no cookies, forms or statistics. It is hosted on GitHub Pages, and GitHub logs visitors' IP addresses for security, under its [privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement). The developer does not receive those addresses. The legal basis is the legitimate interest in offering the page securely (Article 6(1)(f) GDPR).

## 3. What does Hogar send to your Home Assistant?

Hogar connects to the server you choose. It sends your commands and reads the state of your devices. If several people live in your home, whoever manages Home Assistant can see what each phone sends.

Each of these features is off until you turn it on:

- **I'm home.** Hogar sends your phone's position when you enter or leave the home zone, when you turn the feature on and after the phone restarts. If sending fails, it tries again later. It does not send your route. It works with the app closed, which is why Android asks you to allow location all the time.
- **Near the door, and notices when you arrive or leave.** The phone checks whether you are in the home zone and whether the lock is nearby over Bluetooth. It sends your Home Assistant the result, for example that you have just arrived, but not your coordinates. These can also work with the app closed.
- **Phone data.** You choose each one: battery, Wi-Fi name, next alarm, Do Not Disturb and today's steps.
- **Notifications.** The phone registers with your Home Assistant using a random identifier, the app version and the Android version.

Android and Google Play services work out the position, according to your phone's location settings. To stop sending something, turn it off in Hogar or remove the permission in Android. What your Home Assistant already received is deleted there.

## 4. What data goes to other services?

With all these features, the service also receives your IP address.

### 4.1. Firebase notifications

They are optional, and there are two other ways to get notifications that do not use Firebase. They work with a Firebase project that belongs to whoever manages the server, not to the developer. Google receives your phone's notification identifier, an installation identifier, and technical data about the device and the app. **The text of the notification does not go through Google**: the message only carries a random reference, and Hogar asks your Home Assistant for the text. See the [Firebase documentation](https://firebase.google.com/support/privacy).

### 4.2. Access from outside with Cloudflare

Casa Server can open a Cloudflare tunnel with your own account. It is off until you enter your token. While you use it, what travels between your phone and your home goes through Cloudflare, which encrypts the connections but can technically see their content. Its [privacy policy](https://www.cloudflare.com/privacypolicy/) applies.

### 4.3. Ring

If you receive calls from the Ring intercom in Hogar, the audio travels between your phone and the intercom through Ring. The microphone is only used during the call. Hogar does not store conversations. If you record a sample to adjust the sound, it stays in the phone's memory until you save it or leave. The [Ring privacy notice](https://ring.com/privacy-notice) applies.

### 4.4. GitHub

The versions of Hogar that can install Casa Server download it from GitHub. On the device that has Casa Server, Hogar also checks there for a new version. GitHub receives which file you ask for, but not your home's data. Its [privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement) applies.

### 4.5. Matter devices

To add a Matter device, Hogar uses the Google Play services assistant. Google handles the data of that process under its [privacy policy](https://policies.google.com/privacy).

### 4.6. Home Assistant and its integrations

Casa Server includes Home Assistant, an independent project. It can connect to the internet on its own, for example to look for updates or download components, and it asks you whether you want to share statistics with its authors. Its [privacy page](https://www.home-assistant.io/privacy/) explains this. Each integration you add, such as Alexa, Ring or the one for your robot, can send data to its manufacturer.

## 5. What stays on your devices?

**In Hogar**: your server's address, your session, your settings and a copy of your home's last state, to open faster.

**In Casa Server**: your whole Home Assistant, with its history, users and passwords, and the keys of your Matter network. The backup you export contains those passwords and keys, and **it is not encrypted**. Keep it in a safe place.

Neither app is included in Android backups.

Hogar uses these permissions. Android asks you before granting the most sensitive ones:

- **Location, also in the background**: for the features in section 3 and to read the Wi-Fi name.
- **Nearby devices (Bluetooth)**: to know whether the lock is nearby.
- **Physical activity**: for today's steps and to know whether you arrive on foot.
- **Camera**: to read QR codes. Images are read on the phone and not stored.
- **Microphone**: to talk through the intercom.
- **NFC**: to read and write tags.
- **Fingerprint or face**: to confirm actions such as opening the door. Android does the check, and the app only receives whether it succeeded.
- **Notifications, alarms, display over other apps and full screen**: for notices and calls.
- **Install apps**: to install Casa Server. Android asks you to confirm.

Casa Server uses the network, Bluetooth, if you turn on the bridge for your sensors, and automatic start-up. With the bridge, Home Assistant receives the Bluetooth signals within range, including those from other people's devices.

If Hogar reads a notice aloud, it hands the text to the voice engine you have on Android.

## 6. The other people in your home

Your system can record when someone comes in, a camera's image or a phone's location. You decide what is stored and who sees it. Tell the people in your home and those who visit. If you use it outside a purely domestic setting, for example in a business or a flat you rent out, you may be the controller of that data under the GDPR.

## 7. Who is the data shared with?

The data the developer receives is not sold or handed over, except where the law requires it. Crash reports are processed on the developer's behalf by [Sentry](https://sentry.io/privacy/) (Functional Software, Inc.). The email provider processes the messages you send. The rest of the data goes to the services in section 4.

## 8. Are there international transfers?

Crash reports are stored in Germany. Sentry is a United States company, and could process them from there or from other countries. It relies on the EU-US Data Privacy Framework and the European Commission's standard contractual clauses, as explained in [its document on transfers](https://sentry.io/astro-assets/trust/International-Data-Transfers-With-Sentry-2025-12-26.pdf).

Google, Cloudflare, Ring, GitHub and the manufacturers of your integrations can process data outside the European Economic Area, mainly in the United States. Their policies explain with what safeguards.

## 9. What rights do you have?

You can ask for access to your data, its rectification or erasure, the restriction of its processing and its portability, and object to processing based on legitimate interest. You can also withdraw your consent at any time, without affecting what was done before.

Write to [hello@cpsaul.com](mailto:hello@cpsaul.com). It is free, and you will receive a reply within one month. Crash reports do not carry your name or account, so it may not be possible to know which one is yours. It helps to give the app, the version and the approximate time.

If you think your data is not handled properly, you can complain to the [Spanish Data Protection Agency](https://www.aepd.es) or the authority in your country.

For data held by a service in section 4, contact that service.

## 10. How do you delete your data?

- **In Hogar**: uninstalling it deletes what it stores on the device. Also remove the phone in your Home Assistant, in Settings > Devices & services > Mobile App.
- **In Casa Server**: uninstalling it deletes your whole Home Assistant. Export a copy first if you want to keep it.
- **In Firebase and Cloudflare**: delete the project or the tunnel in your account with that service.
- **Crash reports**: they are deleted automatically within the period in section 2.1.

## 11. Is your data safe?

Your session and tokens are stored encrypted with Android's keystore. Connections with the services in section 4 are encrypted. Hogar only connects to your Home Assistant over `https://`, except when both are on the same device.

No system is infallible. Lock your devices, use different passwords and keep the apps up to date.

## 12. Is it compulsory to give data? What if you are a minor?

It is not compulsory. Without the data a feature needs, only that feature stops working.

To accept crash reports you must be the age required by your country's law, which is 14 in Spain. If you are younger, your parent or guardian has to accept them.

The developer does not make automated decisions or build profiles.

## 13. Links and changes

The apps and this policy have links to other sites, which have their own policies. If this policy changes, the date at the top will change. If what is sent in crash reports changes, the app will ask you again.
