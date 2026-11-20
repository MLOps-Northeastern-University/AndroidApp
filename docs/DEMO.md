# Demo script

A walk through the app with the debug build and the built-in demo server. About 15 minutes. Use an emulator,
or your own phone: Write demo readings puts records in its Health Connect, so remove them afterwards.

The demo server answers like the Backend (branch `dhruv`) for enroll, the care plan, the push token,
check-ins, and doses, and like the Mednova Android contract for the calls the Backend does not have yet. It
has two demo patients. Each code can be used again.

| Code | Patient | What it shows |
|---|---|---|
| **DEMO-PARK** | Parkinson's: the Backend's pack, Levodopa/Carbidopa four times a day, 30 days | Enroll, the Parkinson's check-in, the fall rule, levodopa reminders, a prescription change |
| **DEMO-CARE** | Type 2 diabetes and hypertension, 60 days | Typed readings, the blood sugar and blood pressure rules, the on-device model |

## Before you start

```
./gradlew :app:installDebug
```

Turn off the phone's notification "do not disturb", so reminders and nudges show.

## Part 1: Parkinson's (DEMO-PARK)

### 1. Enroll (feature 1)

1. **Get started**, then read the consent screen. **How CareLoop uses your data** opens the full text.
2. **I agree**, then type a wrong code. The Backend's answer is 400 "This code is invalid or has expired",
   and the app shows its own message for it.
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

Day N of 30, the four levodopa doses (08:00, 12:00, 16:00, 20:00) with Taken and Skip, the check-in, the next
appointment, last night's sleep against your usual, your day's steps, the newest messages, and the data check.
There is no **Add a reading**: the Parkinson's pack asks for nothing to type in.

### 3a. The watch (feature 14) and the phone model (feature 13)

No watch is needed. **You > Demo tools > Make 2 hours of watch data**: 13 chunks of 100 Hz movement, sealed
and sent in the same sync (Demo tools status: `watch_chunk=13`). Today's **Your watch** card shows about
1 h 50 min worn, because one chunk was off the wrist. **Record the phone's motion for 2 minutes** does the same
with the phone's own accelerometer.

The demo server assigned the demo Parkinson's model at enroll (made-up weights; MLModel has no single-wrist
model yet). **Run the 15-minute check now**: it computes the seven wrist features of the last hour and the model
runs; the prediction goes out at the next sync (`prediction=1`). **Roll out model v2**, **Roll back**, and
**Send a bad model file** work on it as in Part 2. With a real Wear OS watch paired, install `wear` on it
(`./gradlew :wear:installDebug`), open CareLoop on the watch, and the chunks come from it instead.

### 4. Check-in and the fall rule (feature 4)

1. **Check in now**: the five questions from the Backend's pack. Two use **None, A little, Some, A lot**
   (sent as 0 to 3), three use **Yes** and **No** (sent as true and false).
2. Answer **Yes** to "Did you fall today?" and **Send answers**: "Call your care team" opens at once, with no
   network needed. This is the Backend's own rule, `fall == yes`.

### 5. Medicines (feature 6)

1. Tap **Taken** on a levodopa dose. The demo server counts it (Demo tools status).
2. Tap **Skip** on another. The dose shows as skipped on the phone. It is not sent: the Backend stores taken
   doses only, and a skip sent with a time would count as taken.
3. **Change reminder time** on a medicine: the dose keeps its slot; only the reminder moves.
4. Demo tools > **Change the prescription**: the levodopa doses move an hour earlier and amantadine is added at
   night. The Backend gives every medicine a new id on each change; "Your medicines changed" still shows
   levodopa as changed (matched by name), not as stopped and added again. The alarms follow.

### 6. Care (features 7 to 10)

1. Appointments: **Join video** and **Add to calendar** (no calendar permission is used).
2. **Ask your care team > An urgent appointment**: the 911 screen comes first, every time. Continue, write a
   reason, send. After two minutes, pull down on Care to sync: the demo care team books it, with a message, a
   push, and a new appointment.
3. **See lab results**: vitamin B12 and vitamin D with the care team's notes. **View report** opens the PDF;
   the file is deleted as soon as it is drawn.
4. **Call the clinic** opens the dialer. With the real Backend the care team is still empty: the app then says
   to call the number on the discharge sheet, and shows no Call button.

### 7. Messages and profile (features 11 and 12)

Messages shows reviews and updates, with an unread badge. **You > Edit contact details** changes the phone
with PATCH (a call the Backend does not have yet).

### 8. Offline (acceptance)

Demo tools > **No connection to the server**, then tap Taken, check in, and send a request. Today says items
are waiting. Turn the switch off: they go out on the next retry (30 seconds, then 60), once each.

### 9. The end (feature 12 and acceptance)

**You > Stop sharing**, confirm: everything on the phone is deleted, the sign-in is removed, Health Connect
access is revoked when the app closes, and the old sign-in now gets 403 "Monitoring for this account has ended"
from the demo server, as from the Backend. The watch gets a message to stop and to delete its chunks and its
key. (Demo tools > **End monitoring** shows the care-team side.)

## Part 2: diabetes, blood pressure, and the on-device model (DEMO-CARE)

Enroll again with **demo-care**. The confirm screen shows six metrics.

1. **Write demo readings**: the last 2 days of blood sugar, blood pressure, weight, heart rate, steps, and
   sleep in Health Connect. (The enroll screen offers only DEMO-PARK; type demo-care.)
2. **Add a reading** > blood sugar **350**: "Call your care team" opens at once. Try blood pressure **186/104**
   and a check-in with a headache of **8**: the call-911 screen wins.
3. The on-device model (feature 13). The demo server assigns model v1 at enroll. Type a blood sugar after a
   meal: the model runs on the phone (Demo tools status counts the prediction), and when its output is over
   the threshold it nudges ("Your sugar may rise soon").
4. Demo tools > **Roll out model v2**: downloaded, sha256 and test cases checked, switched, reported.
   **Roll back to model v1**: back to the kept file, with no download. **Send a bad model file**: rejected with
   SHA_MISMATCH; v1 keeps running. Demo tools status shows each version's state.

There is no Parkinson's model yet, so these three switches do nothing for DEMO-PARK.

## Afterwards

If you used **Write demo readings**, remove those records: Demo tools >
**Remove demo readings**, or the Health Connect app > App permissions > CareLoop > Delete data.
