"""Builds the demo patients' replay files: what the app's "Replay a demo patient (live)" downloads and plays back
in real time as the watch (debug and staging builds; app/src/phone/.../debugtools/ReplayFormat.java reads them).

The 6 demo patients are the COPS participants the model never trains on (MLModel Data_Pipeline config/pipeline.yaml,
data.exclude): COPS-6, 41, 50, 51, 52 and 59. For each, from its OSF zip (COPS is CC BY 4.0, so these files may be
hosted publicly):

    days/<id>-day<d>.bin   one per diary day: gzip of "CRP1", int32 rate (50 Hz), counts per g (4096), the number of
                           segments, then per segment int32 start (ms after that day's midnight) and sample count,
                           then int16 x, y, z per sample. The wrist is the patient's more affected side
                           (Demographics PD_DominantSide; "both" reads the right). A gap between segments is the
                           watch not worn: a gap over 50 ms in the recording, or an hour the diary marks not worn.
    manifest.json          every patient: a summary, the side, the days (file, bytes, sha256), the doses (day,
                           second of the day, the drug as the care portal names it, mg), the prescription to set in
                           the portal (each drug's usual mg and times) and the check-ins: every diary hour with an
                           answer (kinesia score -3..3 or asleep, tremor 0..2, freezing, fall), answered 5 minutes
                           after the hour it describes.

The diaries and recordings are read with the data pipeline's own code (MLModel/Data_Pipeline), so they mean what
they meant in training: hour "18 hr" is 17:00-18:00, a dose sits at its hour plus dose_offset_minutes. Drug names
become the portal's (the LEDD table's "mednova" names), so the doses the phone logs convert to the same LEDD.

    # Data_Pipeline's environment; downloads each zip once into --raw (about 0.8 GB each)
    python tools/make_demo_replays.py --out build/demo-replays/v1 --raw ../MLModel/Data_Pipeline/data/demo_raw
    # then upload build/demo-replays/v1 as is (tools/publish_demo_replays.sh)
"""
import argparse
import gzip
import hashlib
import io
import json
import struct
import sys
import zipfile
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path

import numpy as np
import pandas as pd

DEMO = ["COPS-6", "COPS-41", "COPS-50", "COPS-51", "COPS-52", "COPS-59"]
# The model's 10 test patients (MLModel patient_split.json): scored once at the end, never trained on either. They
# are replayed by the server's patient simulator (tools/sim/), not offered on the phone ("group": "test").
TEST = ["COPS-4", "COPS-5", "COPS-29", "COPS-38", "COPS-39", "COPS-40", "COPS-53", "COPS-58", "COPS-62", "COPS-63"]
# 50 Hz, half the recording's 100: the phone's ChunkBuilder puts it back on the watch's grid, and the model reads
# 30 Hz windows, so nothing it uses is lost, and a patient's week downloads in half the size.
RATE_HZ, COUNTS_PER_G = 50, 4096
MAX_GAP_S = 0.05                  # a longer gap ends a segment (as the watch's ChunkBuilder does)
ANSWERED_AFTER_S = 5 * 60         # a check-in is answered this long after the hour it describes
# COPS (German labels, EU drug forms) to the care portal's names (Careportal parkinsonsMedicines.ts, or the LEDD
# table's mednova names). Pramipexole in COPS is the base; the portal's is the salt (mg x 1.4286, the same LEDD).
PORTAL_NAMES = {
    "levodopa/benserazid": "Levodopa/benserazide",
    "levodopa/benserazid fa": "Levodopa/benserazide",
    "levodopa/benserazid (fa)": "Levodopa/benserazide",
    "levodopa/benserazid re": "Levodopa/benserazide CR",
    "levodopa/benserazid er": "Levodopa/benserazide CR",
    "levodopa/carbidopa": "Carbidopa/levodopa",
    "levodopa/carbidopa er": "Carbidopa/levodopa CR",
    "levodopa/carbidopa/entacapone": "Carbidopa/levodopa/entacapone",
    "opicapone": "Opicapone",
    "entacapone": "Entacapone",
    "amantadine": "Amantadine",
    "amantadine er": "Amantadine ER",
    "ropinirole": "Ropinirole",
    "ropinirole er": "Ropinirole ER",
    "pramipexole": "Pramipexole",
    "pramipexole re": "Pramipexole ER",
    "pramipexole er": "Pramipexole ER",
    "piribedil": "Piribedil",
    "piribedil er": "Piribedil",
    "rotigotine": "Rotigotine",
    "istradefylline": "Istradefylline",
    "safinamide": "Safinamide",
    "rasagiline": "Rasagiline",
    "selegiline": "Selegiline",
}
SALT_PER_BASE = {"Pramipexole": 1.4286, "Pramipexole ER": 1.4286}


def load_pipeline(data_pipeline):
    sys.path.insert(0, str(data_pipeline))
    from data_pipeline import acquire, diary, ledd, read  # noqa: E402
    from data_pipeline.utils import load_config  # noqa: E402
    return acquire, diary, ledd, read, load_config()


