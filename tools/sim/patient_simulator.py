"""Simulated patients for demos: each acts as an enrolled phone and its watch, replaying a COPS participant's real
recording, doses and diary answers against the Backend in real time, on a loop. Runs on a small VM
(tools/sim/README.md).

The recordings are the demo replay files (tools/make_demo_replays.py, published to the public bucket): the 6 demo
and the 10 test patients, none of whom the model trains on. A patient is added with the enrollment code from the
care portal's Register patient, and from then on:

    - watch movement: every finished chunk (the care plan's chunk_minutes, from wall-clock midnight) is sent to
      POST /v1/me/watch-chunks as the watch app sends it (CLA1 + gzip), at the recording's rate (50 Hz). A gap in the
      recording (not worn) sends nothing, as a watch off the wrist does.
    - doses: each dose the diary records is logged as taken (POST /v1/me/doses) at its time of day, against the
      prescribed medicine of the same name (set the portal's prescription to the manifest's medicines first).
    - check-ins: each diary hour with an answer is sent 5 minutes after the hour (POST /v1/me/responses), as the app's
      movement check-in: kinesia, tremor, freezing and fall, mapped to the Parkinson's pack's options.

Nothing is sent for a patient until it's added, which needs its enrollment code (so only after it's registered in the
portal), and not before its start (--start-at, in the patient's time zone; default now): the service can run idle.
Each patient starts on a different recording day (staggered: --start-day, or a different one each), at the real time
of day, so nights are nights. When the recording runs out it starts again from its first day.

Sign-in is Firebase anonymous (FIREBASE_WEB_API_KEY), as the app's, refreshed before the hour's expiry; --dev uses
a laptop Backend's DEV_AUTH tokens. State (who, tokens, how far each got) is in --state, so a restart carries on.

    export API_URL=https://api-....run.app FIREBASE_WEB_API_KEY=...
    python3 patient_simulator.py add COPS-4 ABCD-EFGH --start-at "2026-12-05 08:00"   # code from Register patient
    python3 patient_simulator.py list
    python3 patient_simulator.py run                         # the loop (systemd runs it on the VM)
    python3 patient_simulator.py remove COPS-4

Standard library only.
"""
import argparse
import base64
import gzip
import hashlib
import json
import os
import random
import struct
import sys
import time
import urllib.error
import urllib.request
import uuid
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from zoneinfo import ZoneInfo

REPLAY_URL = os.environ.get("REPLAY_URL", "https://storage.googleapis.com/mednova-demo-replays/v1/")
TZ = ZoneInfo(os.environ.get("PATIENT_TZ", "America/New_York"))   # the Backend's PATIENT_TIMEZONE
TICK_S = 60
DAY_MS = 86_400_000
ANSWERS = {
    "kinesia": {-3: "Severe akinesia (could hardly move)", -2: "Discomforting akinesia (stiff and slow)",
                -1: "Slight akinesia (a little stiff or slow)", 0: "Good",
                1: "Slight dyskinesia (a little extra movement)",
                2: "Discomforting dyskinesia (extra movement that bothered me)",
                3: "Severe dyskinesia (extra movement I couldn't control)"},
    "asleep": "Asleep",
    "tremor": {0: "None", 1: "Slight", 2: "Severe"},
}


def log(*parts):
    print(datetime.now().strftime("%Y-%m-%d %H:%M:%S"), *parts, flush=True)


