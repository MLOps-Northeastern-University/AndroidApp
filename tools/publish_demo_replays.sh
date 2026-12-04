#!/usr/bin/env bash
# Uploads the demo replay files (tools/make_demo_replays.py's --out folder) to the public bucket the app reads:
# gs://mednova-demo-replays (project cactus-hackathon-488104, public read, made by hand with gcloud). The day files
# go first and the manifest last, so a phone never reads a manifest naming files that aren't there yet.
#
#   tools/publish_demo_replays.sh build/demo-replays/v1            # to gs://mednova-demo-replays/v1/
#   BUCKET=other-bucket tools/publish_demo_replays.sh build/demo-replays/v1
set -euo pipefail

SRC="${1:?usage: $0 <folder with manifest.json and days/>}"
BUCKET="${BUCKET:-mednova-demo-replays}"
DEST="gs://$BUCKET/$(basename "$SRC")"

[ -f "$SRC/manifest.json" ] || { echo "no manifest.json in $SRC" >&2; exit 1; }
gcloud storage cp --recursive "$SRC/days" "$DEST/"
# Short cache for the manifest, so a rebuilt one reaches phones soon; day files never change under a name.
gcloud storage cp --cache-control="public, max-age=300" "$SRC/manifest.json" "$DEST/manifest.json"
echo "Published to https://storage.googleapis.com/$BUCKET/$(basename "$SRC")/manifest.json"