def fetch(pid, raw_dir, acquire, cfg):
    path = raw_dir / f"{pid}.zip"
    if path.exists():
        return path
    files = {f["name"]: f for f in acquire.list_osf_files(cfg)}
    return acquire.download_file(files[f"{pid}.zip"], cfg, dest_dir=raw_dir)


def member(names, wanted):
    """The zip entry whose file name is wanted (anywhere in the zip), or None."""
    for n in names:
        if n.rsplit("/", 1)[-1] == wanted:
            return n
    return None


def hour_samples(outer, names, zip_name, csv_name, read):
    """(seconds after midnight, x, y, z in g) of one hourly recording, or None."""
    entry = member(names, zip_name) if isinstance(zip_name, str) else None
    data = None
    if entry:
        with zipfile.ZipFile(io.BytesIO(outer.read(entry))) as inner:
            csv_entry = member(inner.namelist(), csv_name) or next(
                (n for n in inner.namelist() if n.lower().endswith(".csv")), None)
            data = inner.read(csv_entry) if csv_entry else None
    elif isinstance(csv_name, str) and member(names, csv_name):
        data = outer.read(member(names, csv_name))
    if data is None:
        return None
    df = read.read_hour_csv(data).dropna(subset=["Time", "X", "Y", "Z"])
    if df.empty:
        return None
    df = df.sort_values("Time")
    return df["Time"].to_numpy(float), df[["X", "Y", "Z"]].to_numpy(float)


def segments(t, xyz):
    """Continuous stretches, resampled onto an exact RATE_HZ grid: [(start ms after midnight, int16 counts (n, 3))]."""
    out = []
    breaks = np.flatnonzero(np.diff(t) > MAX_GAP_S) + 1
    for part_t, part_x in zip(np.split(t, breaks), np.split(xyz, breaks)):
        if len(part_t) < RATE_HZ:          # under a second: nothing a window could use
            continue
        grid = np.arange(part_t[0], part_t[-1], 1.0 / RATE_HZ)
        resampled = np.stack([np.interp(grid, part_t, part_x[:, k]) for k in range(3)], axis=1)
        counts = np.clip(np.round(resampled * COUNTS_PER_G), -32768, 32767).astype("<i2")
        out.append((int(round(part_t[0] * 1000)), counts))
    return out


def day_file(segs):
    body = io.BytesIO()
    body.write(b"CRP1")
    body.write(struct.pack("<iii", RATE_HZ, COUNTS_PER_G, len(segs)))
    for start, counts in segs:
        body.write(struct.pack("<ii", start, len(counts)))
        body.write(counts.tobytes())
    return gzip.compress(body.getvalue(), 6)


def portal_name(cops_name, ledd_mod):
    key = ledd_mod.normalise_name(cops_name)
    return PORTAL_NAMES.get(key)


def text(value):
    return "" if value is None or (isinstance(value, float) and np.isnan(value)) else str(value).strip()