def iso(ms):
    return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def http(method, url, body=None, token=None, timeout=60):
    data = None if body is None else json.dumps(body).encode()
    headers = {"Content-Type": "application/json", **({"Authorization": f"Bearer {token}"} if token else {})}
    req = urllib.request.Request(url, method=method, data=data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            raw = r.read()
            return r.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode(errors="replace")[:300]
    except (urllib.error.URLError, TimeoutError, OSError) as e:
        return 0, str(e)


# ---- the replay files -------------------------------------------------------------------------------------------

class Replays:
    """The manifest and the day files, downloaded once into cache (checked against the manifest's sha256)."""

    def __init__(self, cache: Path):
        self.cache = cache
        cache.mkdir(parents=True, exist_ok=True)
        self._manifest = None
        self._days = {}

    def manifest(self):
        if self._manifest is None:
            local = self.cache / "manifest.json"
            try:
                with urllib.request.urlopen(REPLAY_URL + "manifest.json", timeout=60) as r:
                    local.write_bytes(r.read())
            except (urllib.error.URLError, OSError) as e:
                if not local.exists():
                    raise SystemExit(f"can't read the replay manifest: {e}")
                log("manifest: using the cached copy:", e)
            self._manifest = {p["id"]: p for p in json.loads(local.read_text(encoding="utf-8"))["patients"]}
        return self._manifest

    def patient(self, pid):
        p = self.manifest().get(pid)
        if p is None:
            raise SystemExit(f"{pid} isn't in the replay manifest ({', '.join(sorted(self.manifest()))})")
        return p

    def day(self, entry):
        """[(start ms after midnight, rate, counts per g, int16 bytes)] of one day file."""
        key = entry["file"]
        if key in self._days:
            return self._days[key]
        local = self.cache / key
        if not (local.exists() and hashlib.sha256(local.read_bytes()).hexdigest() == entry["sha256"]):
            local.parent.mkdir(parents=True, exist_ok=True)
            with urllib.request.urlopen(REPLAY_URL + key, timeout=600) as r:
                blob = r.read()
            if hashlib.sha256(blob).hexdigest() != entry["sha256"]:
                raise IOError(f"{key}: sha256 differs from the manifest")
            local.write_bytes(blob)
        raw = gzip.decompress(local.read_bytes())
        if raw[:4] != b"CRP1":
            raise IOError(f"{key} isn't a CRP1 file")
        rate, cpg, n = struct.unpack_from("<iii", raw, 4)
        pos, segs = 16, []
        for _ in range(n):
            start, count = struct.unpack_from("<ii", raw, pos)
            pos += 8
            segs.append((start, rate, cpg, raw[pos:pos + count * 6]))
            pos += count * 6
        if len(self._days) > 8:                      # a few days in memory at most
            self._days.pop(next(iter(self._days)))
        self._days[key] = segs
        return segs


# ---- one simulated patient --------------------------------------------------------------------------------------

def local_midnight_ms(d: date) -> int:
    return int(datetime(d.year, d.month, d.day, tzinfo=TZ).timestamp() * 1000)


def local_date(ms: int) -> date:
    return datetime.fromtimestamp(ms / 1000, TZ).date()


class Patient:
    def __init__(self, state: dict, replays: Replays, api: str, key: str | None, dev: bool):
        self.s, self.replays, self.api, self.key, self.dev = state, replays, api, key, dev
        self.m = replays.patient(state["id"])
        self.days = sorted(d["day"] for d in self.m["days"])
        self.medicines, self.chunk_minutes = {}, 10

    # The recording day a local date plays: the start day on the date it was added, then the next, looping
    def recording_day(self, d: date) -> int:
        offset = (d - date.fromisoformat(self.s["start_date"])).days + self.s["start_day"]
        return self.days[offset % len(self.days)]

    def day_entry(self, rec_day):
        return next(d for d in self.m["days"] if d["day"] == rec_day)

    # ---- sign-in -----------------------------------------------------------------------------------------------
    def token(self):
        if self.dev:
            self.s.setdefault("token", f"dev-{uuid.uuid4()}")
            return self.s["token"]
        if self.s.get("token") and time.time() < self.s.get("token_expires", 0) - 300:
            return self.s["token"]
        if self.s.get("refresh_token"):
            st, r = http("POST", f"https://securetoken.googleapis.com/v1/token?key={self.key}",
                         {"grant_type": "refresh_token", "refresh_token": self.s["refresh_token"]})
            if st == 200:
                self.s.update(token=r["id_token"], refresh_token=r["refresh_token"],
                              token_expires=time.time() + int(r["expires_in"]))
                return self.s["token"]
            log(self.s["id"], "token refresh failed:", st, r)
        st, r = http("POST", f"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key={self.key}",
                     {"returnSecureToken": True})
        if st != 200:
            raise IOError(f"Firebase anonymous sign-in failed: {st} {r}")
        self.s.update(token=r["idToken"], refresh_token=r["refreshToken"],
                      token_expires=time.time() + int(r["expiresIn"]), enrolled=False)
        return self.s["token"]

    def call(self, method, path, body=None):
        return http(method, self.api + path, body, self.token())

    def enroll(self):
        if self.s.get("enrolled"):
            return True
        st, r = self.call("POST", "/v1/enroll", {"code": self.s["code"]})
        if st in (200, 201) or (st == 409 and "already" in str(r).lower()):
            self.s["enrolled"] = True
            log(self.s["id"], "enrolled")
            return True
        log(self.s["id"], "enroll failed:", st, r)
        return False

    def refresh_plan(self):
        st, plan = self.call("GET", "/v1/me/care-plan")
        if st != 200:
            log(self.s["id"], "care plan:", st, plan)
            return
        self.medicines = {m["name"]: m for m in plan.get("prescriptions", [])}
        watch = ((plan.get("settings") or {}).get("watch") or {})
        self.chunk_minutes = int(watch.get("chunk_minutes") or 10)

    # ---- one tick ----------------------------------------------------------------------------------------------
    def tick(self, now_ms: int):
        if now_ms < self.s.get("start_ms", 0) - 60_000:
            return                                  # not started yet: nothing, not even the enrollment
        if not self.enroll():
            return
        self.refresh_plan()
        self.s.setdefault("fed_ms", now_ms)
        self.s.setdefault("events_ms", now_ms)
        self.send_chunks(now_ms)
        self.send_events(now_ms)

    def send_chunks(self, now_ms):
        step = self.chunk_minutes * 60_000
        while True:
            a = self.s["fed_ms"]
            midnight = local_midnight_ms(local_date(a))
            b = midnight + ((a - midnight) // step + 1) * step     # the next chunk boundary from midnight
            if b > now_ms:
                return
            rec_day = self.recording_day(local_date(a))
            for t0, rate, cpg, body in self.pieces(rec_day, midnight, a, b):
                if not self.upload_chunk(t0, rate, cpg, body):
                    return                                          # tried again next tick
            self.s["fed_ms"] = b

    def pieces(self, rec_day, midnight, a, b):
        """The recording's continuous stretches inside [a, b) (wall ms) of one day:
        (first sample's ms, rate, cpg, bytes)."""
        out = []
        for start, rate, cpg, body in self.replays.day(self.day_entry(rec_day)):
            n = len(body) // 6
            seg_a, seg_b = midnight + start, midnight + start + n * 1000 / rate
            lo, hi = max(a, seg_a), min(b, seg_b)
            if hi <= lo:
                continue
            i = int(-(-(lo - seg_a) * rate // 1000))                # the first sample at or after lo
            j = int(-(-(hi - seg_a) * rate // 1000))
            if j - i >= rate:                                       # at least a second
                out.append((int(seg_a + i * 1000 / rate), rate, cpg, body[i * 6:j * 6]))
        return out

    def upload_chunk(self, t0, rate, cpg, body):
        k = len(body) // 6
        data = gzip.compress(b"CLA1" + struct.pack("<qhhi", t0, rate, cpg, k) + body, 6)
        end = t0 + int(k * 1000 / rate)
        st, r = self.call("POST", "/v1/me/watch-chunks", {
            "client_id": f"sim:{self.s['id']}:{t0}:{k}", "start": iso(t0), "end": iso(end), "start_ms": t0,
            "rate_hz": rate, "units": "g", "counts_per_g": cpg, "samples": k, "wrist": "most_affected",
            "worn_minutes": round(k / rate / 60), "format": "CLA1+gzip", "sha256": hashlib.sha256(data).hexdigest(),
            "data": base64.b64encode(data).decode()})
        if st in (200, 201, 409):
            self.s["chunks"] = self.s.get("chunks", 0) + 1
            self.s["last_upload"] = iso(int(time.time() * 1000))
            return True
        log(self.s["id"], "chunk upload failed:", st, r)
        return False

    def send_events(self, now_ms):
        a = self.s["events_ms"]
        d = local_date(a) - timedelta(days=1)                        # yesterday too: a check-in about 23:00
        while local_midnight_ms(d) <= now_ms:
            rec_day, midnight = self.recording_day(d), local_midnight_ms(d)
            for dose in self.m.get("doses", []):
                if dose["day"] == rec_day and a < midnight + dose["second"] * 1000 <= now_ms:
                    self.send_dose(dose, midnight + dose["second"] * 1000)
            for c in self.m.get("check_ins", []):
                if c["day"] == rec_day and a < midnight + c["second"] * 1000 <= now_ms:
                    hour = midnight + c["hour_second"] * 1000 - (DAY_MS if c["hour_second"] > c["second"] else 0)
                    self.send_check_in(c, midnight + c["second"] * 1000, hour)
            d += timedelta(days=1)
        self.s["events_ms"] = now_ms

    def medicine_for(self, drug):
        if drug in self.medicines:
            return self.medicines[drug]
        words = set(drug.lower().replace("/", " ").split())
        best = max(self.medicines.values(), default=None,
                   key=lambda m: len(words & set(m["name"].lower().replace("/", " ").split())))
        return best if best and words & set(best["name"].lower().replace("/", " ").split()) else None

    def send_dose(self, dose, at_ms):
        medicine = self.medicine_for(dose["drug"])
        if medicine is None:
            log(self.s["id"], f"dose of {dose['drug']} skipped: not prescribed in the portal")
            return
        st, r = self.call("POST", "/v1/me/doses", {"doses": [{
            "medicine_id": medicine["id"], "client_id": f"sim:{self.s['id']}:dose:{at_ms}", "taken_at": iso(at_ms)}]})
        if st in (200, 201):
            self.s["doses"] = self.s.get("doses", 0) + 1
        else:
            log(self.s["id"], "dose failed:", st, r)

    def send_check_in(self, c, at_ms, hour_ms):
        answers = {}
        if c.get("asleep"):
            answers["kinesia"] = ANSWERS["asleep"]
        elif c.get("kinesia_score") is not None:
            answers["kinesia"] = ANSWERS["kinesia"][c["kinesia_score"]]
        if c.get("tremor_score") is not None:
            answers["tremor"] = ANSWERS["tremor"][c["tremor_score"]]
        for q in ("freezing", "fall"):
            if c.get(q) is not None:
                answers[q] = "Yes" if c[q] else "No"
        if not answers:
            return
        st, r = self.call("POST", "/v1/me/responses", {
            "client_id": f"sim:{self.s['id']}:checkin:{hour_ms}", "condition": "parkinsons",
            "answered_at": iso(at_ms),
            "period_start": iso(hour_ms), "trigger": "random_prompt", "answers": answers})
        if st in (200, 201):
            self.s["check_ins"] = self.s.get("check_ins", 0) + 1
        else:
            log(self.s["id"], "check-in failed:", st, r)


# ---- the commands -----------------------------------------------------------------------------------------------

def load(path):
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"patients": {}}


def save(path, state):
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(state, indent=1), encoding="utf-8")
    tmp.replace(path)


def main():
    ap = argparse.ArgumentParser(description="Simulated patients replaying COPS recordings against the Backend")
    ap.add_argument("--state", type=Path, default=Path(os.environ.get("SIM_STATE", "sim_state.json")))
    ap.add_argument("--cache", type=Path, default=Path(os.environ.get("SIM_CACHE", "replay_cache")))
    ap.add_argument("--dev", action="store_true", help="a laptop Backend with DEV_AUTH (no Firebase)")
    sub = ap.add_subparsers(dest="command", required=True)
    add = sub.add_parser("add", help="simulate a patient registered in the portal, from its enrollment code")
    add.add_argument("patient")
    add.add_argument("code")
    add.add_argument("--start-day", type=int, help="the recording day to begin on (default: one no one else has)")
    add.add_argument("--start-at", help='when to begin, "YYYY-MM-DD HH:MM" in the patient time zone (default: now)')
    add.add_argument("--backfill-minutes", type=int, default=0,
                     help="start this many minutes in the past, so the portal has some data at once (max 1440)")
    rm = sub.add_parser("remove", help="stop simulating a patient")
    rm.add_argument("patient")
    sub.add_parser("list", help="who is simulated, and how far each got")
    run = sub.add_parser("run", help="the loop: send everything due, every minute")
    run.add_argument("--once", action="store_true")
    a = ap.parse_args()

    replays = Replays(a.cache)
    state = load(a.state)
    if a.command == "add":
        p = replays.patient(a.patient)
        taken = {s["start_day"] for s in state["patients"].values()}
        n = len(p["days"])
        start_day = a.start_day if a.start_day is not None else next(
            (d for d in random.sample(range(n), n) if d not in taken), random.randrange(n))
        start = datetime.strptime(a.start_at, "%Y-%m-%d %H:%M").replace(tzinfo=TZ) if a.start_at else datetime.now(TZ)
        since = int(start.timestamp() * 1000) - min(a.backfill_minutes, 1440) * 60_000
        entry = {"id": a.patient, "code": a.code, "start_day": start_day, "start_date": start.date().isoformat(),
                 "start_ms": int(start.timestamp() * 1000), "fed_ms": since, "events_ms": since}
        state["patients"][a.patient] = entry
        save(a.state, state)
        print(f"{a.patient} added: starts {start:%a %d %b %H:%M %Z} with recording day {start_day}, then on, looping. "
              "Medicines to prescribe in the portal first:")
        for m in p.get("medicines", []):
            print(f"  {m['name']} {m['dose']} at {', '.join(m['times'])}")
        return
    if a.command == "remove":
        state["patients"].pop(a.patient, None)
        save(a.state, state)
        print(f"{a.patient} removed")
        return
    if a.command == "list":
        for s in state["patients"].values():
            begins = datetime.fromtimestamp(s.get("start_ms", 0) / 1000, TZ).strftime("%a %d %b %H:%M")
            print(f"{s['id']}: starts {begins} from recording day {s['start_day']}; "
                  f"enrolled {s.get('enrolled', False)}; chunks {s.get('chunks', 0)}, doses {s.get('doses', 0)}, "
                  f"check-ins {s.get('check_ins', 0)}; last upload {s.get('last_upload', '-')}")
        return

    api = os.environ.get("API_URL", "").rstrip("/") or sys.exit("set API_URL (the Backend's address)")
    key = None if a.dev else (os.environ.get("FIREBASE_WEB_API_KEY") or sys.exit("set FIREBASE_WEB_API_KEY"))
    log(f"simulating {len(state['patients'])} patient(s) against {api}")
    while True:
        state = load(a.state)                      # an add or remove while running is picked up
        now_ms = int(time.time() * 1000)
        for pid, s in state["patients"].items():
            try:
                Patient(s, replays, api, key, a.dev).tick(now_ms)
            except Exception as e:                 # one patient's trouble never stops the others
                log(pid, "error:", repr(e))
        fresh = load(a.state)                      # keep adds and removes made during the tick
        for pid in list(fresh["patients"]):
            if pid in state["patients"]:
                fresh["patients"][pid] = state["patients"][pid]
        save(a.state, fresh)
        if a.once:
            return
        time.sleep(TICK_S - time.time() % TICK_S)


if __name__ == "__main__":
    main()
