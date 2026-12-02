"""Builds app/src/phone/assets/cops_2h.bin: two real hours of one COPS participant's wrist, for the app's
"Stream 2 hours of COPS data" button (debug and staging builds).

Source: the dataset's own Accelerometry zips (COPS-11, right wrist = the PD dominant side per Demographics.csv).
Output: gzip of int16 little-endian x, y, z per sample, 100 Hz, 4096 counts per g, 720000 samples, no header.

    python3 tools/make_cops_stream.py ~/Downloads/COPS-11/Accelerometry COPS-11 Day1 13 2 right
"""
import gzip, io, sys, zipfile
from pathlib import Path
import numpy as np

src, pid, day, h0, hours, side = sys.argv[1:7]
h0, hours = int(h0), int(hours)
parts = []
for h in range(h0, h0 + hours):
    name = f"{pid}_{day}_{h:02d}h-{(h + 1) % 24:02d}h_{side}Wrist"
    with zipfile.ZipFile(Path(src) / f"{name}.zip") as z:
        raw = z.read(f"{name}.csv").decode()
    rows = [l.split(";") for l in raw.splitlines()[1:]]
    t = np.array([(lambda a: int(a[0]) * 3600 + int(a[1]) * 60 + float(a[2]))(r[0].split(":")) for r in rows])
    xyz = np.array([[float(r[1]), float(r[2]), float(r[3])] for r in rows])
    gaps = np.flatnonzero(np.diff(t) > 0.05)
    print(name, len(t), "samples, gaps >50 ms:", len(gaps), "first", rows[0][0], "|g| mean", np.linalg.norm(xyz, axis=1).mean().round(3))
    parts.append(xyz)
x = np.vstack(parts)
n = hours * 3600 * 100
if len(x) < n:  # pad a short hour by repeating the last sample (none were short here)
    x = np.vstack([x, np.repeat(x[-1:], n - len(x), axis=0)])
x = x[:n]
counts = np.clip(np.round(x * 4096), -32768, 32767).astype("<i2")
out = Path(__file__).resolve().parent.parent / "app/src/phone/assets/cops_2h.bin"
out.parent.mkdir(parents=True, exist_ok=True)
out.write_bytes(gzip.compress(counts.tobytes(), 9))
print(out, out.stat().st_size // 1024, "KB;", n, "samples; move std per axis (g):", x.std(axis=0).round(4))
