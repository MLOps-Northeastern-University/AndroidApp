"""Static checks for rules in the Mednova Android contract that a compiler cannot see.

Usage:  python3 tools/check_contract.py      (exit code 1 when a check fails)

These are greps over the source, so they catch slips, not every possible mistake. The runtime checks
(logcat during a full sync, the acceptance list) are in docs/CONTRACT_NOTES.md.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
APP = ROOT / "app" / "src"
WEAR = ROOT / "wear" / "src"
JAVA = (sorted(p for p in (ROOT / "app" / "src").rglob("*.java")) + sorted((ROOT / "core" / "src" / "main").rglob("*.java"))
        + sorted(WEAR.rglob("*.java")))
MAIN_MANIFEST = (APP / "main" / "AndroidManifest.xml").read_text()
WEAR_MANIFEST = (WEAR / "main" / "AndroidManifest.xml").read_text()
failures = []


def check(name, ok, detail=""):
    print(("PASS  " if ok else "FAIL  ") + name + ("" if ok or not detail else "\n      " + detail))
    if not ok:
        failures.append(name)


def text(p):
    return p.read_text(encoding="utf-8")


# 1. Only HttpTransport opens network connections; the app talks only to our API (and Firebase). The one other is
#    the debug and staging tools' ReplayDownloader (src/phone, never in release), which reads the public demo replay
#    files with no sign-in.
REPLAY = APP / "phone" / "java" / "com" / "careloop" / "patient" / "debugtools" / "ReplayDownloader.java"
openers = [p.name for p in JAVA if p != REPLAY and re.search(r"openConnection\(|new Socket\(|OkHttp|HttpClient", text(p))]
check("only net/HttpTransport opens a connection", openers == ["HttpTransport.java"], str(openers))

# 2. Every API path is /v1/enroll or under /v1/me, with no patient id in the path.
paths = set()
for p in JAVA:
    paths.update(re.findall(r'"(/v1/[^"]*)"', text(p)))
bad = sorted(x for x in paths if not (x == "/v1/enroll" or x.startswith("/v1/me/") or x == "/v1/me"))
check("API paths are /v1/enroll or /v1/me/...", not bad, str(bad))

# 3. Logs hold counts and codes, never values: no Log call prints a reading, a dose, an answer, or a body.
#    String literals are ignored, and so are .size() and .length() (counts). A line that logs a contract
#    code held in a risky-looking variable says so with a "log-ok" comment.
risky = re.compile(r"\b(value|mgDl|kg|systolic|diastolic|answers|reason|body|toJson|facts|output|inputs|token|phone|email|name)"
                   r"\b(?!\s*\.\s*(size|length)\(\))")
hits = []
for p in JAVA:
    for i, line in enumerate(text(p).splitlines(), 1):
        if not re.search(r"Log\.[diwev]\(", line) or "log-ok" in line:
            continue
        code = re.sub(r'"(\\.|[^"\\])*"', '""', line)
        if risky.search(code) and "getSimpleName" not in code:
            hits.append(f"{p.name}:{i}: {line.strip()}")
check("no health values or personal details in log calls", not hits, "\n      ".join(hits))

# 4. Every notification has a public version for the lock screen and is private.
notif = text(APP / "main" / "java" / "com" / "careloop" / "patient" / "notify" / "Notifications.java")
posts = notif.count("post(ctx,") - 1   # minus the helper's own signature
publics = notif.count("setPublicVersion(")
check("every posted notification sets a public version", publics >= posts, f"{publics} public versions for {posts} posts")
check("notifications are VISIBILITY_PRIVATE", "VISIBILITY_PRIVATE" in notif)

# 5. Permissions: no exact alarms, no phone calls, no calendar access, no location.
for perm in ["SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM", "CALL_PHONE", "READ_CALENDAR", "WRITE_CALENDAR", "ACCESS_FINE_LOCATION",
             "RECORD_AUDIO"]:
    check(f"manifest does not ask for {perm}", perm not in MAIN_MANIFEST)
check("no exact alarm calls", not any(re.search(r"setExact|setAlarmClock", text(p)) for p in JAVA))
for perm in ["READ_HEALTH_DATA_IN_BACKGROUND", "POST_NOTIFICATIONS", "RECEIVE_BOOT_COMPLETED", "INTERNET", "ACCESS_NETWORK_STATE"]:
    check(f"manifest declares {perm}", perm in MAIN_MANIFEST)
writes = re.findall(r"health\.WRITE_\w+", MAIN_MANIFEST)
check("release manifest has no Health Connect write permission", not writes, str(writes))

# 6. Plain HTTP only in debug builds.
main_nsc = (APP / "main" / "res" / "xml" / "network_security_config.xml").read_text()
check("release network config forbids cleartext", 'cleartextTrafficPermitted="false"' in main_nsc
      and 'cleartextTrafficPermitted="true"' not in main_nsc)

# 7. Backups are off, so nothing leaves the phone outside the API.
check("allowBackup is false", 'android:allowBackup="false"' in MAIN_MANIFEST)

# 8. No health data in push handling: only the "type" field is read.
svc = text(APP / "main" / "java" / "com" / "careloop" / "patient" / "push" / "CareLoopMessagingService.java")
check("push service reads only the type", re.findall(r'getData\(\)\.get\("(\w+)"\)', svc) == ["type"])

# 9. Every PendingIntent is immutable, so another app cannot change what a notification or alarm does.
mutable = []
for p in JAVA:
    src = text(p)
    for m in re.finditer(r"PendingIntent\.get(Activity|Broadcast|Service)\(", src):
        stmt = src[m.start():src.find(";", m.start())]
        if "FLAG_IMMUTABLE" not in stmt:
            mutable.append(f"{p.name}:{src[:m.start()].count(chr(10)) + 1}")
check("every PendingIntent is FLAG_IMMUTABLE", not mutable, ", ".join(mutable))

# 10. Only the components that must be reachable from outside are exported. The watch listener is bound by Google
#     Play services, which delivers only items from the same package and signing key (the CareLoop watch app).
EXPORTED_OK = {".MainActivity", ".PermissionsRationaleActivity", "ViewPermissionUsageActivity",
               "HealthConnectOnboardingActivity", ".reminders.BootReceiver", ".watch.WatchListenerService"}
EXPORTED = r'android:name="([^"]+)"(?:(?!/>|</)[^>])*?android:exported="true"'
exported = set(re.findall(EXPORTED, MAIN_MANIFEST, re.S))
check("only the expected components are exported", exported <= EXPORTED_OK, str(sorted(exported - EXPORTED_OK)))

# 10b. The watch app (:wear): no network of its own, no backups, only its three outside entry points, no exact
#      alarms, and every notification private with a public version. Chunks reach a server only through the phone.
check("watch app removes INTERNET", re.search(r'android\.permission\.INTERNET"\s+tools:node="remove"', WEAR_MANIFEST) is not None)
for perm in ["ACCESS_NETWORK_STATE", "ACCESS_FINE_LOCATION", "RECORD_AUDIO", "SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM",
             "BODY_SENSORS"]:
    check(f"watch manifest does not ask for {perm}", perm not in WEAR_MANIFEST)
check("watch allowBackup is false", 'android:allowBackup="false"' in WEAR_MANIFEST)
check("watch app is not standalone", re.search(r'wearable\.standalone"\s+android:value="false"', WEAR_MANIFEST) is not None)
wear_exported = set(re.findall(EXPORTED, WEAR_MANIFEST, re.S))
check("watch exports only its screen, listener, and boot receiver",
      wear_exported <= {".MainActivity", ".PhoneListenerService", ".BootReceiver"}, str(sorted(wear_exported)))
phone_chunks = text(APP / "main" / "java" / "com" / "careloop" / "patient" / "watch" / "WatchChunks.java")
watch_queue = text(WEAR / "main" / "java" / "com" / "careloop" / "patient" / "wear" / "ChunkQueue.java")
check("watch chunk files are sealed on the phone and the watch",
      "VaultCipher.encrypt(" in phone_chunks and "Sealed.seal(" in watch_queue)
wear_notes = text(WEAR / "main" / "java" / "com" / "careloop" / "patient" / "wear" / "Notes.java")
check("watch notifications are private with a public version",
      "VISIBILITY_PRIVATE" in wear_notes and "setPublicVersion(" in wear_notes
      and wear_notes.count("new Notification.Builder(") == 2)

# 11. No em or en dashes in source, resources, or docs (house style).
dash = []
for p in list(ROOT.rglob("*.java")) + list(ROOT.rglob("*.xml")) + list(ROOT.rglob("*.md")) + list(ROOT.rglob("*.py")):
    if "build" in p.parts or ".gradle" in p.parts:
        continue
    for i, line in enumerate(text(p).splitlines(), 1):
        if chr(0x2014) in line or chr(0x2013) in line:
            dash.append(f"{p.relative_to(ROOT)}:{i}")
check("no em or en dashes", not dash, ", ".join(dash[:10]))

print()
if failures:
    print(f"{len(failures)} check(s) failed")
    sys.exit(1)
print("all checks passed")
