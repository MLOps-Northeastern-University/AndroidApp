# CareLoop

CareLoop is the patient app for Mednova, an MLOps course project at Northeastern University.

The app collects the health readings that the care plan asks for. It reminds the patient at the correct
times. It shows the decisions of the care team. It sends all data to the Mednova API.

The app follows the Mednova Android contract, version 1, and option C of the Mednova GCP architecture. In
option C, the same model runs on the phone and on the server.

The app targets Parkinson's first. The condition comes from a condition pack, so other conditions can come back
with their own packs. The type 2 diabetes and hypertension packs stay in the app as a second demo.

For Parkinson's, a Wear OS app (`wear/`) records wrist movement at 100 Hz and sends it to the phone. The phone
seals it, sends it to the API, and computes MLModel's wrist features for the on-device model.

The app talks to the team's Backend in the Backend's shapes. The patient signs in with Firebase Anonymous
sign-in, so the patient makes no account, and the code from the clinic stays the only proof.
[docs/CONTRACT_NOTES.md](docs/CONTRACT_NOTES.md) lists each difference from the contract.

> Course project. Synthetic data only. Not a medical device. In an emergency, call 911.

The Parkinson's demo (DEMO-PARK):

| Today: how was your movement? | Next medicine and the watch | Today's doses as a ring | Messages with the care team |
|---|---|---|---|
| ![Today](docs/screenshots/pd_today.png) | ![Today, more](docs/screenshots/pd_today_more.png) | ![Medicines](docs/screenshots/pd_medicines.png) | ![Messages](docs/screenshots/pd_messages.png) |
| **Get help: 911 or the clinic** | **Care: appointments and calls** | **Ask for an appointment** | **Check and send** |
| ![Get help](docs/screenshots/pd_get_help.png) | ![Care](docs/screenshots/pd_care.png) | ![Request, step 1](docs/screenshots/pd_request.png) | ![Request, step 3](docs/screenshots/pd_request_send.png) |
| **Parkinson's check-in** | **A fall shows help, offline** | **Your medicines changed** | **The watch and the wrist** |
| ![Check-in](docs/screenshots/pd_checkin.png) | ![Help](docs/screenshots/pd_help.png) | ![Medicines changed](docs/screenshots/pd_medicines_changed.png) | ![Confirm](docs/screenshots/pd_confirm.png) |

The diabetes and blood pressure demo (DEMO-CARE):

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
- The patient types the code from the clinic in eight boxes, like a one-time password, then confirms the care
  team.
- When the plan uses the watch, the confirm screen says which wrist and which hours.
- The app asks for Health Connect access only for the metrics in the care plan.
- The app asks for permission to show notifications.

### 2. Today

- The app shows the day number in the monitoring window and the number of days left.
- Parkinson's: Today asks "How was your movement?" about the last full hour: Stiff or slow, Good, Extra
  movement, or I was asleep (see Check-in).
- The app shows the next medicine, with Taken and Skip.
- The app shows the next check-in, the next appointment, and the newest messages.
- The app shows the time of the last sync. "Sync now" starts a sync.
- The app shows the newest blood sugar, blood pressure, and weight.
- "Your readings" shows these values for the last 8 days.
- "Last night" shows the time asleep, the sleep stages, and the wake-ups.
- "Your day" shows the heart rate and the steps.
- The app shows each value next to the usual value of the patient.
- The usual value is the median of up to 7 earlier days. The app needs at least 3 days.
- "Your watch" shows the wear time today and the time of the newest movement data (plans with the watch only).
- Today shows no score and no "good" or "bad" label.

### 3. Health data sync

- A background sync runs every hour.
- Between syncs, a local run starts every 15 minutes.
- The local run reads Health Connect, runs the model, and checks the safety rules. It does not use the network.
- A data check tells the patient which data is missing. With the watch, it also says when no movement came in
  for 2 hours during the recording hours.

### 4. Check-in

- The questions come from the condition packs of the patient.
- The check-in starts at the time in the pack, or when the care team asks for it.
- The question types are choice, multiple choice, number, and text, and the Backend's two types: a scale from
  0 to 3 (None, A little, Some, A lot) and yes or no.