def build_patient(pid, raw_zip, demo, modules, out_dir):
    acquire, diary_mod, ledd_mod, read, cfg = modules
    side = str(demo.get("PD_DominantSide", "right")).strip().lower()
    side = side if side in ("left", "right") else "right"
    with zipfile.ZipFile(raw_zip) as outer:
        names = outer.namelist()
        diary_entry = next(n for n in names if n.lower().endswith("symptomdiary.csv"))
        raw = pd.read_csv(io.BytesIO(outer.read(diary_entry)), sep=";")
        hours, _ = diary_mod.parse_diary(raw, cfg)
        extra = raw.assign(day=raw["Day"].map(diary_mod._first_int),
                           hour_start=raw["Time"].map(diary_mod._first_int) - 1)
        extra = extra.drop_duplicates(["day", "hour_start"]).set_index(["day", "hour_start"])

        days, doses, check_ins = [], [], []
        offset_s = cfg["medication"]["dose_offset_minutes"] * 60
        unknown = Counter()
        for day, rows in hours.groupby("day"):
            segs = []
            for _, h in rows.iterrows():
                worn = h["wear_status"] != diary_mod.NOT_WORN
                if worn:
                    got = hour_samples(outer, names, h[f"{side}_zip"], h[f"{side}_csv"], read)
                    if got is not None:
                        segs.extend(segments(*got))
                # Doses: each drug of the hour with its mg, at the hour plus the offset (as training places them)
                if text(h["medication"]):
                    drugs = [d for d in text(h["medication"]).split(";") if d.strip()]
                    mgs = text(h["dosage_mg"]).split(";") if text(h["dosage_mg"]) else []
                    for i, drug in enumerate(drugs):
                        name = portal_name(drug, ledd_mod)
                        if name is None:
                            unknown[drug.strip()] += 1
                            continue
                        mg = pd.to_numeric(mgs[i], errors="coerce") if i < len(mgs) else np.nan
                        mg = float(mg) * SALT_PER_BASE.get(name, 1.0) if not np.isnan(mg) else 0.0
                        doses.append({"day": int(day), "second": int(h["hour_start"]) * 3600 + offset_s,
                                      "drug": name, "mg": round(mg, 3)})
                # Check-ins: an hour with any answer
                more = extra.loc[(day, int(h["hour_start"]))] if (day, int(h["hour_start"])) in extra.index else None
                freezing = fall = None
                if more is not None:
                    f, fl = text(more.get("Freezing")), text(more.get("Fall"))
                    freezing = None if f in ("", "No Data") else not f.lower().startswith("no")
                    fall = None if fl in ("", "No Data") else not fl.lower().startswith("no")
                asleep = h["kinesia_text"] == diary_mod.SLEEP
                kinesia = None if pd.isna(h["kinesia_score"]) else int(h["kinesia_score"])
                tremor = None if pd.isna(h["tremor_score"]) else int(h["tremor_score"])
                if asleep or kinesia is not None or tremor is not None or freezing is not None or fall is not None:
                    start = int(h["hour_start"]) * 3600
                    answered = start + 3600 + ANSWERED_AFTER_S
                    check_ins.append({"day": int(day) + answered // 86400, "second": answered % 86400,
                                      "hour_second": start, "kinesia_score": None if asleep else kinesia,
                                      "asleep": bool(asleep), "tremor_score": tremor,
                                      "freezing": freezing, "fall": fall})
            if not segs:
                continue
            segs.sort(key=lambda s: s[0])
            blob = day_file(segs)
            name = f"days/{pid}-day{int(day)}.bin"
            (out_dir / name).parent.mkdir(parents=True, exist_ok=True)
            (out_dir / name).write_bytes(blob)
            days.append({"day": int(day), "file": name, "bytes": len(blob), "sha256": hashlib.sha256(blob).hexdigest(),
                         "worn_minutes": int(sum(len(c) for _, c in segs) / RATE_HZ / 60)})
            print(f"{pid} day {day}: {len(segs)} segments, {days[-1]['worn_minutes']} min, {len(blob) // 1024} KB",
                  flush=True)
        if unknown:
            print(f"{pid}: drugs without a portal name, left out: {dict(unknown)}", flush=True)

    # The prescription to set in the portal: each drug's usual mg, at the times it was taken on 2+ days
    by_drug = defaultdict(list)
    for d in doses:
        by_drug[d["drug"]].append(d)
    medicines = []
    for name, taken in sorted(by_drug.items()):
        mg = Counter(d["mg"] for d in taken).most_common(1)[0][0]
        times = Counter(f"{d['second'] // 3600:02d}:{d['second'] % 3600 // 60:02d}" for d in taken)
        usual = sorted(t for t, n in times.items() if n >= 2) or sorted(times)
        medicines.append({"name": name, "dose": f"{mg:g} mg", "times": usual[:6]})
    stage = demo.get("PD_HoehnAndYahr")
    stage = f"{stage:g}" if isinstance(stage, float) else stage
    summary = (f"{demo.get('Age')} {str(demo.get('Sex', ''))[:1].upper()} · {demo.get('PD_Subtype')} · "
               f"H&Y {stage} · DBS {demo.get('DBS')} · {side} side · {len(days)} days")
    return {"id": pid, "group": "demo" if pid in DEMO else "test", "summary": summary, "side": side,
            "dbs": str(demo.get("DBS", "")).lower() == "yes",
            "days": days, "doses": sorted(doses, key=lambda d: (d["day"], d["second"])),
            "medicines": medicines, "check_ins": check_ins}


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--raw", type=Path, required=True, help="where the OSF zips are kept (downloaded if missing)")
    ap.add_argument("--data-pipeline", type=Path,
                    default=Path(__file__).resolve().parents[2] / "MLModel" / "Data_Pipeline")
    ap.add_argument("--patients", nargs="+", default=DEMO, help="demo patients, and/or test patients (or 'all')")
    a = ap.parse_args()
    modules = load_pipeline(a.data_pipeline)
    acquire, _, _, read, cfg = modules
    demographics = pd.read_csv(Path(a.data_pipeline) / cfg["paths"]["raw_dir"] / cfg["files"]["demographics_file"],
                               sep=";").set_index("ID")
    a.out.mkdir(parents=True, exist_ok=True)
    a.raw.mkdir(parents=True, exist_ok=True)
    patients = []
    wanted = DEMO + TEST if a.patients == ["all"] else a.patients
    for pid in wanted:
        if pid not in DEMO + TEST:
            sys.exit(f"{pid} isn't a demo or test patient (the only ones the model never trains on): {DEMO + TEST}")
        raw_zip = fetch(pid, a.raw, acquire, cfg)
        patients.append(build_patient(pid, raw_zip, demographics.loc[pid].to_dict(), modules, a.out))
    manifest = {"format": "CRP1", "version": 1, "rate_hz": RATE_HZ, "counts_per_g": COUNTS_PER_G,
                "made_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
                "source": "COPS dataset (OSF 5xvwn, CC BY 4.0): participants the model never trains on (demo: the "
                          "phone's presets; test: the server's simulator)",
                "patients": patients}
    (a.out / "manifest.json").write_text(json.dumps(manifest, indent=1), encoding="utf-8")
    total = sum(d["bytes"] for p in patients for d in p["days"])
    print(f"wrote {a.out / 'manifest.json'}: {len(patients)} patients, {total // 2**20} MB of day files")


if __name__ == "__main__":
    main()
