"""Writes core/src/test/resources/watch/hour_features_golden.json: what MLModel's own feature code returns for
fixed test signals, so HourFeaturesTest can check the app's Java port (core/.../watch/HourFeatures.java) against it.

It imports MLModel's Data_Pipeline/scripts/features.py unchanged from a copy (MLModel's logging setup is replaced
by a plain logger, so nothing is written into that repo) and reads its config/pipeline.yaml. The signals are
formulas, built the same way in HourFeaturesTest.signal, so no samples are stored.

Usage (Docker, no local Python packages needed):
  docker run --rm -v /path/to/MLModel/Data_Pipeline:/mlmodel:ro -v "$PWD":/app python:3.11-slim sh -c \\
    "pip install -q numpy scipy pandas pyarrow pyyaml && python /app/tools/make_golden_features.py /mlmodel"
"""
import json
import os
import shutil
import sys
import tempfile

import numpy as np
import pandas as pd
import yaml
from scipy.signal import butter, sosfilt_zi

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "core", "src", "test", "resources", "watch",
                   "hour_features_golden.json")
NAMES = ["move_mean", "move_std", "move_p95", "still_fraction", "tremor_mean", "tremor_p95", "tremor_ratio"]
CASES = [("hour", 3600), ("ten_minutes", 600), ("still", 600), ("clipped", 120)]


def load_features(pipeline_dir):
    """MLModel's features module from a temporary copy, with its file logger swapped for a plain one."""
    tmp = tempfile.mkdtemp()
    os.makedirs(os.path.join(tmp, "scripts", "utils"))
    shutil.copy(os.path.join(pipeline_dir, "scripts", "features.py"), os.path.join(tmp, "scripts"))
    for p in ["scripts/__init__.py", "scripts/utils/__init__.py"]:
        open(os.path.join(tmp, p), "w").close()
    with open(os.path.join(tmp, "scripts", "utils", "logging_setup.py"), "w") as f:
        f.write("import logging\n\ndef get_logger(name, log_file=None):\n    return logging.getLogger(name)\n")
    sys.path.insert(0, tmp)
    from scripts.features import compute_hour_features
    return compute_hour_features


def signal(kind, seconds):
    """The same formulas as HourFeaturesTest.signal."""
    t = np.arange(seconds * 100) / 100.0
    if kind == "still":
        return 0.001 * np.sin(2 * np.pi * 0.01 * t), 0.002 * np.cos(2 * np.pi * 0.02 * t), 1.0 + 0 * t
    env = 0.5 + 0.5 * np.sin(2 * np.pi * t / 600.0)
    walking = t % 300 < 120
    x = 0.30 * np.sin(2 * np.pi * 0.9 * t) * walking + 0.06 * env * np.sin(2 * np.pi * 5.2 * t) + 0.2 * np.sin(2 * np.pi * t / 97.0)
    y = 0.15 * np.sin(2 * np.pi * 1.7 * t + 0.4) + 0.04 * env * np.sin(2 * np.pi * 5.2 * t + 1.1) + 0.3 * np.cos(2 * np.pi * t / 131.0)
    z = 0.9 + 0.25 * np.sin(2 * np.pi * 1.8 * t) * walking + 0.02 * np.sin(2 * np.pi * 7.5 * t)
    if kind == "clipped":
        x = x + 9.0 * (np.abs(t - 30.0) < 0.5)
    return x, y, z


def main(pipeline_dir):
    compute_hour_features = load_features(pipeline_dir)
    cfg = yaml.safe_load(open(os.path.join(pipeline_dir, "config", "pipeline.yaml")))
    fc = cfg["features"]
    out = {"source": "MLModel Data_Pipeline/scripts/features.py compute_hour_features with config/pipeline.yaml, run "
                     "unchanged on the signals HourFeaturesTest builds (scipy butter and sosfilt_zi below). "
                     "Regenerate with tools/make_golden_features.py.",
           "filters": {}, "cases": []}
    for name, band in [("movement", fc["movement_band_hz"]), ("tremor", fc["tremor_band_hz"])]:
        sos = butter(fc["filter_order"], band, btype="band", fs=fc["sampling_rate_hz"], output="sos")
        ntaps = 2 * len(sos) + 1 - min((sos[:, 2] == 0).sum(), (sos[:, 5] == 0).sum())
        out["filters"][name] = {"sos": sos.tolist(), "zi": sosfilt_zi(sos).tolist(), "padlen": int(3 * ntaps)}
    for kind, seconds in CASES:
        x, y, z = signal(kind, seconds)
        f = compute_hour_features(pd.DataFrame({"Time": np.arange(len(x)) / 100.0, "X": x, "Y": y, "Z": z}), cfg)
        out["cases"].append({"signal": kind, "seconds": seconds,
                             "features": {k: None if np.isnan(f[k]) else float(f[k]) for k in NAMES}})
    with open(OUT, "w") as fh:
        json.dump(out, fh, indent=1)
    print(json.dumps(out["cases"], indent=1))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "../MLModel/Data_Pipeline")
