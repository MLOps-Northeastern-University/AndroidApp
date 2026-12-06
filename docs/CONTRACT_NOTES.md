# Contract notes

How CareLoop implements the Mednova Android contract (version 1) and the team's Backend, where the two left a
choice to the app, and how each acceptance item was checked. Read it with the contract, the GCP architecture
page, and the Backend's OpenAPI spec.

## The Backend

**Now (2026-11-23):** the Backend's `dev` branch has all 17 calls, `POST /v1/me/messages` for the chat, and
`POST /v1/me/watch-chunks` for the watch. The care plan's care team now carries the clinic's name, phone, and
hours (the Backend's `CLINIC_NAME`, `CLINIC_PHONE`, `CLINIC_HOURS`).

**On 2026-10-25** the Backend (branch `dhruv` @ `903c500`) had 5 of the 17 calls, in shapes that differ from
the contract, and it signed patients in with Firebase. Three decisions were made then, and still hold:

| # | Decision | What the app does |
|---|---|---|
| D1 | Patients sign in with **Firebase Anonymous** sign-in and send Firebase ID tokens | `net/PatientAuth` signs in before enroll. The patient makes no account; the code is the only proof. The token store keeps, sealed, which Firebase user enrolled. Each call gets a fresh ID token (they last an hour). A 401 is tried once with a new token (`CareLoopApi.TokenRefresher`). Clean-up deletes the Firebase user. There is no patient token any more. |
| D2 | **The Backend's shapes win** where it and the contract differ | `CareLoopApi` sends and reads the Backend's shapes for the 5 calls below. The other 12 were added to the Backend later and take the bodies the app already sent. Fields the Backend does not read are sent as extras; FastAPI ignores them. |
| D3 | **Option C** stays the target; the server scores first, the phone model comes later | The model lifecycle stays as built. Feature spec 3 (the wrist) is in place, with a demo model; MLModel has no single-wrist model yet. |

| Call | The Backend | How the app adapts |
|---|---|---|
| 1 POST /v1/enroll | `{code}` with the Firebase ID token; answers `{patient_name, conditions, monitoring_days}` | `sync/Enrollment`: sign in, enroll, then fetch the plan (the answer holds none). 409 "already linked" means this sign-in enrolled before: the app goes on with the plan. |
| 2 GET /v1/me/care-plan | Its own shape, no ETag, no versions or dates | `core/plan/BackendPlan` turns it into the plan the app keeps. Versions come from the content, dates from `enrolled_at` and `monitoring_days`, the care team from the first entry of its list, with the clinic's name, phone, and hours. An unchanged plan has the same version, so the sync skips it. |
| 4 POST /v1/me/push-token | `{push_token}` | Sends `push_token` (and `platform`). |
| 6 POST /v1/me/responses | One condition's answers per call: `{condition, answered_at, answers}`, answers `int` or `bool` | One response per call. `condition` is the pack id. |
| 7 POST /v1/me/doses | `{doses: [...]}`, one per `client_id`, the latest kept | Sends taken, skipped, and undone doses (`core/api/Uploads`). A missed dose is only the absence of one, so it stays on the phone (its history) and is not sent. |
| 3, 5, 8 to 17 | Added since; on `dev` now | Before they were there, a 404 dropped the call's items, as for any 4xx. That rule stays for any call a server lacks. |

Errors: the Backend sends FastAPI's `{"detail": "..."}` with no codes. `core/api/ApiError` maps its known
messages to the contract's codes. A 403 "not linked" is `NOT_ENROLLED` (enroll again), a 403 "monitoring has
ended" is `ENROLLMENT_ENDED` (clean-up), and a 422 field list is `VALIDATION_FAILED`.

Pack names: the Backend's packs use their own metric names (`glucose_mg_dl`, `sleep_minutes`, `systolic_bp`,
`weight_kg`). `core/reading/Metric.normalize` maps them; metrics the phone cannot read (model outputs such as
`tremor_minutes`) are left out of `CarePlan.metrics()`. Rules may say `yes` and `no` for true and false
(`fall == yes`), and readings give the facts `systolic_bp` and `diastolic_bp` too.

