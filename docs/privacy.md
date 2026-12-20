# Privacy notice for Home (Hogar) and Casa Server

[Español](privacidad.md) · Reviewed 19 December 2026

**Controller for personal data received by the project** — Saúl Castellano · [hello@cpsaul.com](mailto:hello@cpsaul.com). Use this address for support, privacy questions and rights requests.

This notice explains how I process personal data as the controller for Home and Casa Server. **I receive technical reports through Sentry if you opt in, messages you send me and privacy requests.** Distributing these apps gives me no access to your Home Assistant installation. This notice does not cover processing you choose to carry out in your own installation.

## 1. Error reporting with Sentry

I use **Sentry** to detect faults, identify affected versions, prioritise fixes and check whether an issue recurs after an update. For example, I can see that pairing failed without receiving the device setup code.

**What I receive.** Each report contains a random event ID, a predefined error code or, if the app or Home Assistant fails, the exception type and stack trace (class or module, function, file and line of code), the app version (and Home Assistant version in Casa Server), platform, Android API level and error severity. It also includes the device model and manufacturer, Android version, device type (phone, tablet or TV), total and free memory and storage rounded, network type (Wi-Fi, Ethernet or mobile data, no addresses), the state of each Casa Server part (for example, "Matter running"), the app's last 50 steps as fixed codes (screens opened and technical events, no device names or text), the duration of each start-up phase and, in Home Assistant, the domain of the affected integration (for example, "mqtt"). Each app start counts as a session, sent at the next start with only whether it ended normally or with a crash, to measure the stability of each version. **Logs on Casa Server failures.** When Casa Server, Home Assistant or Matter fails, does not start or hangs, the report also includes the last lines (at most 300 per file) of Casa Server's step journal, its runtime and Matter logs, and the current and previous Home Assistant log. Before sending, IP and MAC addresses, URLs, e-mails, keys, tokens, long identifiers and entity IDs are removed. Names you gave to devices or rooms may remain. Logs are sent with at most one failure every 30 minutes and five per day. The **Diagnostics → Send to Sentry** button sends the same immediately. If Home Assistant stops responding for 30 seconds, the function where each thread is waiting is sent, without variables. Without a connection, up to 10 reports are kept on the device and sent later; at most 20 are sent per day. Sentry records the time of receipt and receives your IP address when the connection is established. A new ID is generated for each report and does not permanently identify your phone.

**What is excluded.** Apart from the filtered Casa Server logs described above, automatic reports do not include error text, variables, credentials, server addresses, device names or states, automations, location, biometric data, images or audio. I do not use these reports for advertising, tracking habits or profiling.

**Your choice.** The legal basis is your consent (GDPR Art. 6(1)(a)). If a build includes a Sentry destination, each app asks on its first normal launch. Only **Share** turns reporting on. **Not now** or dismissing the prompt leaves it off. You can continue without sharing and will not be asked at every launch. Builds without a configured destination do not send reports.

In Home, open **Settings → Privacy** or, before connecting your home, **About → Privacy**. In Casa Server, choose **Privacy** on the main control panel. You can select **Share** or **Stop sharing errors**. Withdrawal stops new reports without affecting earlier processing. Local logging and manual exports are controlled separately.

Each app remembers the choice, date and notice version for that destination on the device. Reports do not include this preference. Your choice persists across updates and is replaced when you change it. Clearing app data or uninstalling removes the preference. A new destination or a new version of the consent request requires a new decision.

**Recipients and retention.** Functional Software, Inc. (Sentry) processes events on my behalf with the help of its [subprocessors](https://sentry.io/legal/subprocessors/). The intended retention period is 30 days. Project retention, EU hosting and exclusion of IP addresses from stored events must be verified before enabling the service. If you need information about an earlier report, please provide the app, version and approximate time of the error. These details may not be enough to distinguish your event.

## 2. Enquiries and reports you send me

If you write to me, I receive your email address, the name shown in the message, date, content and any files you choose to attach. A manually exported report may include usage times, system information, app exits and connection or pairing events. **Exporting a report does not send it to me.** Review the file before sharing and remove secrets and other people’s data.

I use this information to reply, reproduce the issue and fix it. My legal basis is the legitimate interest in providing support and maintaining the software (GDPR Art. 6(1)(f)). Sending information is voluntary. Without sufficient details I may be unable to investigate. My email provider processes messages for delivery and storage. I keep them while necessary to resolve the enquiry and follow up, unless required by law or needed to defend a specific claim.

## 3. Privacy requests

I process your contact details, request and response to meet my legal obligations (GDPR Arts. 6(1)(c) and 12–22). If I have reasonable doubts about your identity, I may request the minimum additional information needed to verify it. I keep necessary evidence of handling the request for applicable statutory periods. I may disclose information to a competent authority when required by law.

## 4. International transfers

Sentry and its providers may process information outside the European Economic Area, including in the United States. [Sentry’s Data Processing Addendum](https://sentry.io/legal/dpa/) provides for the use of European Commission standard contractual clauses, as applicable. You may ask me about destinations and for a copy of the safeguards that apply to your data.

## 5. How to exercise your rights

Write to the email address above. You can request access and a copy, correction, erasure, restriction of processing and, where applicable, portability. You can object to processing based on legitimate interests on grounds relating to your particular situation. I do not make solely automated decisions that have legal or similarly significant effects on you.

I will respond without undue delay, generally within one month. If complexity or the number of requests warrants up to two additional months, I will notify you within the first month and explain why. Exercising rights is generally free. You can complain to the [data protection authority](https://www.edpb.europa.eu/about-edpb/about-edpb/members_en) where you usually live, work or where the alleged infringement occurred, and seek a judicial remedy.
