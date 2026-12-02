"""Streams the 2 COPS hours (app/src/phone/assets/cops_2h.bin) to the API as watch chunks, from the laptop.

Same calls the app makes: Firebase anonymous sign-in, POST /v1/enroll, then POST /v1/me/watch-chunks per chunk
(CLA1 + gzip, 10-minute chunks on wall-clock boundaries, times shifted so the last sample is now).

    FIREBASE_WEB_API_KEY=... python3 tools/stream_cops_to_server.py https://api-....run.app MNCZ-QYCF [--pause 2]
    python3 tools/stream_cops_to_server.py http://localhost:8000 <CODE> --dev   # a laptop Backend with DEV_AUTH
    FIREBASE_WEB_API_KEY=... ... --no-enroll   # reuse the sign-in's earlier enrollment (409 is also tolerated)
"""
import argparse, base64, gzip, hashlib, json, os, struct, sys, time, urllib.error, urllib.request, uuid
from datetime import datetime, timezone
from pathlib import Path

RATE, CPG, CHUNK_MS = 100, 4096, 10 * 60 * 1000


def call(method, url, body=None, token=None):
    req = urllib.request.Request(url, method=method, data=None if body is None else json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json", **({"Authorization": f"Bearer {token}"} if token else {})})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return r.status, json.loads(r.read() or b"null")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()[:300]


def iso(ms):
    return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("api"); ap.add_argument("code")
    ap.add_argument("--pause", type=float, default=2.0)
    ap.add_argument("--no-enroll", action="store_true")
    ap.add_argument("--dev", action="store_true", help="a laptop Backend with DEV_AUTH=true: sign in as dev-<uuid>, no Firebase")
    a = ap.parse_args()
    api = a.api.rstrip("/")

    if a.dev:
        token = f"dev-{uuid.uuid4()}"; print("signed in (dev)")
    else:
        key = os.environ.get("FIREBASE_WEB_API_KEY") or sys.exit("set FIREBASE_WEB_API_KEY (the Firebase web API key)")
        st, r = call("POST", f"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key={key}", {"returnSecureToken": True})
        if st != 200: sys.exit(f"Firebase sign-in failed: {st} {r}")
        token = r["idToken"]; print("signed in (anonymous)")

    if not a.no_enroll:
        st, r = call("POST", f"{api}/v1/enroll", {"code": a.code}, token)
        print("enroll:", st, r)
        if st not in (200, 201, 409): sys.exit("enroll failed")

    raw = gzip.decompress((Path(__file__).resolve().parent.parent / "app/src/phone/assets/cops_2h.bin").read_bytes())
    n = len(raw) // 6
    start = int(time.time() * 1000) - n * 1000 // RATE
    first = -(-start // 10) * 10   # on the 100 Hz grid
    i, sent = 0, 0
    while i < n:
        t0 = first + i * 10
        boundary = (t0 // CHUNK_MS + 1) * CHUNK_MS
        k = min(n - i, (boundary - t0) // 10)
        body = b"CLA1" + struct.pack("<qhhi", t0, RATE, CPG, k) + raw[i * 6:(i + k) * 6]
        data = gzip.compress(body, 6)
        end = t0 + k * 10
        up = {"client_id": f"watch:{t0}:{RATE}:{k}", "start": iso(t0), "end": iso(end), "start_ms": t0, "rate_hz": RATE,
              "units": "g", "counts_per_g": CPG, "samples": k, "wrist": "most_affected", "worn_minutes": round(k / RATE / 60),
              "format": "CLA1+gzip", "sha256": hashlib.sha256(data).hexdigest(), "data": base64.b64encode(data).decode()}
        st, r = call("POST", f"{api}/v1/me/watch-chunks", up, token)
        print(f"chunk {sent + 1}: {k} samples ({k / RATE / 60:.1f} min) -> {st} {r}")
        if st not in (200, 201): sys.exit("upload failed; stopping")
        sent += 1; i += k
        time.sleep(a.pause)
    print(f"done: {sent} chunks, {n / RATE / 60:.0f} minutes")


main()