Checked on 2026-10-25 against the Backend's own code (branch `dhruv`), with only the Firebase token check
replaced, and a local PostgreSQL: a nurse registers a Parkinson's patient and sets a prescription, then the
app's exact bodies for enroll, the care plan, the push token, a Parkinson's check-in, and a taken dose all
succeed, and the error messages the app maps (401, 400, 409, 403, 404, 422) are the ones it sends. The care plan
it answered is the fixture `care_plan_response_live.json`.


## The 17 endpoints

All calls go through `net/CareLoopApi.java`, which adds `Content-Type`, `X-App-Version`, `X-Time-Zone`,
`Authorization: Bearer` (the Firebase ID token), and `If-None-Match`, and turns every error into an
`ApiException` with the status and the contract code. `core/sync/CallOutcome` maps that to the contract's
error table.

| # | Call | Where the app makes it | Backend |
|---|---|---|---|
| 1 | POST /v1/enroll | `sync/Enrollment`, from `ui/onboarding/EnrollViewModel` | yes |
| 2 | GET /v1/me/care-plan | `sync/SyncEngine.fetchCarePlan` | yes, no ETag |
| 3 | PATCH /v1/me/profile | `profile/Profile.save` (only the changed fields) | yes |
| 4 | POST /v1/me/push-token | `sync/SyncEngine.sendPushToken`, queued by `push/PushSetup` | yes |
| 5 | POST /v1/me/readings | outbox type `reading` | yes |
| 6 | POST /v1/me/responses | outbox type `response`, one per call | yes |
| 7 | POST /v1/me/doses | outbox type `dose`: taken, skipped, and undone | yes |
| 8 | GET /v1/me/messages?after= | `SyncEngine.fetchMessagesAndRequests`, up to 5 pages per sync | yes |
| 9 | POST /v1/me/requests | outbox type `request`, one per call | yes |
| 10 | GET /v1/me/requests | `SyncEngine.fetchMessagesAndRequests` | yes |
| 11 | GET /v1/me/labs | `SyncEngine.fetchLabs`, after `lab_added` or when Lab results opens | yes |
| 12 | GET /v1/me/labs/{id}/file | `ui/care/LabPdfFragment` | yes |
| 13 | POST /v1/me/stop-sharing | `ui/you/YouViewModel.stopSharing`, retried once by `sync/StopRetryWorker` | yes |
| 14 | GET /v1/me/models | `model/ModelManager.check`, with ETag | yes |
| 15 | GET /v1/me/models/{id}/file | `ModelManager.download` | yes |
| 16 | POST /v1/me/models/status | `ModelManager.report` | yes |
| 17 | POST /v1/me/predictions | outbox type `prediction` | yes |
| - | POST /v1/me/messages | the chat: the patient writes to the care team (not in the contract) | yes |
| - | POST /v1/me/watch-chunks | the watch upload (not in the contract; see "The watch") | yes |

Every body is a test fixture in `core/src/test/resources/contract/`: the Backend's examples for the 5 calls it
had first, the contract's for the others (see the folder's README). The core tests check that the app builds
the same JSON and reads the examples.

## One sync

