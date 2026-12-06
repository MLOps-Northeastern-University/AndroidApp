# Demo script

A walk through the app with the debug build and the built-in demo server. About 15 minutes. Use an emulator,
or your own phone: Write demo readings puts records in its Health Connect, so remove them afterwards.

The demo server answers like the Backend. Its demo patient is **DEMO-PARK**: Parkinson's, with the Backend's
pack, Levodopa/Carbidopa four times a day, for 30 days. The code can be used again.

## Before you start

```
./gradlew :app:installDebug
```

Turn off the phone's notification "do not disturb", so reminders and nudges show.

### 1. Enroll (feature 1)

1. **Get started**, then read the consent screen. **How CareLoop uses your data** opens the full text.
2. **I agree**, then type a wrong code in the eight boxes. The Backend's answer is 400 "This code is invalid or
   has expired": the boxes turn red and the app shows its own message under them.
3. Type **demo-park** (lower case is fine). The app signs in first (the demo server stands in for Firebase
   Anonymous sign-in), then sends the code with that sign-in, then gets the care plan.
4. The confirm screen shows Dr. Priya Raman, the hospital, the 30 days, and the three metrics the pack needs
   from the phone: steps, sleep, and resting heart rate. The pack's other two metrics (tremor and dyskinesia
   minutes) are model outputs, so the app does not ask for them. They tell the app that the plan uses the watch:
   the screen says which wrist, and the recording hours.
5. **Yes, continue**, then **Allow access**: Health Connect asks only for those three, plus background reading.
6. Allow notifications. Today opens.

### 2. Data for the demo (feature 3)

**You > Demo tools > Write demo readings**: the last 2 days of steps, sleep, and heart rate in Health Connect,
read and sent in the next sync. **Make 2 hours of watch data** adds wrist movement, with a tremor before each
levodopa dose. Without a watch, **Use this phone as the watch** records the phone all day instead.

### 3. Today (feature 2)

At the top, "How was your movement?" asks about the last full hour. Then Day N of 30, the next levodopa dose
with Taken and Skip, the check-in, the next appointment, last night's sleep against your usual, your day's
steps, the data check, your watch, and the newest messages. Today shows no score.

### 4. The watch (feature 13) and the phone model (feature 12)

No watch is needed. **You > Demo tools > Make 2 hours of watch data**: 13 chunks of 100 Hz movement, sealed
and sent in the same sync (Demo tools status: `watch_chunk=13`). Today's **Your watch** card shows about
1 h 50 min worn, because one chunk was off the wrist. **Record the phone's motion for 2 minutes** does the same
with the phone's own accelerometer.

The demo server assigned the demo Parkinson's model v1 at enroll (made-up weights; MLModel has no single-wrist
model yet). **Run the 15-minute check now**: it computes the seven wrist features of the last hour and the model
runs; the prediction goes out at the next sync (`prediction=1`).

- **Roll out model v2**: downloaded, sha256 and test cases checked, switched, and reported.
- **Roll back to model v1**: back to the kept file, with no download.
- **Send a bad model file**: rejected with SHA_MISMATCH; v1 keeps running.

Demo tools status shows each version's state. With a real Wear OS watch paired, install `wear` on it
(`./gradlew :wear:installDebug`), open CareLoop on the watch, and the chunks come from it instead.

### 5. Check-ins and the fall rule (feature 4)

1. The movement check-in on Today: tap **Stiff or slow**, and it asks how much. **Good** or **I was asleep**
   are one tap. The same question comes after a dose is marked taken, and at a few random times a day.
2. **Check in now**: the five questions from the Backend's pack. Two use **None, A little, Some, A lot**
   (sent as 0 to 3), three use **Yes** and **No** (sent as true and false).
3. Answer **Yes** to "Did you fall today?" and **Send answers**: "Call your care team" opens at once, with no
   network needed. This is the Backend's own rule, `fall == yes`.

### 6. Medicines (feature 5)

1. The ring at the top shows today's doses: taken, missed, and not marked yet.
2. Tap **Taken** on a levodopa dose. The movement question comes next. The demo server counts the dose
   (Demo tools status).
3. Tap **Skip** on another. It is sent as skipped; tap it again to change it, and the latest one counts.
4. **Change reminder time** on a medicine: the dose keeps its slot; only the reminder moves.
5. Demo tools > **Change the prescription**: the levodopa doses move an hour earlier and amantadine is added at
   night. The Backend gives every medicine a new id on each change; "Your medicines changed" still shows
   levodopa as changed (matched by name), not as stopped and added again. The alarms follow.

### 7. Care (features 6 to 9)

1. Care starts with the next appointment: **Join video** and **Add to calendar** (no calendar permission is
   used). Under it: **New appointment**, **Call me back**, and **Call the clinic**.
2. **New appointment**: step 1, what it is about; step 2, up to 3 days that suit (optional); step 3, check and
   send. Turn on **It is urgent**: the 911 warning comes first, every time. After two minutes, pull down on
   Care to sync: the demo care team books it, with a message, a push, and a new appointment.
3. **Call me back** asks what it is about, then sends a call-back request. It shows under "Coming up", waiting
   for a call, until the team answers.
