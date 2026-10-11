# Demo script

A walk through every feature of the Mednova Android contract with the debug build and the built-in demo
server. About 15 minutes. Use an emulator, or your own phone with the replay left in its default mode (it
then never writes to Health Connect).

## Before you start

```
./gradlew :app:installDebug
```

Turn off the phone's notification "do not disturb", so reminders and nudges show.

## 1. Enroll (feature 1)

1. **Get started**, then read the consent screen. **How CareLoop uses your data** opens the full text.
2. **I agree**, then type a wrong code: the contract's single message appears ("Check the code on your
   discharge paper, or call the clinic").
3. Type **demo-care** (lower case is fine). The confirm screen shows Dr. Priya Raman, the hospital, the dates,
   and the six metrics the two packs need.
4. **Yes, continue**, then **Allow access**: Health Connect asks only for those six, plus background reading.
5. Allow notifications. Today opens.

## 2. Data for the demo (feature 3)

**You > Demo tools > Replay the synthetic week.** About 1,500 readings from the monitoring window go into the
app: simglucose blood sugar, sleep, heart rate, steps, blood pressure, and weight. They are sent in the same
sync; the status at the top of Demo tools shows the counts. The demo server answers the after-dinner high with
a message.

## 3. Today (feature 2)

Day N of 60, today's medicines with Taken and Skip, the check-in, the next appointment, the latest readings,
last night's sleep against your usual, your day's heart rate and steps, the newest messages, and the data
check. Pull down or tap **Sync now**.

## 4. Check-in and safety rules (features 4 and 5)

1. **Check in now**: the questions from both packs, without duplicates. Answer and **Send answers**.
2. **Add a reading** > blood sugar **350**: "Call your care team" opens at once, with no network needed.
   Try blood pressure **186/104** and a check-in with a headache of **8**: the call-911 screen wins.

## 5. Medicines (feature 6)

1. Tap **Taken** on a dose. The demo server counts it (Demo tools status).
2. **Change reminder time** on a medicine: the dose keeps its slot; only the reminder moves.
3. Demo tools > **Change the prescription**: a notification and "Your medicines changed" show what was added,
   changed, and stopped, and the alarms follow.

## 6. Care (features 7 to 10)

1. Appointments: **Join video** and **Add to calendar** (no calendar permission is used).
2. **Ask your care team > An urgent appointment**: the 911 screen comes first, every time. Continue, write a
   reason, send. After two minutes, pull down on Care to sync: the demo care team books it, with a message, a
   push, and a new appointment.
3. **See lab results**: HbA1c with the care team's flag and note. **View report** opens the PDF; the file is
   deleted as soon as it is drawn.
4. **Call the clinic** opens the dialer.

## 7. Messages and profile (features 11 and 12)

Messages shows reviews, nudges, and updates, with an unread badge. **You > Edit contact details** changes the
phone with PATCH.

## 8. The on-device model (feature 13)

1. The demo server assigns model v1 at enroll. Type a blood sugar after a meal: the model runs on the phone
   (Demo tools status counts the prediction), and when its output is over the threshold it nudges ("Your sugar
   may rise soon"). A higher, rising value is more likely to cross it.
2. Demo tools > **Roll out model v2**: downloaded, sha256 and test cases checked, switched, reported.
3. **Roll back to model v1**: back to the kept file, with no download.
4. **Send a bad model file**: rejected with SHA_MISMATCH; v1 keeps running.
5. Demo tools status shows each version's state.

## 9. Offline (acceptance)

Demo tools > **No connection to the server**, then tap Taken, check in, and send a request. Today says items
are waiting. Turn the switch off: they go out on the next retry (30 seconds, then 60), once each.

## 10. The end (feature 12 and acceptance)

**You > Stop sharing**, confirm: everything on the phone is deleted, Health Connect access is revoked when the
app closes, and the old token now gets 401 ENROLLMENT_ENDED from the server. (Demo tools > **End monitoring**
shows the care-team side of the same thing.)

## Afterwards

If you used **Write demo readings** or the replay's Health Connect switch, remove those records: Demo tools >
**Remove demo readings**, or the Health Connect app > App permissions > CareLoop > Delete data.
