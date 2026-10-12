# CareLoop

The patient app for Mednova (MLOps, Northeastern University). CareLoop collects the health readings a
patient's care plan asks for, reminds them on time, shows what the care team decided, and sends everything to
the Mednova API. It follows the **Mednova Android contract, version 1** and the **Mednova GCP architecture**
page (option C: the same model runs on the phone and on the server).

Course project on synthetic data. Not a medical device.

| Today | Check-in and next appointment | Sleep and your day | Your readings |
|---|---|---|---|
| ![Today](docs/screenshots/today.png) | ![Today, more](docs/screenshots/today_more.png) | ![Sleep and your day](docs/screenshots/today_cards.png) | ![Your readings](docs/screenshots/readings.png) |
| **Medicines** | **Your medicines changed** | **Check-in** | **Safety help, offline** |
| ![Medicines](docs/screenshots/medicines.png) | ![Medicines changed](docs/screenshots/medicines_changed.png) | ![Check-in](docs/screenshots/checkin.png) | ![Help](docs/screenshots/help.png) |
| **Care** | **Messages** | **Confirm the care team** | |
| ![Care](docs/screenshots/care.png) | ![Messages](docs/screenshots/messages.png) | ![Confirm](docs/screenshots/confirm_team.png) | |

## What it does

The thirteen features of contract version 1:

1. **Enroll**: welcome, consent (what is shared, with whom, until when), the clinic's code, confirm the care
   team, Health Connect access for the pack metrics only, and notifications.
2. **Today**: day N of the window, today's medicines with Taken buttons, the check-in, the next appointment,
   the newest messages, the last sync time, and Sync now. Additions to the contract, all descriptive with no
   score: the latest blood sugar, blood pressure, and weight (with an 8-day history), last night's sleep, and
   the day's heart rate and steps, each next to the patient's own usual.
3. **Health data sync**: every hour in the background, plus a data check that says what is missing.
4. **Check-in**: the questions from the patient's condition packs, at the pack's time or when the care team
   asks. The pack's safety rules check the answers at once, with no network.
5. **Manual readings**: blood sugar (with the meal), blood pressure, and weight, for what no device sends.
6. **Medicines**: the prescription, a reminder at each dose time with Taken, Skip, or a 10-minute snooze, the
   last 7 days, and "Your medicines changed" with what was added, changed, and stopped. Reminders keep going
   while the phone is offline.
7. **Appointments**: place or video link, reminders the day before and 2 hours before, Add to calendar.
8. **Requests**: an appointment, an urgent appointment (the 911 screen comes first, every time), or a call
   back, with each request's status.
9. **Lab results**: value, unit, range, date, the care team's flag and note, and the PDF when there is one.
10. **Care team**: doctor, hospital, phone, hours, and a Call button.
11. **Messages**: reviews, nudges, and request and appointment updates.
12. **Profile and privacy**: contact details, what is shared and until when, notification settings, Stop sharing.
13. **On-device model**: scores new readings with the condition's LiteRT model, nudges at once, and takes new
    versions from the API with no app update (download, sha256 and test-case checks, switch, rollback).

## How it connects

```
 Health Connect ──read──▶ ┌──────────────┐ ──HTTPS + patient token──▶ Mednova API (/v1/me/...)
 patient taps   ──save──▶ │ local outbox │ ◀──────── care plan, messages, labs, models ────────
 alarms, nudges ◀──────── │  + Room DB   │
                          └──────────────┘ ◀── FCM data message: {"type": "..."} (no health data)
```

Every write goes to a local outbox first. One sync worker sends it and then fetches updates, in the
contract's order. Four things start it: the hourly timer, a patient action, a push, and opening the app.
Between syncs, a 15-minute local run reads Health Connect, runs the model, and checks the safety rules with no
network, as the architecture page asks. The
app talks only to our API and Firebase, never opens a port, and never puts health data in logs, pushes, or
URLs. Details, and every choice the contract left to the app, are in
[docs/CONTRACT_NOTES.md](docs/CONTRACT_NOTES.md).

## Build and run