- The Parkinson's check-in asks about OFF episodes, tremor, freezing, falls, and doses on time.
- Parkinson's also has a quick movement check-in about the last full hour, a few taps long. It is on Today at
  any time, in the sheet after a dose is marked taken, and in a few prompts a day at random times. The prompts
  come between 9 AM and 9 PM, inside the watch's hours, and away from dose times. Stiff or slow and Extra
  movement then ask how much.
- The safety rules check the answers at once. They do not need the network. A fall shows "Call your care team".
- When a rule matches, the app shows help: call 911, call the care team, or information.

### 5. Manual readings

- The patient can type a blood sugar value (with the meal), a blood pressure value, and a weight.
- Use this when no device sends the value. A watch cannot measure blood sugar.
- The app offers only the values the plan asks for. The Parkinson's pack asks for none, so Today shows no
  "Add a reading".

### 6. Medicines

- The app shows the current prescription.
- The top of Medicines shows today's doses as a ring: taken, missed, and not marked yet. Under it is the next
  dose to mark, then each dose of the day. Tap a dose to mark it or change it.
- A reminder shows at each dose time. The patient selects Taken, Skip, or Snooze (10 minutes).
- The app marks a dose as missed when it is not marked 3 hours after its time.
- The app sends taken and skipped doses to the API. A taken dose carries when the patient took it, which can be
  earlier than when they logged it. A change or an Undo is sent with the same client_id, and the Backend keeps
  the latest. A missed dose is only the absence of one, so it stays in the history on the phone.
- "This week: doses on time" shows the last 7 days. Tap a day to see each dose.
- "Your medicines changed" shows the medicines that the care team added, changed, or stopped. The Backend gives
  every medicine a new id at each change, so the app matches medicines by name too.
- The app sets reminders 48 hours ahead. The reminders continue when the phone has no network.
- Doses follow the time zone of the phone.

### 7. Appointments

- The Care tab starts with the next appointment. With none, it offers "Ask for an appointment".
- Under it are three buttons: New appointment, Call me back, and Call the clinic.
- The app shows the place or the video link.
- Reminders show on the day before and 2 hours before.
- "Add to calendar" opens the calendar app.

### 8. Requests

- The patient can ask for an appointment, an urgent appointment, or a call back.
- Asking for an appointment takes 3 steps: what it is about (with an optional note and "It is urgent"), up to 3
  days that suit (optional), then check and send. The care team picks the time in Careportal.
- Before an urgent request, the app always shows the 911 screen.
- Care lists each open request under "Coming up", with its status.

### 9. Lab results

- The app shows the value, the unit, the normal range, the date, the flag, and the note from the care team.
- The app opens the PDF report when there is one. It deletes the PDF after it shows it.

### 10. Care team

- The app shows the doctor, the hospital, the phone number, and the hours.
- "Call" opens the phone dialer.
- The clinic's name, phone number, and hours come with the care plan. Without them, the app says to call the
  number on the discharge sheet.

### 11. Messages

- Messages is a chat with the care team. The patient can write, and the team's replies show as bubbles. A
  message that fails to send says so, and a tap tries again.
- The chat also shows reviews from the care team, nudges, and updates for requests and appointments.
- The header says messages are read in clinic hours. "Get help" opens Call 911, Call the clinic, and "Ask my
  care team to call me".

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
- Feature spec 2 reads the readings (diabetes). Feature spec 3 reads the last hour of the wrist: MLModel's seven
  single-wrist features, ported to Java (`core/.../watch/HourFeatures.java`). The core tests check the port
  against values from MLModel's own `features.py`.
- A wrist model runs when new watch movement comes in.
- MLModel has no single-wrist model yet. DEMO-PARK gets a demo model with made-up weights, so the rollout, the
  checks, and the rollback run on a Parkinson's plan. The pack has no nudge text yet, so it sends predictions
  only.

### 14. Wrist movement from the watch (Parkinson's)

- The Wear OS app records the accelerometer at the plan's rate (100 Hz), in g, during the recording hours
  (06:00 to 23:00 by default), and cuts it into 10-minute chunks.
