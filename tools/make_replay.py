"""Writes a synthetic week for the Demo tools replay: app/src/debug/assets/replay/week.csv.

Everything is synthetic. Blood sugar comes from simglucose (the UVA/Padova 2008 simulator, adult#001), which
models type 1 diabetes; the demo pack is type 2, so treat it as realistic-looking demo data, not clinical data.
Sleep, heart rate, steps, blood pressure, and weight come from the small models below.

The week has a few things worth seeing in the app:
  day 3 night: a bad night (late, short, broken sleep); the next day's heart rate runs higher
  day 4 dinner: a big meal with a missed insulin dose, so blood sugar runs high
  day 5 dinner: too much insulin, so blood sugar goes low overnight
  day 6 evening: a raised blood pressure reading (not in the crisis range)

Usage:
  pip install simglucose "setuptools<81" numpy
  python tools/make_replay.py [--seed 7]

simglucose's package start-up imports an old gym release that does not load on current Python, and the
simulator does not use it, so a stand-in module is put in its place before the import.

CSV columns: kind,t,duration,value,value2,tag
  t is minutes since 00:00 on day 0 in local time; the app maps day 7 to today and drops rows after now.
  glucose: value mg/dL, tag before_meal / after_meal / empty
  hr: one sample, value bpm
  steps: value count over duration minutes
  sleep: one stage segment, value is the Health Connect stage (1 awake, 4 light, 5 deep, 6 REM), tag is the night
  bp: value systolic, value2 diastolic (mmHg)
  weight: value kg
"""
import argparse
import os
import random
import sys
import tempfile
import types
from datetime import datetime, timedelta

DAYS = 8   # day 0 .. day 7, where day 7 is "today"
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "debug", "assets", "replay", "week.csv")

AWAKE, LIGHT, DEEP, REM = 1, 4, 5, 6
BAD_NIGHT = 3        # the night that ends on the morning of day 3
MISSED_BOLUS = 4     # dinner on day 4
OVER_BOLUS = 5       # dinner on day 5
HIGH_BP_DAY = 6
BASAL_SCALE, BOLUS_SCALE, OVER_BOLUS_FACTOR = 0.9, 0.85, 1.8


def stub_gym():
    gym = types.ModuleType("gym")
    envs = types.ModuleType("gym.envs")
    reg = types.ModuleType("gym.envs.registration")
    reg.register = lambda *a, **k: None
    gym.envs, envs.registration = envs, reg
    sys.modules.update({"gym": gym, "gym.envs": envs, "gym.envs.registration": reg})


def meals_for(rng):
    """(day, minute of day, grams of carbohydrate) for every meal in the week."""
    out = []
    for d in range(DAYS):
        out.append((d, rng.randint(450, 495), rng.randint(30, 55)))      # breakfast 07:30 to 08:15
        out.append((d, rng.randint(735, 810), rng.randint(50, 80)))      # lunch 12:15 to 13:30
        if rng.random() < 0.5:
            out.append((d, rng.randint(915, 960), rng.randint(15, 25)))  # snack around 15:30
        grams = 120 if d == MISSED_BOLUS else rng.randint(60, 95)
        out.append((d, rng.randint(1125, 1185), grams))                  # dinner 18:45 to 19:45
    return out


