# Contract notes

How CareLoop implements the Mednova Android contract (version 1), where the contract left a choice to the
app, and how each acceptance item was checked. Read it with the contract and the GCP architecture page.

## The 17 endpoints

All calls go through `net/CareLoopApi.java`, which adds `Content-Type`, `X-App-Version`, `X-Time-Zone`,
`Authorization: Bearer`, and `If-None-Match`, and turns every error into an `ApiException` with the status
and the contract code. `core/sync/CallOutcome` maps that to the contract's error table.

| # | Call | Where the app makes it |
|---|---|---|
| 1 | POST /v1/enroll | `ui/onboarding/EnrollViewModel` |
| 2 | GET /v1/me/care-plan | `sync/SyncEngine.fetchCarePlan`, with ETag |
| 3 | PATCH /v1/me/profile | `profile/Profile.save` (only the changed fields) |
| 4 | POST /v1/me/push-token | `sync/SyncEngine.sendPushToken`, queued by `push/PushSetup` |
| 5 | POST /v1/me/readings | outbox type `reading` |
| 6 | POST /v1/me/responses | outbox type `response` |
| 7 | POST /v1/me/doses | outbox type `dose` |
| 8 | GET /v1/me/messages?after= | `SyncEngine.fetchMessagesAndRequests`, up to 5 pages per sync |
| 9 | POST /v1/me/requests | outbox type `request`, one per call |
| 10 | GET /v1/me/requests | `SyncEngine.fetchMessagesAndRequests` |
| 11 | GET /v1/me/labs | `SyncEngine.fetchLabs`, after `lab_added` or when Lab results opens |
| 12 | GET /v1/me/labs/{id}/file | `ui/care/LabPdfFragment` |
| 13 | POST /v1/me/stop-sharing | `ui/you/YouViewModel.stopSharing`, retried once by `sync/StopRetryWorker` |
| 14 | GET /v1/me/models | `model/ModelManager.check`, with ETag |
| 15 | GET /v1/me/models/{id}/file | `ModelManager.download` |
| 16 | POST /v1/me/models/status | `ModelManager.report` |
| 17 | POST /v1/me/predictions | outbox type `prediction` |

Every request and response body in the contract is a test fixture in `core/src/test/resources/contract/`,
and the core tests check that the app builds the same JSON and reads the examples.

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
7. **Requests go one per call.** Endpoint 9 takes a single request object, so the outbox sends requests one
   at a time. The "10 requests" batch limit in the rules does not apply to it.
8. **Profile edits are not queued.** The features table says Profile works offline: no. The screen asks the
   patient to try again when online.
9. **401 UNAUTHORIZED.** Local data is deleted and the patient enrolls again; the welcome screen says they were
   signed out. Health Connect access is kept, because the patient did not stop sharing.
10. **Stop sharing that fails.** Local data is deleted at once. The token is kept under a second Keystore key
    for one more try when there is a network, then deleted.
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

**Synthetic week replay** (debug builds). `tools/make_replay.py` writes eight days of synthetic data
(simglucose blood sugar; modelled sleep, heart rate, steps, blood pressure, and weight). By default Demo tools
replays it straight into the app's store and outbox, so the phone's Health Connect is untouched; the model and
the safety rules run on it as usual. Writing it to Health Connect instead is a switch, meant for the emulator,
because Health Connect is shared: other apps with read access can see those records until they are removed.

## Pack fields the app reads

The architecture page shows the pack shape but not every field. The app reads:

- `metrics`: contract metric names; `sleep` is read as `sleep_session`.
- `questionnaire.ask`: `daily HH:MM`. The care plan's `settings.checkin_time` wins when it is set.
- `questionnaire.questions`: types `choice`, `multi`, `number` (`min`, `max`, `unit`), and `text`.
- `safety_rules`: `id`, `when`, `show` (`call_911`, `call_care_team`, or `info`), and optional `title` and
  `message`. The `when` grammar is in `core/pack/SafetyRuleEvaluator.java`: `and`, `or`, `not`, parentheses,
  comparisons, `contains`, numbers and quoted text, reading facts such as `glucose_mg_dl` and
  `systolic_mmhg`, and answers as `answers.<question id>`. A missing fact makes a comparison unknown, and an
  unknown rule never fires.
- `model`: the model family. `score_weights` is for the server; the app ignores it.
- `nudges`: `{"<model output name>": {"title": "...", "body": "..."}}`. This field is the app's assumption;
  the server team should confirm it.

## Feature spec 2

The app supports feature spec 2 only (`core/model/Features.java`):

| Input | Meaning | When it is missing |
|---|---|---|
| `glucose_last` | newest blood sugar in the last 3 hours, mg/dL | no reading: the model is not run |
| `glucose_slope_30m` | least-squares slope over the 30 minutes before it, mg/dL per minute | 0 with fewer than 2 points |
| `steps_60m` | steps in the last 60 minutes | no steps source at all (Health Connect cannot read steps and none were saved): not run; with a source, an hour with no buckets is 0 |
| `hr_avg_60m` | average heart rate in the last 60 minutes, weighted by sample count | no data: not run |
| `minutes_since_meal` | minutes since the newest after-meal blood sugar, at most 720 | 720 |

## The demo server

`net/FakeServer.java` answers the same paths, statuses, headers, and JSON as the contract, in-process, so
the app runs with no backend. It is the default API mode (`careloopApiMode=fake`).

- Code `DEMO-CARE` enrolls a patient with the type 2 diabetes and hypertension packs. The code can be used
  again, for demos.
- It checks readings the way the contract lists (unknown metric, wrong unit, more than 10 minutes in the
  future, outside the window, out of range) and rejects them with those codes.
- A blood sugar above 250 makes it send a nudge message, as the server's own rules would.
- The demo care team answers each request 2 minutes after it arrives (a call back, or a booked appointment
  added to the care plan), with a message and a push.
- It assigns `diabetes-spike-v1` at enroll. The demo tools roll out v2, roll back, or send a bad file.
- It counts what it received but does not keep the values. Stop sharing deletes the patient and keeps only a
  hash of the old token, so that token now gets `401 ENROLLMENT_ENDED`.

To use a real API instead:

```
./gradlew :app:installDebug -PcareloopApiMode=http -PcareloopApiBaseUrl=http://10.0.2.2:8000
```

On a phone over USB, use `http://127.0.0.1:8000` with `adb reverse tcp:8000 tcp:8000`. Only debug builds
allow plain HTTP, and only to those local hosts.

## Tests

- `core` unit tests (86): every contract example body as a fixture, the demo packs (every safety rule parses),
  the safety rule evaluator, answers,
  doses and prescription changes, readings and buckets, the outbox rules, the model checks and decisions,
  the data check, and the Today summaries.
- Instrumented tests on an emulator (44), with the demo server (and one with a local HTTP server, which checks that PATCH works on Android):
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
- App JVM tests (3): the real HTTP transport against a local socket server: what it sends, 200 with an ETag,
  304 and 204 with no body, and an error body with Retry-After.
- `tools/check_contract.py`: static checks for the rules a compiler cannot see.
- CI runs the unit tests, lint, both builds, and the checks on every push and pull request.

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