- The care plan can change the rate, the chunk length, the hours, and the wrist (`settings.watch`). The phone
  sends the settings to the watch.
- The watch seals each chunk with its own Keystore key and sends a few at a time to the phone over the Wearable
  Data Layer. The watch has no network permission.
- The phone checks each chunk, seals it in a file, and queues it. The sync sends it to `/v1/me/watch-chunks`
  and then deletes the file. The phone deletes chunks that it cannot send within 3 days.
- A chunk counts as not worn when more than 95% of its seconds are still.
- The watch shows its state, the wrist, and a Pause button. At the end of monitoring the phone tells the watch
  to stop and delete everything.
- Health Connect stays the source for steps, sleep, and heart rate. The watch path adds only raw movement.

### Demo tools (debug builds only)

Open **You > Demo tools**. You can:

- Write demo readings into Health Connect (the last 2 days), or remove them.
- Act as the care team: change the prescription, move an appointment, send a message, ask for a check-in, or
  add a lab result.
- Roll the model out or back, or send a bad model file.
- Make 2 hours of synthetic watch data (sitting, walking, 12 minutes off the wrist, and a tremor before each
  levodopa dose).
- Use this phone as the watch: the phone records its own accelerometer all day, in the plan's hours and at its
  rate, and sends it as the watch would. For a demo without a Wear OS watch: strap the phone to the wrist.
- End monitoring, or turn off the connection.

## How the app connects

```
 Health Connect ──read──▶ ┌──────────────┐ ──HTTPS + Firebase ID token──▶ Mednova API (/v1/me/...)
 Wear OS watch  ─chunks─▶ │ local outbox │ ◀──────── care plan, messages, labs, models ────────
 patient taps   ──save──▶ │              │
 alarms, nudges ◀──────── │  + Room DB   │
                          └──────────────┘ ◀── FCM data message: {"type": "..."} (no health data)
```

- The app writes each change to a local outbox first.
- One sync worker sends the outbox. Then it gets the updates.
- Four events start a sync: the hourly timer, a patient action, a push message, and the start of the app.
- The app talks only to the Mednova API and to Firebase.
- The app does not open a port. The server can reach the phone only with a push message.
- A push message contains only a type. It contains no health data.
- The app uses the 17 calls of the contract, and `/v1/me/watch-chunks` for the watch. Each path is
  `/v1/enroll` or starts with `/v1/me`.
- The Backend has 5 of the 17 calls: enroll, the care plan, the push token, check-ins, and doses. The app uses
  the Backend's shapes for these 5, and the contract's shapes for the other 12.
- Before enroll, the app signs in to Firebase anonymously. Every call sends a fresh Firebase ID token.
- [docs/CONTRACT_NOTES.md](docs/CONTRACT_NOTES.md) gives each decision that the contract or the Backend left to
  the app.

## Privacy and safety

- The app reads Health Connect only for the metrics in the packs, and only during the monitoring window.
- The app encrypts the health values, the names, the texts, and the enrolled sign-in with an Android Keystore
  key.
- Notifications are private. The lock screen version shows no reading.
- Logs contain no health values. URLs and push messages contain no health data.
- Backups are off.
- Watch chunks are sealed on the watch and on the phone. The watch app cannot use the network. Logs show only
  sample counts and minutes.
- The app does not show a risk score or a diagnosis. It does not change medicines.

At Stop sharing, or at the end of monitoring, the app does these steps:

1. It destroys the key.
2. It deletes its database, files (with the watch chunks), alarms, work, and push token.
3. It deletes the anonymous Firebase user and signs out.
4. It asks Android to remove its Health Connect access.
5. It tells the watch to stop and to delete its chunks and its key.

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

The default build uses the demo server in the app (`net/FakeServer`). It answers without a network. For the 5
calls the Backend has, it answers as the Backend does. For the other 12, it answers as the contract says.