def simulate_glucose(meals, seed):
    stub_gym()
    from simglucose.actuator.pump import InsulinPump
    from simglucose.controller.base import Action
    from simglucose.controller.basal_bolus_ctrller import BBController
    from simglucose.patient.t1dpatient import T1DPatient
    from simglucose.sensor.cgm import CGMSensor
    from simglucose.simulation.env import T1DSimEnv
    from simglucose.simulation.scenario import CustomScenario
    from simglucose.simulation.sim_engine import SimObj, sim

    start = datetime(2026, 1, 1)
    scenario = CustomScenario(start_time=start, scenario=[(d * 24 + m / 60.0, g) for d, m, g in meals])

    class Patient(BBController):
        """Basal-bolus, except one missed dose (day 4 dinner) and one dose that is too big (day 5 dinner)."""

        def policy(self, observation, reward, done, **info):
            action = super().policy(observation, reward, done, **info)
            # The default doses run this virtual patient a little low overnight; ease them off.
            basal, bolus = action.basal * BASAL_SCALE, action.bolus * BOLUS_SCALE
            t = info.get("time")
            if info.get("meal", 0) > 0 and t is not None:
                day = (t - start).days
                if day == MISSED_BOLUS and t.hour >= 18:
                    bolus = 0
                elif day == OVER_BOLUS and t.hour >= 18:
                    bolus *= OVER_BOLUS_FACTOR
            return Action(basal=basal, bolus=bolus)

    env = T1DSimEnv(T1DPatient.withName("adult#001"), CGMSensor.withName("Dexcom", seed=seed),
                    InsulinPump.withName("Insulet"), scenario)
    with tempfile.TemporaryDirectory() as tmp:   # simglucose saves its own copy of the results there
        df = sim(SimObj(env, Patient(), timedelta(days=DAYS), animate=False, path=tmp))
    cgm = df["CGM"].resample("5min").first().dropna()
    return [(int((ts - start).total_seconds() // 60), round(float(v))) for ts, v in cgm.items()]


def glucose_rows(samples, meals):
    starts = sorted(d * 1440 + m for d, m, _ in meals)
    rows = []
    for t, mg in samples:
        tag = ""
        for s in starts:
            if s <= t < s + 5:
                tag = "after_meal"
            elif s - 20 <= t < s - 15:
                tag = "before_meal"
        rows.append(("glucose", t, 0, max(40, min(400, mg)), "", tag))
    return rows


def sleep_nights(rng):
    """Stage segments for each night: (night, start minute, minutes, stage). Night n ends on the morning of day n."""
    segs = []
    for n in range(DAYS):
        bad = n == BAD_NIGHT
        if n == 0:
            t = rng.randint(0, 20)   # the week starts at midnight, already in bed
        else:
            t = (n - 1) * 1440 + (rng.randint(1500, 1530) if bad else rng.randint(1365, 1425))   # bedtime
        end = t + (rng.randint(290, 320) if bad else rng.randint(410, 470))
        segs.append((n, t, rng.randint(8, 20), AWAKE))
        t += segs[-1][2]
        cycle = 0
        while t < end - 30:
            deep = max(0, [45, 32, 18, 6, 0, 0][min(cycle, 5)] - (15 if bad else 0) + rng.randint(-5, 5))
            rem = [10, 18, 24, 30, 34, 34][min(cycle, 5)] + rng.randint(-4, 4)
            light = rng.randint(30, 45)
            for minutes, stage in ((light // 2, LIGHT), (deep, DEEP), (light - light // 2, LIGHT), (rem, REM)):
                minutes = min(minutes, end - t)
                if minutes > 0:
                    segs.append((n, t, minutes, stage))
                    t += minutes
            wake = 0.85 if bad else 0.35
            if t < end - 30 and rng.random() < wake:
                segs.append((n, t, rng.randint(2, 6), AWAKE))
                t += segs[-1][2]
            cycle += 1
        if end - t > 0:
            segs.append((n, t, end - t, LIGHT))
        segs.append((n, end, rng.randint(3, 8), AWAKE))
    return segs


def asleep_at(segs, t):
    for _, s, minutes, stage in segs:
        if s <= t < s + minutes:
            return stage
    return None


def steps_rows(rng, segs):
    rows = []
    for d in range(DAYS):
        tired = d == BAD_NIGHT
        evening_walk = rng.random() < (0.3 if tired else 0.6)
        for q in range(96):
            t = d * 1440 + q * 15
            if asleep_at(segs, t + 7) is not None:
                continue
            minute = q * 15
            if minute < 390 or minute >= 1380:
                count = 0
            elif 495 <= minute < 525 or (evening_walk and 1230 <= minute < 1260):
                count = rng.randint(1100, 1500)                     # walks
            elif 720 <= minute < 735 and not tired:
                count = rng.randint(600, 900)
            else:
                count = rng.randint(20, 160)
            if tired:
                count = int(count * 0.7)
            if count > 0:
                rows.append(("steps", t, 15, count, "", ""))
    return rows


def hr_rows(rng, segs, steps):
    by_slot = {t: c for _, t, _, c, _, _ in steps}
    rows = []
    for d in range(DAYS):
        resting = 62 + (5 if d == BAD_NIGHT else 0) + rng.randint(-1, 1)
        for k in range(288):
            t = d * 1440 + k * 5
            stage = asleep_at(segs, t)
            if stage == DEEP:
                bpm = resting - 8
            elif stage == LIGHT:
                bpm = resting - 4
            elif stage == REM:
                bpm = resting + 1
            elif stage == AWAKE:
                bpm = resting + 4
            else:
                activity = by_slot.get(t - t % 15, 0)
                bpm = resting + 9 + activity * 0.025
            rows.append(("hr", t, 0, int(round(bpm + rng.gauss(0, 2))), "", ""))
    return rows


def bp_and_weight(rng):
    rows = []
    kg = 86.6
    for d in range(DAYS):
        kg -= 0.08
        rows.append(("weight", d * 1440 + 430, 0, round(kg + rng.gauss(0, 0.15), 1), "", ""))
        rows.append(("bp", d * 1440 + 440, 0, 132 + rng.randint(-5, 5), 84 + rng.randint(-4, 4), ""))
        if d == HIGH_BP_DAY:
            rows.append(("bp", d * 1440 + 1260, 0, 158, 98, ""))
        else:
            rows.append(("bp", d * 1440 + 1260, 0, 128 + rng.randint(-5, 5), 82 + rng.randint(-4, 4), ""))
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--seed", type=int, default=7)
    args = ap.parse_args()
    rng = random.Random(args.seed)
    meals = meals_for(rng)
    segs = sleep_nights(rng)
    steps = steps_rows(rng, segs)
    rows = glucose_rows(simulate_glucose(meals, args.seed), meals) + steps + hr_rows(rng, segs, steps) + bp_and_weight(rng)
    rows += [("sleep", t, minutes, stage, "", str(n)) for n, t, minutes, stage in segs]
    rows.sort(key=lambda r: (r[1], r[0]))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        f.write("# CareLoop synthetic week, made by tools/make_replay.py --seed %d. Synthetic data only.\n" % args.seed)
        f.write("# Blood sugar: simglucose adult#001 (UVA/Padova 2008, type 1). Other metrics: simple models.\n")
        f.write("kind,t,duration,value,value2,tag\n")
        for r in rows:
            f.write(",".join(str(x) for x in r) + "\n")
    counts = {}
    for r in rows:
        counts[r[0]] = counts.get(r[0], 0) + 1
    g = [r[3] for r in rows if r[0] == "glucose"]
    print(os.path.relpath(OUT), len(rows), "rows", counts)
    print("glucose min %d, max %d, readings below 70: %d, above 250: %d" % (
        min(g), max(g), sum(1 for x in g if x < 70), sum(1 for x in g if x > 250)))


if __name__ == "__main__":
    main()