`sync/SyncEngine.run` follows the contract's order. WorkManager starts it from four places: the periodic
timer (the care plan's `sync_interval_minutes`, at least 15), a patient action, a push, and opening the app.

1. Read Health Connect for the pack metrics, from 2 days ago (or the window start) to now.
2. Run each pack's model on new readings; queue predictions; nudge.
3. Send the outbox: readings, predictions, responses, doses, requests.
4. Fetch the care plan; on a new prescription or appointments, set the alarms again and tell the patient.
5. Fetch messages and request statuses; notify.
6. Check the model assignment once a day, after `model_available`, or on app open after 24 hours.
7. Fetch labs only after `lab_added` (or from the Lab results screen).

A sync started by a patient action within 60 seconds of a full sync only sends the outbox.

Between syncs, `sync/LocalWorker` runs every 15 minutes (when the plan's interval is longer): steps 1 and 2,
missed doses, and the dose schedule and alarms, rebuilt from the saved plan, with no network. The architecture
page runs the model every 15 minutes, and dose alarms only reach 48 hours ahead, so this keeps both going while
the phone is offline. It shares the sync engine's lock.

Retries: the periodic sync has no network constraint, so steps 1 and 2 work offline. When a call fails with
a network error, 500, or 503, a network-constrained one-time sync is queued with exponential backoff from
30 seconds. A 429 waits for `Retry-After`. A 413 splits the batch in halves.

## Choices the contract left to the app

1. **Re-read, not the changes API.** Each sync re-reads the last 2 days. `client_id` is a name-based UUID of
   the Health Connect record id (or the bucket start for steps and heart rate), so a re-read gives the same
   id. The phone keeps recent readings in `local_readings` and skips ids it already has, so it does not send
   the same 2 days every hour.
2. **Dense buckets settle for 15 minutes.** A steps or heart-rate bucket is read once it ended at least 15
   minutes ago, so a watch that syncs a little late is not cut off. The server keeps the first copy of a
   `client_id`, so a bucket never changes after it is sent. For the model's 60-minute inputs only, the
   scorer also reads the newest buckets live (not saved, not sent), so the window holds the full hour.
3. **`local_readings` is an extra local table.** It holds 8 days of readings (sealed) for the model's inputs,
   the safety rules' recent facts, the data check, and the Today summaries. The contract's eight tables are
   all there as well.
4. **Accepted, rejected, and dropped items leave the outbox.** Rejected items will not get better by retrying,
   as the contract says. A 400, 404, or 422 for a whole call (other than 413) also removes those items, with
   the code logged, because sending them again would fail the same way. Only a 4xx drops: a redirect or any
   other status (a captive portal, a proxy) keeps the outbox for a retry. A batch that fails with a 5xx, 429,
   or no network moves behind the others of its type, and each failure halves its next batch, so one item
   the server keeps failing ends up sent alone and no longer holds back the rest. Nothing is dropped for
   that. Items leave by row, not by `client_id`, so a dose changed while its send is on the way stays queued.
5. **Missed doses.** A dose row is created only for times still ahead when the phone learns the prescription,
   so a dose due before the app knew about it is never reported as missed. Marking a dose Taken after it was
   sent as missed sends the same `client_id` again; the server keeps the latest status. "3 hours after its
   time" counts from the later of the slot and the patient's own reminder time, so a dose is never missed
   before its reminder rings; `scheduled_for` stays the slot. A reminder moved across midnight rings on the
   nearer side of the slot (22:00 moved to 00:15 rings that night). Doses follow the phone's time zone: after
   a change, pending doses take the new zone's time (08:00 stays 08:00 local).
6. **"Your medicines changed".** Row 2 of `care_plan` is the plan whose prescription the patient last saw.
   The screen shows the difference from that one, so two quick changes are shown together.
7. **Requests and check-in responses go one per call.** Endpoint 9 takes a single request object, and the
   Backend's endpoint 6 a single condition's answers, so the outbox sends them one at a time. The "10 requests"
   and "50 answers" batch limits in the rules do not apply.
8. **Profile edits are not queued.** The features table says Profile works offline: no. The screen asks the
   patient to try again when online.
9. **A sign-in the API no longer accepts.** A 401 is first tried once with a new Firebase ID token, since one
   that ran out is not a sign-out. A 401 after that, or a 403 "not linked to a patient" (`NOT_ENROLLED`), deletes
   local data and the Firebase user, and the patient enrolls again; the welcome screen says they were signed
   out. Health Connect access is kept, because the patient did not stop sharing. A reinstall also loses the
   anonymous Firebase user, so the patient needs a new code from the clinic.
10. **Stop sharing that fails.** Local data and the Firebase user are deleted at once. The ID token last used
    is kept under a second Keystore key for one more try when there is a network (it is good for up to an
    hour), then deleted.
11. **Model status reports** that cannot be sent wait in `sync_state` and go first at the next check.
12. **A wrong file size is reported as `SHA_MISMATCH`.** The contract has no size reason code.
13. **Native crashes.** A model that crashes the process inside LiteRT is marked `LOAD_FAILED` on the next
    start (`model/LoadGuard`), and the previous version becomes active again.
14. **Lab PDFs** are drawn in the app and deleted right after they are drawn, not only when the screen closes.
15. **Clean-up holds the sync engine's lock**, so no sync, local run, or model switch writes after the database is
    deleted. Dose actions on an old notification do nothing once the enrollment is gone.
16. **Reminders keep going offline.** The dose schedule and its alarms (48 hours ahead) are rebuilt from the
    saved plan in every local run, not only after a care plan fetch. The check-in and appointment alarms are
    set again there too, since a force-stop clears every alarm without a broadcast.
17. **Reminders in Doze.** The contract asks for `setWindow` with a 15-minute window and no exact-alarm
    permission. Android may hold such an alarm while the phone is idle (in Doze, overnight, untouched) until
    its next maintenance window or until the phone is picked up; the reminder then shows. The app keeps to
    the contract here.
18. **Retry-After holds every call.** After a 429 the time is saved, and until then no trigger (app open, a
    tap, a push, the timer) calls the API; local work still runs.
19. **What a push asked for is kept until done.** A lab_added or model_available push whose sync fails is
    still fetched (and the new lab result notified) by the next sync, whatever starts it.
20. **An enrollment_ended push is checked first.** Pushes can come late, so the app asks the API with its
    own token before deleting anything: ENROLLMENT_ENDED cleans up as before, a plan means monitoring goes on.
21. **Signing out needs a token that is gone for good.** A sync that cannot read the token signs out only
    when none was saved or the vault key is gone, not when the Keystore failed to answer once.
22. **Safety rules see the last check-in.** Its answers are kept sealed for the same 6 hours as readings, so
    a rule such as "blood pressure over 180 and a headache of 7 or more" matches whichever comes second. A
    device reading alerts only for a rule that needs the new readings to match (older facts that match on
    their own were shown when they came), and the same rule alerts again after an hour at the earliest. A
    result for a screen the patient already left comes as the help notification.
23. **Naps.** Only sleep sessions of 3 hours or more count as a night for "Last night" and "Your day".

## Additions beyond version 1

**Today summaries.** "Last night" and "Your day" describe the patient's own data next to their usual (the
median of up to 7 earlier days, shown only with at least 3): time asleep, stages, wake-ups, heart rate while
awake and asleep, and steps so far. They are computed on the phone from readings it already read and send
nothing new. They give no score and no good or bad label, which keeps to "the app does not show the risk
score, or any diagnosis". Before waking up, the card shows the night before, named by its date.

**Latest readings and history.** Today shows the newest blood sugar, blood pressure, and weight the plan asks
for, and "Your readings" lists the last 8 days (the newest 300 of a kind). Values only, as recorded.

**Snooze.** A dose reminder can be pushed back 10 minutes. It has its own alarm kind, so the 15-minute refresh
of the dose alarms keeps it.

**Phone as the watch** (debug and staging builds, never release; You, Phone movement tools). For a test patient, the
phone records its own accelerometer the way the watch app does: the plan's rate and hours (or "record now"), the same
ChunkBuilder, a foreground service of the health type, and chunks saved as the watch's are. The chunks carry nothing
that says they came from the phone, so the Backend scores them as wrist data: strap the phone to the back of the hand
the condition affects more, screen out, top edge toward the fingers. Differences from the watch: the phone's axes are
turned into the model's by `core/watch/AxisRemap` (a rotation, never a mirror); chunks end at a gap over 50 ms; a wall
clock shift over 20 ms ends a chunk; the achieved rate and chunks an hour are logged. The same screen has "Stream 2
hours of COPS data to the server": two real hours of one COPS participant's wrist (`assets/cops_2h.bin`, made by
`tools/make_cops_stream.py`), replayed through ChunkBuilder with the times shifted to end now, for any enrolled
patient whatever the plan. Demo tools' "Demo patients (live)" (`debugtools/DemoReplay`, the manifest's "demo" group)
downloads one of the 6 COPS demo patients from a public folder (`careloopReplayBaseUrl`, files checked by sha256; `ReplayDownloader` is the one class
besides HttpTransport that opens a connection, and sends no sign-in) and plays it on the phone's clock from Start, each
time of day kept as tools/sim does (the recording day worn at that time of day plays today, else the first full day;
the next day tomorrow; the first day again after the last; nothing before Start), its 50 Hz movement fed through the
plan's ChunkBuilder each minute (a gap is not worn, so
nothing is sent and the chunk ends), the diary's doses as taken extra doses matched to the prescription by name, and
its hourly answers as quick check-ins (trigger `random_prompt`, about the diary's hour on the phone's clock, never
checked against the safety rules). One replay at a time, never with the phone as the watch. While it runs,
Today shows a demo card and the watch card counts the replay as the watch; the live feed reads each item's fate from
`SyncEngine.itemListener` (sent, rejected, dropped, retry, kept: codes only, set in debug and staging builds, null in
release).