1. Open CareLoop.
2. Enter a demo code:
   - **DEMO-PARK**: the Parkinson's patient. The pack is the Backend's pack. Levodopa/Carbidopa is due four times
     a day.
   - **DEMO-CARE**: the patient with the type 2 diabetes pack and the hypertension pack, and the on-device model.
     The enroll screen offers only DEMO-PARK, as MedNova monitors Parkinson's; DEMO-CARE still works when typed,
     and the instrumented tests use it.
3. To load data, open **You > Demo tools**: **Make 2 hours of watch data** for the wrist, and **Write demo
   readings** for steps, sleep, and heart rate.

Demo readings go into Health Connect, so other apps with read access can see them. Use an emulator, or remove
them afterwards: **Remove demo readings**, or the Health Connect app > App permissions > CareLoop > Delete data.
When you uninstall the app, its Health Connect records can stay.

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
| `careloopDevAuth` | `true` in a debug build with `http` and no Firebase values: the app signs in as `dev-<random id>`, which a local Backend with `DEV_AUTH` on accepts. Release and staging builds ignore it. |
| `careloopFirebaseAppId`, `careloopFirebaseApiKey`, `careloopFirebaseProjectId`, `careloopFirebaseSenderId` | The Firebase project of the Backend. They turn on the sign-in and push messages. In `http` mode the sign-in needs them, so enroll fails without them. You do not need `google-services.json`. |

Only debug builds can use plain HTTP, and only to local hosts.

For testers, the staging build is a release build against the staging Backend, signed with the debug key:

```
./gradlew :app:assembleStaging -PcareloopStagingUrl=https://<the Cloud Run URL>
```

In the Firebase console of that project, turn on **Anonymous** sign-in (Authentication > Sign-in method).

## Make a signed release

```
./gradlew :app:assembleRelease -PcareloopKeystoreFile=/path/to/key.jks -PcareloopKeystorePassword=... \
    -PcareloopKeyAlias=careloop -PcareloopKeyPassword=...
```

- On CI, add the repository secrets `CARELOOP_KEYSTORE_B64` (the keystore, base64), `CARELOOP_KEYSTORE_PASSWORD`,
  `CARELOOP_KEY_ALIAS`, and `CARELOOP_KEY_PASSWORD`, and the variable `CARELOOP_STAGING_URL`. The workflow
  signs the release builds only when they are there.
- The watch app is signed with the same key, so the Data Layer pairs it with the phone app:
  `./gradlew :wear:assembleRelease` with the same properties.
- Without these values, the release APK is not signed.
- Keep the keystore out of the repository. `.gitignore` blocks `*.jks` and `*.keystore`.

## Run the checks

GitHub Actions (`.github/workflows/build.yml`) runs the checks on each push and pull request. The checks are
the core tests, the app unit tests, lint, the debug, release, and staging builds, the watch app's lint and
builds, and the contract checks.

```
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :wear:lintDebug :wear:assembleDebug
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
- The watch app has no network permission, no backups, no exact alarms, and private notifications, and it
  exports only its screen, its Data Layer listener, and its boot receiver.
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
| Core JVM tests | 122 |
| App unit tests | 3 |
| Instrumented tests | 51 |

## Make the demo files

The demo models are logistic regressions in the TFLite format:

```
pip install flatbuffers ai-edge-litert numpy
python3 tools/make_demo_models.py
```

The golden values for the wrist features come from MLModel's own `features.py`, run in Docker on a copy:

```
docker run --rm -v /path/to/MLModel/Data_Pipeline:/mlmodel:ro -v "$PWD":/app python:3.11-slim sh -c \
    "pip install -q numpy scipy pandas pyarrow pyyaml && python /app/tools/make_golden_features.py /mlmodel"
```

## Project layout

```
core/   Pure Java with unit tests: care plan, condition packs, safety rule evaluator, check-in answers,
        dose schedule and changes, readings and 15-minute buckets, outbox rules, error outcomes,
        model checks, inputs, and decisions, and the watch (chunk format, resampling, wear time, wrist
        features). The example bodies of the contract are test fixtures.
app/    Android: data (Room, sealed with a Keystore key), net (the 17 calls, HTTP and demo transports),
        sync (one engine, WorkManager, push handling), health (Health Connect), meds and reminders
        (alarms with setWindow), checkin, safety, requests, model (LiteRT), push (FCM), privacy
        (clean-up at the end), and ui.