4. **Lab results**: vitamin B12 and vitamin D with the care team's notes. **View report** opens the PDF; the
   file is deleted as soon as it is drawn.
5. **Call the clinic** opens the dialer with the clinic's number.

### 8. Messages and profile (features 10 and 11)

Messages is a chat with the care team: write a message and send it. Reviews and updates show in the same
chat, with an unread badge on the tab. **Get help** at the top opens Call 911, Call the clinic, and "Ask my
care team to call me". **You > Edit contact details** changes the phone number (PATCH).

### 9. Offline (acceptance)

Demo tools > **No connection to the server**, then tap Taken, check in, and send a request. Today says items
are waiting. Turn the switch off: they go out on the next retry (30 seconds, then 60), once each.

### 10. The end (feature 11 and acceptance)

**You > Stop sharing**, confirm: everything on the phone is deleted, the sign-in is removed, Health Connect
access is revoked when the app closes, and the old sign-in now gets 403 "Monitoring for this account has ended"
from the demo server, as from the Backend. The watch gets a message to stop and to delete its chunks and its
key. (Demo tools > **End monitoring** shows the care-team side.)

## A live demo patient (real API)

For a demo against the real Backend and care portal with no watch, the phone plays back one of the 6 COPS demo
patients (never used to train the model) in real time, as if the watch were recording now: the wrist movement,
the diary's doses, and its hourly check-ins. The Backend scores it live, and the portal's timeline, doses and
check-ins fill in like a real patient's. Debug and staging builds only.

1. Build with the real API (see the README), for example `./gradlew :app:installDebug -PcareloopApiMode=http
   -PcareloopApiBaseUrl=https://<the Cloud Run URL>`, or the staging build.
2. Open **You > Demo tools**. The first card, **Demo patients (live)**, lists the demo patients as presets: the
   id, a summary, "8 days, 95 MB", and whether it is on the phone. Under each it says what to set in the portal.
3. In the care portal, register a test patient with Parkinson's, **with that side**, and set **those medicines**
   in its prescription, so the doses the phone logs match them. Make the clinic code, and enroll the phone with it.
4. Back in Demo tools, **tap the preset**. It downloads the patient's files when they are not on the phone yet
   (with progress; each file is checked against its sha256, and a stopped download goes on where it was), then
   starts the replay on the phone's clock, each time of day kept, as the server simulator does: a 06:30 dose plays
   at 06:30, a check-in about 2 to 3 PM is about 2 to 3 PM. The recording day whose watch data covers the time you
   tap (or starts within 15 minutes) plays today, the next recording day tomorrow, and after the last day the first
   one again, until you stop it. At night, when no day was worn at that hour, the first full day plays today and the
   replay waits until its data starts ("off the wrist, next data at 6:05 AM"). Nothing from before the tap is sent,
   and the chunks carry the phone's time, so the Backend sees live data.
5. The app is now in demo mode. **Today** starts with a "Live demo" card: the patient, the recording's own clock
   ("Recording day 3 of 8, 6:42 AM"; the time of day is the phone's), and the watch (connected, recording, or off
   the wrist with when its next data comes), with **Live feed** and **Stop**. The watch card says the demo patient is the watch.
6. **Live feed** (from the Today card or Demo tools) shows the transfer as it happens: each chunk (its time span,
   samples and size), each dose logged and each check-in sent, with the server's answer as the sync reports it
   (Waiting, Accepted, Retrying, Rejected), today's counts, the last accepted upload, and what waits in the
   outbox. Event times are the recording's ("Day 1, 4:42:10 PM"). It reads again every few seconds; **Sync now**
   sends at once.

Each minute the movement whose time has come goes through the watch's chunking and each finished chunk is sent; a
diary dose is logged as taken at its time, and a diary hour's answers are sent as the movement check-in about that
hour, a whole clock hour (never with the safety screens).

The phone is one enrolled patient, so one replay plays at a time: tapping another preset during a replay asks
"COPS-41 is playing. Stop it and start COPS-50?". Use this phone as the watch and a replay never run together:
starting one stops the other, and the app says so. The other patients (the manifest's "test" group) run on the
server simulator (`tools/sim`), one patient per enrollment, each on its own time-of-day mapping.

**Delete downloaded data** under a preset removes its files, after asking (when it is the one playing, it stops it
first). **Delete all demo data**, under the presets with the room the demo files take, asks first, stops any replay,
removes every downloaded replay and the live feed, and demo mode ends; it says how many MB it freed. Data already
sent to the Backend stays there. **Advanced** has the replay files URL. They come from
`careloopReplayBaseUrl` (the team's bucket by default; `tools/make_demo_replays.py` makes them; only the
manifest's "demo" group is offered, as the "test" group is replayed by the server's simulator). To test with a
laptop folder: run `python -m http.server 8080` in it, `adb reverse tcp:8080 tcp:8080`, put
`http://127.0.0.1:8080/` in the URL field and tap **Reload the list** (debug builds only; staging needs https).
Turn off **Use this phone as the watch** during a replay, or both send movement.

## Afterwards

If you used **Write demo readings**, remove those records: Demo tools >
**Remove demo readings**, or the Health Connect app > App permissions > CareLoop > Delete data.