## Pack fields the app reads

The architecture page shows the pack shape but not every field. The app reads:

- `metrics`: contract metric names, or the Backend's (`sleep` and `sleep_minutes` are read as `sleep_session`,
  `glucose_mg_dl` as `blood_glucose`, `systolic_bp` as `blood_pressure`, `weight_kg` as `weight`). Names the
  phone cannot read, such as model outputs, are left out.
- `questionnaire.ask`: `daily HH:MM`. The care plan's `settings.checkin_time` wins when it is set.
- `questionnaire.questions`: types `choice`, `multi`, `number` (`min`, `max`, `unit`), and `text`, and the
  Backend's `scale_0_3` (None, A little, Some, A lot, sent as 0 to 3) and `yes_no` (sent as true and false).
- `safety_rules`: `id`, `when`, `show` (`call_911`, `call_care_team`, or `info`), and optional `title` and
  `message`. The `when` grammar is in `core/pack/SafetyRuleEvaluator.java`: `and`, `or`, `not`, parentheses,
  comparisons, `contains`, numbers and quoted text, `true` and `false` (also written `yes` and `no`), reading
  facts such as `glucose_mg_dl` and `systolic_mmhg` (or `systolic_bp`), and answers as `answers.<question id>`
  or the bare question id. A missing fact makes a comparison unknown, and an unknown rule never fires.
