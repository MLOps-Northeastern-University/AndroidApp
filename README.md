# CareLoop

CareLoop is the patient app for Mednova, an MLOps course project at Northeastern University.

The app collects the health readings that the care plan asks for. It reminds the patient at the correct
times. It shows the decisions of the care team. It sends all data to the Mednova API.

The app follows the Mednova Android contract, version 1, and option C of the Mednova GCP architecture. In
option C, the same model runs on the phone and on the server.

> Course project. Synthetic data only. Not a medical device. In an emergency, call 911.

| Today | Check-in and next appointment | Sleep and your day | Your readings |
|---|---|---|---|
| ![Today](docs/screenshots/today.png) | ![Today, more](docs/screenshots/today_more.png) | ![Sleep and your day](docs/screenshots/today_cards.png) | ![Your readings](docs/screenshots/readings.png) |
| **Medicines** | **Your medicines changed** | **Check-in** | **Safety help, offline** |
| ![Medicines](docs/screenshots/medicines.png) | ![Medicines changed](docs/screenshots/medicines_changed.png) | ![Check-in](docs/screenshots/checkin.png) | ![Help](docs/screenshots/help.png) |
| **Care** | **Messages** | **Confirm the care team** | |
| ![Care](docs/screenshots/care.png) | ![Messages](docs/screenshots/messages.png) | ![Confirm](docs/screenshots/confirm_team.png) | |

## Features

### 1. Enroll

- The patient reads the welcome screen and the consent screen.
- The consent screen tells what the app shares, who sees it, and until when.
- The patient types the code from the clinic, then confirms the care team.
- The app asks for Health Connect access only for the metrics in the care plan.
- The app asks for permission to show notifications.

### 2. Today

- The app shows the day number in the monitoring window and the number of days left.
- The app shows the medicines for today, with Taken and Skip.
- The app shows the next check-in, the next appointment, and the newest messages.
- The app shows the time of the last sync. "Sync now" starts a sync.
- The app shows the newest blood sugar, blood pressure, and weight.
- "Your readings" shows these values for the last 8 days.
- "Last night" shows the time asleep, the sleep stages, and the wake-ups.
- "Your day" shows the heart rate and the steps.
- The app shows each value next to the usual value of the patient.
- The usual value is the median of up to 7 earlier days. The app needs at least 3 days.
- Today shows no score and no "good" or "bad" label.

### 3. Health data sync

- A background sync runs every hour.
- Between syncs, a local run starts every 15 minutes.
- The local run reads Health Connect, runs the model, and checks the safety rules. It does not use the network.
- A data check tells the patient which data is missing.

### 4. Check-in

- The questions come from the condition packs of the patient.
- The check-in starts at the time in the pack, or when the care team asks for it.
- The question types are choice, multiple choice, number, and text.
- The safety rules check the answers at once. They do not need the network.
- When a rule matches, the app shows help: call 911, call the care team, or information.

### 5. Manual readings

- The patient can type a blood sugar value (with the meal), a blood pressure value, and a weight.
- Use this when no device sends the value. A watch cannot measure blood sugar.

### 6. Medicines

- The app shows the current prescription.
- A reminder shows at each dose time. The patient selects Taken, Skip, or Snooze (10 minutes).
- The app sends a dose as missed when it is not marked 3 hours after its time.
- The app shows the last 7 days. Tap a day to see each dose.
- "Your medicines changed" shows the medicines that the care team added, changed, or stopped.
- The app sets reminders 48 hours ahead. The reminders continue when the phone has no network.
- Doses follow the time zone of the phone.

### 7. Appointments

- The app shows the place or the video link.
- Reminders show on the day before and 2 hours before.
- "Add to calendar" opens the calendar app.

### 8. Requests

- The patient can ask for an appointment, an urgent appointment, or a call back.
- Before an urgent request, the app always shows the 911 screen.
- The app shows the status of each request.

### 9. Lab results

- The app shows the value, the unit, the normal range, the date, the flag, and the note from the care team.
- The app opens the PDF report when there is one. It deletes the PDF after it shows it.

### 10. Care team

- The app shows the doctor, the hospital, the phone number, and the hours.
- "Call" opens the phone dialer.

### 11. Messages

- The app shows reviews from the care team, nudges, and updates for requests and appointments.

### 12. Profile and privacy

- The patient can change the contact details. This needs a network.
- The app shows what it shares, and until when.
- The app shows the notification settings.
- "Stop sharing" ends monitoring and deletes the data on the phone.

### 13. On-device model

