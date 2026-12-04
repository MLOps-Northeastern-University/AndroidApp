# Simulated patients

`patient_simulator.py` acts as the phone and watch of COPS participants the model never trains on (the 6 demo and the
10 test patients), replaying each one's real recording, doses and diary check-ins against the Backend in real time,
on a loop. It runs as the `patient-sim` service on the VM `patient-sim` (project `cactus-hackathon-488104`, zone
`us-central1-a`, e2-small), against the cloud API. With no patients added it sends nothing.

The recordings come from the public replay bucket (`gs://mednova-demo-replays/v1/`, made by
`tools/make_demo_replays.py`); the VM downloads what it needs once.

## Adding a patient

1. In the care portal, **Register patient** for it: its side (the manifest's `side`), DBS, and the medicines that
   `add` prints (set them first, so the replayed doses match a prescribed medicine). Note the enrollment code.
2. On the VM, add it with a start time (the patient's time zone, America/New_York). Each patient starts on a
   different recording day unless `--start-day` says which:

```
gcloud compute ssh patient-sim --project cactus-hackathon-488104 --zone us-central1-a
sudo -u sim SIM_STATE=/opt/patient-sim/sim_state.json SIM_CACHE=/opt/patient-sim/replay_cache \
  python3 /opt/patient-sim/patient_simulator.py add COPS-4 ABCD-EFGH --start-at "2026-12-05 08:00"
```

The running service picks it up within a minute, and from the start time on sends that patient's watch chunks,
doses and check-ins. `--backfill-minutes N` starts N minutes before the start time, for some history at once.

## Watching it

```
sudo -u sim SIM_STATE=/opt/patient-sim/sim_state.json python3 /opt/patient-sim/patient_simulator.py list
sudo journalctl -u patient-sim -f
```

`remove COPS-4` stops a patient. `sudo systemctl stop patient-sim` stops them all (the state is kept).

## Settings

`/etc/patient-sim.env` (root only): `API_URL`, `FIREBASE_WEB_API_KEY` (the app's Firebase web key: the simulated
phones sign in anonymously, as the app does) and `PATIENT_TZ`. Against a laptop Backend with `DEV_AUTH=true`, run it
with `--dev` and no key.