- `model`: the model family. `score_weights` is for the server; the app ignores it.
- `nudges`: `{"<model output name>": {"title": "...", "body": "..."}}`. This field is the app's assumption;
  the server team should confirm it.

## Feature spec 2

Feature spec 2 belongs to the DEMO-CARE patient (type 2 diabetes and hypertension). That pack stays in the code
for the tests, but it is no longer part of the demo. Feature spec 2 (`core/model/Features.java`):

| Input | Meaning | When it is missing |
|---|---|---|
| `glucose_last` | newest blood sugar in the last 3 hours, mg/dL | no reading: the model is not run |
| `glucose_slope_30m` | least-squares slope over the 30 minutes before it, mg/dL per minute | 0 with fewer than 2 points |
| `steps_60m` | steps in the last 60 minutes | no steps source at all (Health Connect cannot read steps and none were saved): not run; with a source, an hour with no buckets is 0 |
| `hr_avg_60m` | average heart rate in the last 60 minutes, weighted by sample count | no data: not run |
| `minutes_since_meal` | minutes since the newest after-meal blood sugar, at most 720 | 720 |

## The demo server

`net/FakeServer.java` answers in-process, so the app runs with no backend. It is the default API mode
(`careloopApiMode=fake`). It answers as the Backend does: its shapes, its FastAPI `{"detail": ...}` errors,
and its sign-in checks (a token from its stand-in for Firebase Anonymous sign-in; 401 without one, 403 when
not linked or ended, 409 when the sign-in already enrolled).

- Code `DEMO-PARK` (the demo) enrolls a Parkinson's patient with the Backend's pack, unchanged
  (`assets/demo/packs/parkinsons.json`), and Levodopa/Carbidopa four times a day. It can be used again. Codes
  are 8 to 12 characters, as the Backend takes them. (`DEMO-CARE`, the diabetes patient, still enrolls when
  typed; the instrumented tests use it.)
- Like the Backend, a prescription change gives every medicine a new id, and a dose of a medicine that is not
  the patient's is a 422.
- It checks readings the way the contract lists (unknown metric, wrong unit, more than 10 minutes in the
  future, outside the window, out of range) and rejects them with those codes.
- The demo care team answers each request 2 minutes after it arrives (a call back, or a booked appointment
  added to the care plan), with a message and a push.
- It assigns the Parkinson's demo model v1 at enroll (feature spec 3, made-up weights). The demo tools roll
  out v2, roll back, or send a bad file (v3, whose sha256 does not match).
- It counts what it received but does not keep the values. Stop sharing deletes the patient and keeps only a
  hash of the old sign-in, so that sign-in now gets 403 "Monitoring for this account has ended".

To use a real API instead:

```
./gradlew :app:installDebug -PcareloopApiMode=http -PcareloopApiBaseUrl=http://10.0.2.2:8000
```