- The app runs the LiteRT model for the condition on new readings.
- When the result is above the threshold, the app shows a nudge at once.
- The app sends each prediction to the API, with the model version and the inputs.
- The API can send a new model version. The app does not need an update.
- Before it changes to a new version, the app checks the file size, the sha256, and the test cases.
- When a check fails, the app keeps the previous version and reports the failure.
- The app keeps the previous version for a rollback.
- When a model crashes the app, the app marks it as failed at the next start. Then it uses the previous version.

### Demo tools (debug builds only)

Open **You > Demo tools**. You can:

- Write demo readings into Health Connect, or remove them.
- Replay the synthetic week: 8 days of synthetic data. The blood sugar comes from simglucose.
- Act as the care team: change the prescription, move an appointment, send a message, ask for a check-in, or
  add a lab result.
- Roll the model out or back, or send a bad model file.
- End monitoring, or turn off the connection.

## How the app connects

```
 Health Connect ──read──▶ ┌──────────────┐ ──HTTPS + patient token──▶ Mednova API (/v1/me/...)
 patient taps   ──save──▶ │ local outbox │ ◀──────── care plan, messages, labs, models ────────
 alarms, nudges ◀──────── │  + Room DB   │
                          └──────────────┘ ◀── FCM data message: {"type": "..."} (no health data)
```

- The app writes each change to a local outbox first.
- One sync worker sends the outbox. Then it gets the updates.
- Four events start a sync: the hourly timer, a patient action, a push message, and the start of the app.
- The app talks only to the Mednova API and to Firebase.
- The app does not open a port. The server can reach the phone only with a push message.
- A push message contains only a type. It contains no health data.
- The app uses the 17 calls of the contract. Each path is `/v1/enroll` or starts with `/v1/me`.
- [docs/CONTRACT_NOTES.md](docs/CONTRACT_NOTES.md) gives each decision that the contract left to the app.

## Privacy and safety

- The app reads Health Connect only for the metrics in the packs, and only during the monitoring window.
- The app encrypts the health values, the names, the texts, and the patient token with an Android Keystore key.
- Notifications are private. The lock screen version shows no reading.
- Logs contain no health values. URLs and push messages contain no health data.
- Backups are off.
- The app does not show a risk score or a diagnosis. It does not change medicines.

At Stop sharing, or at the end of monitoring, the app does these steps:

1. It destroys the key.
2. It deletes its database, files, alarms, work, and push token.
3. It asks Android to remove its Health Connect access.

## Requirements

- Android Studio, for its JDK 21.
- The Android 17 (API 37) SDK platform.
- A phone or an emulator with Android 16 or later, and Health Connect.

| Item | Version |
|---|---|
| Gradle | 9.8.1 |
| Android Gradle plugin | 9.4.1 |
| compileSdk, targetSdk | 37 |
| minSdk | 36 |
| LiteRT | 2.3.0 |
| Room | 2.8.5 |
| WorkManager | 2.12.0 |

On Android 17, a connection to a server on the local network needs the `ACCESS_LOCAL_NETWORK` permission. An
example is `10.0.2.2` from an emulator. The demo server in the app and Cloud Run do not need it.

## Build and install

1. Set the JDK:

   ```
   export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
   ```

2. Run the core tests and build the debug app:

   ```
   ./gradlew :core:test :app:assembleDebug
   ```

3. Install the app on the connected phone or emulator:

   ```
   ./gradlew :app:installDebug
   ```

## Use the demo server

The default build uses the demo server in the app (`net/FakeServer`). It answers the calls of the contract
without a network.

1. Open CareLoop.
2. Enter the code **DEMO-CARE**. The demo patient has the type 2 diabetes pack and the hypertension pack.
3. To load data, open **You > Demo tools > Replay the synthetic week**.

The synthetic week:

- By default, the replay writes into the app only. It does not change Health Connect.
- A switch above the button writes the replay into Health Connect. Then other apps can read the data.
- Use the switch on an emulator only.
- To remove the data, select **Remove demo readings**. You can also use the Health Connect app: App
  permissions > CareLoop > Delete data.
- When you uninstall the app, its Health Connect records can stay.

[docs/DEMO.md](docs/DEMO.md) is a 15-minute walk through all features with the demo server.

## Use a real API

Build and install with the API mode and the base URL:

```
./gradlew :app:installDebug -PcareloopApiMode=http -PcareloopApiBaseUrl=http://10.0.2.2:8000
```