wear/   The Wear OS app: the recorder service, the sealed queue, the Data Layer sender and listener.
tools/  check_contract.py (static checks), make_demo_models.py (demo .tflite models),
        and make_golden_features.py (golden wrist features from MLModel).
docs/   Contract notes, the demo script, and screenshots.
```

## Limits

- In Doze, Android can hold a reminder until the next maintenance window. The contract asks for
  `setWindow` without the exact alarm permission.
- The Parkinson's model is a demo with made-up weights. MLModel's model uses both wrists; the phone has one.
- The wrist features need 100 Hz. The phone filters each 10-minute chunk alone, so the hourly values differ a
  little from one filter pass over the hour near the chunk edges.
- The Backend has no watch call yet. Until it has one, chunks wait 3 days on the phone, then go.
- The watch app is built and checked, but not yet run on a real watch. Battery use over a day is not measured.
- The `nudges` field in the pack is an assumption of the app. The server team must confirm it.
- The Backend has 5 of the 17 calls. The other 12 fail with 404 against it, and the app drops their items.
- A reinstall loses the anonymous Firebase sign-in. The patient then needs a new code from the clinic.

## Progress

Newest first. One row per milestone, not per small change. No work went through a PR yet, so each row gives
its commits. `main-backup` keeps `main` as it was before the 2026-10-25 work.

| Date | Who | What changed | PR |
|---|---|---|---|
| 2026-10-25 | Ayush Varma | Staging build against the Cloud Run Backend, CI builds of the watch app and staging, and release signing in CI from repository secrets | None (`651ea31`) |
| 2026-10-25 | Ayush Varma | Phone model for Parkinson's: feature spec 3 from the last hour of wrist movement (MLModel's features ported to Java and matched to its own code to 1e-9), and demo models with rollout and rollback on DEMO-PARK | None (`974e33e`, `651ea31`) |
| 2026-10-25 | Ayush Varma | Watch path: the Wear OS app (`wear`), chunks sealed on the watch and the phone and sent over the Data Layer, upload to `/v1/me/watch-chunks`, wear time on Today, the wrist and hours from the care plan, and synthetic and phone-sensor test paths in Demo tools | None (`974e33e`, `791b78c`, `651ea31`) |
| 2026-10-25 | Ayush Varma | Parkinson's pack and the DEMO-PARK demo patient (levodopa four times a day), `scale_0_3` and `yes_no` questions, and fall help; diabetes and hypertension stay as DEMO-CARE | None (`974e33e`, `651ea31`) |
| 2026-10-25 | Ayush Varma | Connected to the team's Backend (`dhruv`): Firebase Anonymous sign-in, the Backend's shapes for its 5 calls, its error messages, a dev sign-in for a local Backend, and the demo server answering like the Backend | None (`974e33e`, `651ea31`) |
| 2026-10-12 | Ayush Varma | Gradle 9.8, AGP 9.4, and Android 17 (API 37); the README rewritten one fact per line | None (`e43a780`, `935b70f`) |
| 2026-10-11 to 12 | Ayush Varma | Review fixes: no lost doses during a send, Retry-After on every call, safe clean-up, safety alerts that do not repeat, rotation and double-tap fixes, with tests for each | None (`9cf5824` to `9fb50bf`) |
| 2026-10-11 | Ayush Varma | The app to the Mednova Android contract v1: storage, API client and sync, medicines and reminders, check-ins, safety help, the Care and Messages tabs, push, the on-device model, demo tools, contract checks, CI, and instrumented tests | None (`5ff19fd` to `6572305`) |
| 2026-10-10 | Ayush Varma | Started from Mednova Home, renamed to CareLoop, and the core models for the care plan, packs, doses, readings, and the outbox | None (`120924f` to `b187af1`) |

## Credits

CareLoop started from the source of [Mednova Home](https://github.com/ayushvarma7/mednova-home). The first
commit imports that source with no changes. CareLoop keeps its Keystore vault, its Health Connect code, its
notification style, and its accessibility choices. The other parts follow the contract.