The Backend checks Firebase ID tokens, so http mode also needs the four `careloopFirebase*` properties of the
same Firebase project the Backend uses, with **Anonymous** sign-in turned on in that project (Firebase console >
Authentication > Sign-in method). Without them, enroll stops with "something went wrong". A local Backend with
`DEV_AUTH` on takes `-PcareloopDevAuth=true` instead.

On a phone over USB, use `http://127.0.0.1:8000` with `adb reverse tcp:8000 tcp:8000`, and all three flags
(`careloopApiMode`, `careloopApiBaseUrl`, `careloopDevAuth`). Only debug builds allow plain HTTP, and only to
those local hosts.

## The watch (2026-10-25)

Decisions D4 to D8 for the Parkinson's watch path:

| # | Decision | What the app does |
|---|---|---|
| D4 | Raw samples, binary | A chunk is `CLA1` + gzip: a little-endian header (start in epoch ms, rate, counts per g, sample count), then int16 x, y, z at 4096 counts per g (8 g range). `core/watch/AccelChunk`. |
| D5 | What the COPS data has, changeable by the plan | 100 Hz, g, 10-minute chunks on wall-clock boundaries, 06:00 to 23:00, the most affected wrist. The care plan's `settings.watch` (`rate_hz`, `chunk_minutes`, `from`, `to`, `wrist`) overrides each one; a value out of range keeps the default. |
| D6 | Wear OS, plus a phone-only test path | The `wear` module; the demo tools make synthetic watch data or record the phone's accelerometer. |
| D7 | The pack's Health Connect metrics: steps, sleep, resting heart rate | The pack stays the Backend's copy. `CarePlan.metrics()` maps `sleep_minutes` to sleep and leaves out `tremor_minutes` and `dyskinesia_minutes` (model outputs); those two say that the plan uses the watch. |
| D8 | Patient self-report as labels: not on 2026-10-25; since 2026-11, a quick movement check-in | "How was your movement?" about the last full hour (Stiff or slow, Good, Extra movement, I was asleep), on Today, after a dose is marked taken, and at a few random prompts a day (`checkin/QuickCheckIns`). |