| Gradle property | What it sets |
|---|---|
| `careloopApiMode` | `fake` (the default, the demo server) or `http`. |
| `careloopApiBaseUrl` | The API base URL. Emulator: `http://10.0.2.2:8000`. Phone on USB: `http://127.0.0.1:8000`, with `adb reverse tcp:8000 tcp:8000`. Cloud: the Cloud Run `https://` URL. |
| `careloopFirebaseAppId`, `careloopFirebaseApiKey`, `careloopFirebaseProjectId`, `careloopFirebaseSenderId` | These turn on push messages. Without them, the hourly sync does the same work, but slower. You do not need `google-services.json`. |

Only debug builds can use plain HTTP, and only to local hosts.

## Make a signed release

```
./gradlew :app:assembleRelease -PcareloopKeystoreFile=/path/to/key.jks -PcareloopKeystorePassword=... \
    -PcareloopKeyAlias=careloop -PcareloopKeyPassword=...
```

- On CI, set the same values as `ORG_GRADLE_PROJECT_careloopKeystorePassword` and the other names.
- Without these values, the release APK is not signed.
- Keep the keystore out of the repository. `.gitignore` blocks `*.jks` and `*.keystore`.

## Run the checks

GitHub Actions (`.github/workflows/build.yml`) runs the checks on each push and pull request. The checks are
the core tests, the app unit tests, lint, the debug and release builds, and the contract checks.

```
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug
python3 tools/check_contract.py
```

`check_contract.py` makes sure that:

- Only one class opens a network connection.
- Each path is `/v1/enroll` or starts with `/v1/me`.
- Log calls show no values.
- Each notification has a lock screen version.
- The release app has no exact alarm, phone, calendar, or Health Connect write permission.
- Only debug builds can use plain HTTP.
- Backups are off.
- The push service reads only the `type`.
- Each PendingIntent is immutable.
- Only the components that Android must reach are exported.
- The text contains no em dash or en dash.

## Run the instrumented tests

> Run these tests on an emulator only. The Gradle task installs CareLoop and then removes it. On your own
> phone, this deletes your enrollment.

```
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest
```

- The tests use the demo server.
- The test runner (`CareLoopTestRunner`) gives WorkManager a test instance. Thus the background syncs of the
  app do not start during a test.
- The API tests check the headers, ETags and 304, and the reject codes.
- They also check 413, 401 (UNAUTHORIZED and ENROLLMENT_ENDED), 422, repeated requests, and the model sha256.
- The sync tests make sure that the outbox stays after a failed sync, and that the app then sends it once.
- The privacy tests make sure that the end of monitoring deletes all data.
- The privacy tests also make sure that the database files contain no name, medicine, phone number, reading,
  or message text.
- Other tests cover dose changes during a send, Retry-After, late push messages, time zone changes, the
  safety rules, the help notification, and the snooze.
- The Espresso tests go through the welcome, consent, a wrong code, and the demo code. They also open a
  past day in Medicines.

| Test set | Count |
|---|---|
| Core JVM tests | 86 |
| App unit tests | 3 |
| Instrumented tests | 47 |

## Make the demo files

The demo models are logistic regressions in the TFLite format:

```
pip install flatbuffers ai-edge-litert numpy
python3 tools/make_demo_models.py
```

The synthetic week comes from simglucose:

```
pip install simglucose "setuptools<81" numpy
python3 tools/make_replay.py --seed 7
```

## Project layout

```
core/   Pure Java with unit tests: care plan, condition packs, safety rule evaluator, check-in answers,
        dose schedule and changes, readings and 15-minute buckets, outbox rules, error outcomes,
        and model checks, inputs, and decisions. The example bodies of the contract are test fixtures.
app/    Android: data (Room, sealed with a Keystore key), net (the 17 calls, HTTP and demo transports),
        sync (one engine, WorkManager, push handling), health (Health Connect), meds and reminders
        (alarms with setWindow), checkin, safety, requests, model (LiteRT), push (FCM), privacy
        (clean-up at the end), and ui.
tools/  check_contract.py (static checks), make_demo_models.py (demo .tflite models), and
        make_replay.py (the synthetic week).
docs/   Contract notes, the demo script, and screenshots.
```

## Limits

- In Doze, Android can hold a reminder until the next maintenance window. The contract asks for
  `setWindow` without the exact alarm permission.
- The app supports feature spec 2 only.
- The `nudges` field in the pack is an assumption of the app. The server team must confirm it.
- The synthetic blood sugar uses type 1 physiology. Use it for demos only.

## Credits

CareLoop started from the source of [Mednova Home](https://github.com/ayushvarma7/mednova-home). The first
commit imports that source with no changes. CareLoop keeps its Keystore vault, its Health Connect code, its
notification style, and its accessibility choices. The other parts follow the contract.