Needs Android Studio (for its JDK 21), the Android 17 (API 37) SDK platform to compile against, and a phone or
emulator on Android 16 or later, with Health Connect. The build uses Gradle 9.8 and Android Gradle plugin 9.4.
The app targets API 37 (Android 17). On Android 17, reaching a server on the local network (for example
`10.0.2.2` from an emulator) needs the `ACCESS_LOCAL_NETWORK` permission; the built-in demo server and Cloud Run do not.

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :core:test :app:assembleDebug
./gradlew :app:installDebug
```

By default the app uses the **demo server** built into it (`net/FakeServer`), which answers the contract's
endpoints offline. Enroll with the code **DEMO-CARE** (a patient with the type 2 diabetes and hypertension
packs). In a debug build, **You > Demo tools** writes demo readings into Health Connect and plays the care
team: change the prescription, move an appointment, send a message, ask for a check-in, add a lab result,
roll out or roll back the model, send a bad model file, end monitoring, and turn the connection off.

**Synthetic week.** Demo tools > **Replay the synthetic week** loads eight days of synthetic data: blood sugar
from simglucose, with sleep, heart rate, steps, blood pressure, and weight. By default it goes straight into
the app and never touches Health Connect, so it is safe on your own phone. The switch above the button writes
it into Health Connect instead, which tests the full read path; other apps can then read it, so use that on
the emulator, and remove it with **Remove demo readings** (or in the Health Connect app: App permissions >
CareLoop > Delete data). Uninstalling the app may leave its Health Connect records behind.

[docs/DEMO.md](docs/DEMO.md) is a 15-minute walk through every contract feature with the demo server.

To use a real API:

```
./gradlew :app:installDebug -PcareloopApiMode=http -PcareloopApiBaseUrl=http://10.0.2.2:8000
```

| Gradle property | What it sets |
|---|---|
| `careloopApiMode` | `fake` (default, the demo server) or `http` |
| `careloopApiBaseUrl` | The API base URL. Emulator: `http://10.0.2.2:8000`. Phone over USB: `http://127.0.0.1:8000` with `adb reverse tcp:8000 tcp:8000`. Cloud: the Cloud Run `https://` URL. Only debug builds allow plain HTTP, and only to local hosts. |
| `careloopFirebaseAppId`, `careloopFirebaseApiKey`, `careloopFirebaseProjectId`, `careloopFirebaseSenderId` | Turn push on. Without them, push is off and the hourly sync does the same work, only slower. No `google-services.json` is needed. |

A signed release APK, for testers:

```
./gradlew :app:assembleRelease -PcareloopKeystoreFile=/path/to/key.jks -PcareloopKeystorePassword=... \
    -PcareloopKeyAlias=careloop -PcareloopKeyPassword=...
```

On CI, pass the same values as `ORG_GRADLE_PROJECT_careloopKeystorePassword` and so on. Without them the release
APK is unsigned. Keep the keystore out of the repo (`.gitignore` blocks `*.jks` and `*.keystore`).

## Project layout

```
core/   Pure Java, unit tested: the care plan, condition packs, safety rule evaluator, check-in answers,
        dose schedule and changes, readings and 15-minute buckets, the outbox rules, error outcomes,
        and the model checks, features, and decisions. Contract example bodies are test fixtures.
app/    Android: data (Room, sealed with a Keystore key), net (the 17 calls, HTTP and demo transports),
        sync (one engine, WorkManager, push handling), health (Health Connect), meds and reminders
        (alarms with setWindow), checkin, safety, requests, model (LiteRT), push (FCM), privacy
        (clean-up at the end), and ui.
tools/  check_contract.py (static checks for the contract's rules), make_demo_models.py (writes the
        demo .tflite models), and make_replay.py (writes the synthetic week).
docs/   Contract notes, the acceptance checklist, and screenshots.
```

## Checks

GitHub Actions (`.github/workflows/build.yml`) runs the core tests, lint, both builds, and the contract checks
on every push and pull request.

```
./gradlew :core:test :app:lintDebug
python3 tools/check_contract.py
```

Instrumented tests run on a device with the demo server. Their runner (`CareLoopTestRunner`) gives WorkManager a test instance, so the
app's own background syncs never start during a test and race its setup; the tests drive the sync engine
themselves. The API tests check the headers on every call,
ETags and 304, reject codes, 413, 401 UNAUTHORIZED and ENROLLMENT_ENDED, 422, repeated requests, and the model
file's sha256. The sync tests check that the outbox survives a failed sync and is then sent once, that the end
of monitoring deletes everything, and that no name, medicine, phone number, reading value, or message text can
be found in the database files. Others cover a dose changed while its send is on the way, Retry-After, late
pushes, time zone changes, the safety rules across a check-in and a reading, the help notification, and the
10-minute snooze. Espresso tests walk through welcome, consent, a wrong code, and the demo code to the
confirm screen, and open a past day in Medicines.

```
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest
```

Run them on an emulator only. The test run installs and then uninstalls CareLoop on the device, so on your own
phone it would delete your enrollment.

`check_contract.py` checks that only one class opens a network connection, that every path is `/v1/enroll`
or under `/v1/me`, that log calls print no values, that every notification has a lock-screen version, the
permissions (no exact alarms, phone, calendar, or Health Connect writes in release), plain HTTP only in debug,
backups off, that the push service reads only the `type`, that every PendingIntent is immutable, and that only
the components Android must reach are exported.

The demo models are logistic regressions written straight into the TFLite format:

```
pip install flatbuffers ai-edge-litert numpy
python3 tools/make_demo_models.py
```

The synthetic week is made with simglucose (type 1 physiology, so demo data only):

```
pip install simglucose "setuptools<81" numpy
python3 tools/make_replay.py --seed 7
```

## Privacy

- Health Connect is read only for the metrics in the patient's packs, and only during the monitoring window.
- Health values, names, and texts are stored encrypted with an Android Keystore key; the patient token too.
- Notifications are private, with a generic lock-screen version, and never show a reading.
- At Stop sharing or the end of monitoring, the app destroys the key, deletes its database, files, alarms,
  work, and push token, and asks Android to remove its Health Connect access.

## Credits

CareLoop started from the source of [Mednova Home](https://github.com/ayushvarma7/mednova-home) (the first
commit imports it unchanged). It keeps that app's Keystore vault, Health Connect plumbing, notification
style, and accessibility choices, and replaces the rest to follow the contract.