Wear time has no temperature sensor on a watch app, so a chunk is not worn when over 95% of its seconds are
still (the pipeline's `nonwear_min_still_fraction`). The server can apply the full rule to the raw samples.

The upload (proposed by the app on 2026-10-25; the Backend's `dev` has it now):

```
POST /v1/me/watch-chunks
{"client_id": "watch:<start_ms>:<rate>:<samples>", "start": "...Z", "end": "...Z", "start_ms": 0,
 "rate_hz": 100, "units": "g", "counts_per_g": 4096, "samples": 60000, "wrist": "most_affected",
 "worn_minutes": 10, "format": "CLA1+gzip", "sha256": "<hex of data>", "data": "<base64>"}
-> 201 {"id": "...", "client_id": "..."}
```

One chunk per call, about 250 KB of base64 for 10 minutes. A 404 keeps the chunks (up to 7 days) and stops
watch uploads for that sync; other errors follow the outbox rules. The demo server checks the sha256, the
sample count, and the client id.

Feature spec 3 is MLModel's single-wrist hourly features (`move_mean`, `move_std`, `move_p95`, `still_fraction`,
`tremor_mean`, `tremor_p95`, `tremor_ratio`) over the last 60 minutes, at 100 Hz only.
`core/watch/HourFeatures` ports `compute_hour_features`; `HourFeaturesTest` matches MLModel's output to 1e-9 on
four signals (`tools/make_golden_features.py`).

## Tests

- `core` unit tests (143): every contract example body as a fixture, the Backend's shapes (a live care plan),
  the watch (chunk format, resampling, wear time, settings, recording hours), the wrist features against MLModel, the demo packs (every safety rule parses),
  the safety rule evaluator, answers,
  doses and prescription changes, readings and buckets, the outbox rules, the model checks and decisions,
  the data check, and the Today summaries.
- Instrumented tests on an emulator (52), with the demo server (and one with a local HTTP server, which checks that PATCH works on Android):
  - the API client: the contract headers on every call, 304, reject codes, 413, the 401s, 422, message paging
    with after, lab files (a PDF, or 404 when there is none), repeated
    requests, and the model file's sha256
  - the sync: the outbox survives a failed sync, 503s keep it, the end of monitoring deletes everything, the
    first message notifies when the first fetch had none, a plan that does not parse keeps the old one, a
    dose changed while its send is on the way is sent next, Retry-After holds every call, a push's lab fetch
    survives a failed sync, a late enrollment_ended push is checked with the API, a newer push token stays
    pending, a token read that fails once does not sign out, and nothing is saved after the end
  - safety: a catch-up batch is judged by its newest value, a reading after a check-in is checked with its
    answers, an old answer alone does not alert again, the same rule waits an hour, and tapping the help
    notification opens Help for the rule that matched
  - doses: pending doses follow a new time zone, and pending doses never share a notification id
  - Medicines: a past day lists each dose and what happened to it; onboarding: a double tap does not crash
  - privacy: no name, medicine, phone number, reading value, or message text in the database files
  - check-ins (one response per pack, safety rules most urgent first), missed doses, snooze, and an Espresso
    walk through the start of onboarding, that a refresh keeps an alarm still waiting in its window, and that a
    model which crashed while loading is marked failed and the previous one restored
- App JVM tests (8), among them the real HTTP transport against a local socket server: what it sends, 200 with
  an ETag, 304 and 204 with no body, and an error body with Retry-After.
- `tools/check_contract.py`: static checks for the rules a compiler cannot see.
- CI runs the unit tests, lint, the debug, release, and staging builds, the watch app's lint and builds, and the
  checks on every push and pull request.

## Acceptance checklist

Checked on an Android 16 emulator with the demo server and the demo tools.

| Done means | Result |
|---|---|
| A new patient enrolls with a code and reaches Today in under 2 minutes | Yes: welcome, consent, code, confirm, Health Connect, notifications, Today |
| Health Connect data from the last hour reaches the API within the next sync; Sync now sends it at once | Yes: the demo readings were read and accepted in the same sync |
| Offline, a check-in, a Taken tap, and a request are saved and sent within 15 minutes of the network coming back, with no duplicates | Yes with the "No connection" switch for a dose change, new readings, and a prediction: retries at 30 s and 60 s, then all were sent, and the dose kept one `client_id`. Check-ins and requests use the same outbox path |
| A prescription change shows the new medicines and alarms within 5 minutes with push, or 1 hour without | Yes: notification, "Your medicines changed" with what was added, changed, and stopped, and the alarms reset |
| A safety rule match shows help with no network | Yes: a typed blood sugar of 350 opened "Call your care team" |
| The urgent request form shows the 911 screen first, every time | Yes: the only way to the urgent form is through the 911 screen |
| A lab PDF opens, and its file is gone after the screen closes | Yes: the cache folder was empty while the report was on screen |
| Stop sharing deletes local data and revokes Health Connect; the API returns 401 for the old token | Yes: no database, token, alarms, or jobs left; permissions revoked when the process ended; the demo server lists the token as ended |
| A new model version switches within an hour (5 minutes with push), with no app update, and predictions carry it | Yes: v1 to v2 on `model_available` |
| A wrong sha256 or a failing test case is never used; the phone keeps the old version and reports failed | Yes: the bad file was rejected with `SHA_MISMATCH` and v1 stayed active |
| A rollback returns the phone to the previous version with no download | Yes: v2 back to v1 from the kept file |
| With no network, the model still scores synced and typed readings, and nudges still show | Yes: predictions were made offline and sent later; the nudge appeared |
| No health value in logs, push payloads, or URLs | `tools/check_contract.py` checks the source; logcat during the runs above showed counts and codes only |

Push itself (FCM) needs a Firebase project, so it was checked with the demo server's in-process pushes,
which go through the same `PushHandler`.

The watch path (2026-10-25), on the same emulator with DEMO-PARK:

| Check | Result |
|---|---|
| Synthetic watch data is saved, sealed, sent, and deleted | Yes: 13 chunks, the off-wrist chunk counted 0 worn minutes, all 13 accepted, `files/watch` empty after |
| The phone-only test path | Yes: 11,999 samples at 100 Hz in 2 minutes |
| Today shows the wear time; You lists wrist movement as shared | Yes: "Worn 1 h 50 min today" |
| The Parkinson's demo model passes its checks and runs on the wrist | Yes: sha256 and test cases passed, one prediction from the last hour of watch data, sent |
| A real watch | Not checked: the emulator has no paired watch (the Data Layer call fails cleanly) |
