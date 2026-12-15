#!/usr/bin/env python3
"""
Publishes the current version of NightFrame to the Agora app store
(private repo polemarxos/BoardGames-Android, "Applications" tab).

    python3 tools/publish_agora.py --store /path/to/BoardGames-Android --apk path/to/arm64.apk

Touches ONLY this app's files in the store repo:
  NightFrame.apk, Icons/NightFrame.png, Images/NightFrame/1-3.jpg,
  changelogs/NightFrame.json, sources/NightFrame-source.zip and its own entry in apps.json.
The first time only, it also adds one "New app: NightFrame" item to hub.json news (never for updates).
Pulls right before changing anything, then commits and pushes. Run it after the version is committed here
(the source zip is made from HEAD and includes keystore/release.jks, the signing key).
"""
import argparse, datetime, json, os, re, shutil, subprocess, sys, zipfile

ID = "NightFrame"
PACKAGE = "com.polemarxos.nightframe"
REPO = "polemarxos/Android-NightFrame"
RAW = "https://raw.githubusercontent.com/polemarxos/BoardGames-Android/main"
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAX_APK = 100 * 1024 * 1024


def sh(*cmd, cwd=None):
    return subprocess.run(cmd, cwd=cwd, check=True, capture_output=True, text=True).stdout.strip()


def app_version():
    g = open(os.path.join(HERE, "app/build.gradle.kts"), encoding="utf-8").read()
    name = re.search(r'val appVersion = "([0-9.]+)"', g).group(1)
    code = int(re.search(r"val appVersionCode = (\d+)", g).group(1))
    return name, code


def changes():
    """CHANGES.md → [(version, [lines])], newest first."""
    out, cur = [], None
    for line in open(os.path.join(HERE, "CHANGES.md"), encoding="utf-8"):
        m = re.match(r"^## ([0-9.]+)", line)
        if m:
            cur = (m.group(1), []); out.append(cur)
        elif cur and line.startswith("- "):
            cur[1].append(line[2:].strip())
    return out


def apk_info(apk):
    """(packageName, versionCode, versionName) read from the APK itself."""
    aapt = shutil.which("aapt2") or "/opt/android-sdk/build-tools/36.0.0/aapt2"
    b = sh(aapt, "dump", "badging", apk).splitlines()[0]
    return (re.search(r"name='([^']+)'", b).group(1), int(re.search(r"versionCode='(\d+)'", b).group(1)),
            re.search(r"versionName='([^']+)'", b).group(1))


def release_screens(version):
    """Downloads screenshot-1..3.png of release v<version> (made by the Build workflow) into a temporary folder."""
    import tempfile
    rel = json.loads(sh("gh", "api", f"repos/{REPO}/releases/tags/v{version}"))
    assets = {x["name"]: x["id"] for x in rel.get("assets", [])}
    d = tempfile.mkdtemp(prefix="nf-screens-")
    for i in (1, 2, 3):
        name = f"screenshot-{i}.png"
        if name not in assets:
            sys.exit(f"Release v{version} has no {name}: wait for the Build workflow, or pass --screens")
        data = subprocess.run(["gh", "api", "-H", "Accept: application/octet-stream", f"repos/{REPO}/releases/assets/{assets[name]}"],
                              check=True, capture_output=True).stdout
        open(os.path.join(d, f"{i}.png"), "wb").write(data)
    return d


def images_only(store, screens, dry):
    """Refreshes Images/<Id>/ and the icon without publishing a new version."""
    from PIL import Image
    sh("git", "pull", "--ff-only", cwd=store)
    img_dir = os.path.join(store, "Images", ID)
    os.makedirs(img_dir, exist_ok=True)
    for i in (1, 2, 3):
        Image.open(os.path.join(screens, f"{i}.png")).convert("RGB").save(os.path.join(img_dir, f"{i}.jpg"), quality=88)
    shutil.copyfile(os.path.join(HERE, "store/icon-512.png"), os.path.join(store, "Icons", f"{ID}.png"))
    sh("git", "add", f"Images/{ID}", f"Icons/{ID}.png", cwd=store)
    if not sh("git", "diff", "--cached", "--name-only", cwd=store):
        print("Screenshots already up to date"); return
    if dry:
        print(sh("git", "diff", "--cached", "--stat", cwd=store)); sh("git", "reset", "-q", cwd=store); return
    sh("git", "commit", "-q", "-m", f"{ID}: new screenshots", cwd=store)
    sh("git", "push", "-q", cwd=store)
    print("Screenshots updated")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--store", required=True)
    ap.add_argument("--apk", required=True)
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--images-only", action="store_true",
                    help="only refresh the screenshots and icon of the version already in the store")
    ap.add_argument("--screens", help="folder with 1.png-3.png (default: the screenshots attached to the GitHub release)")
    a = ap.parse_args()
    store = os.path.abspath(a.store)
    screens = a.screens or release_screens(app_version()[0])
    if a.images_only:
        return images_only(store, screens, a.dry_run)

    name, code = app_version()
    pkg, apk_code, apk_name = apk_info(a.apk)
    if (pkg, apk_code, apk_name) != (PACKAGE, code, name):
        sys.exit(f"APK is {pkg} {apk_name} ({apk_code}), expected {PACKAGE} {name} ({code})")
    if os.path.getsize(a.apk) >= MAX_APK:
        sys.exit(f"APK is {os.path.getsize(a.apk) // 1048576} MB – the store allows less than 100 MB")
    if sh("git", "status", "--porcelain", cwd=HERE):
        sys.exit("Commit the app first: the source zip is made from HEAD")

    # Always pull right before changing the store repo.
    sh("git", "pull", "--ff-only", cwd=store)

    apps_path = os.path.join(store, "apps.json")
    raw = open(apps_path, encoding="utf-8").read()
    apps = json.loads(raw)
    # Other apps publish here too: only a missing final newline is tolerated, any other difference stops.
    if json.dumps(apps, indent=2, ensure_ascii=False) != raw.rstrip("\n"):
        sys.exit("apps.json is not in the expected format – not touching it")
    entry = next((x for x in apps if x.get("id") == ID), None)
    if entry is not None:
        if code != entry["versionCode"] + 1:
            sys.exit(f"versionCode must go up by exactly 1: store has {entry['versionCode']}, app has {code}")
        if entry["packageName"] != pkg:
            sys.exit("package name changed – never allowed")

    # Files
    shutil.copyfile(a.apk, os.path.join(store, f"{ID}.apk"))
    os.makedirs(os.path.join(store, "Icons"), exist_ok=True)
    shutil.copyfile(os.path.join(HERE, "store/icon-512.png"), os.path.join(store, "Icons", f"{ID}.png"))
    img_dir = os.path.join(store, "Images", ID)
    os.makedirs(img_dir, exist_ok=True)
    from PIL import Image
    for i in (1, 2, 3):
        Image.open(os.path.join(screens, f"{i}.png")).convert("RGB").save(os.path.join(img_dir, f"{i}.jpg"), quality=88)

    # Changelog: newest first; keep entries already published, add the new version on top.
    log_path = os.path.join(store, "changelogs", f"{ID}.json")
    log = json.load(open(log_path, encoding="utf-8")) if os.path.exists(log_path) else []
    known = {e["version"] for e in log}
    today = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=2))).strftime("%Y-%m-%d")
    new = [{"version": v, "date": today, "changes": c} for v, c in changes() if v not in known]
    if not any(e["version"] == name for e in new + log):
        sys.exit(f"CHANGES.md has no section for {name}")
    log = new + log
    with open(log_path, "w", encoding="utf-8") as f:
        json.dump(log, f, indent=1, ensure_ascii=False)
        f.write("\n")

    # Source zip (HEAD, includes the signing key in keystore/)
    os.makedirs(os.path.join(store, "sources"), exist_ok=True)
    zip_path = os.path.join(store, "sources", f"{ID}-source.zip")
    sh("git", "archive", "--format=zip", "-o", zip_path, "HEAD", cwd=HERE)
    with zipfile.ZipFile(zip_path) as z:
        if "keystore/release.jks" not in z.namelist():
            sys.exit("source zip is missing keystore/release.jks")

    # apps.json: only this app's entry
    listing = {
        "title": "NightFrame",
        "genre": "Night sky planner for photographers",
        "mode": "Offline",
        "description": "Plan your night shots: when and where the Milky Way core is visible and the best nights of the year, "
                       "moon phases with a calendar, moonrise and moonset, supermoons and blue moons, golden and blue hour, "
                       "solar and lunar eclipses (blood moons) with local times, meteor showers, planets and conjunctions. "
                       "A night sky score from the cloud forecast, a map planner with sun, moon and Milky Way directions, "
                       "a Sky finder that guides you to the Moon and the Milky Way with arrows, home screen widgets and alerts. In English and Greek. All sky calculations run on the phone.",
    }
    if entry is None:
        apps.append({
            "id": ID,
            "title": listing["title"],
            "packageName": pkg,
            "versionCode": code,
            "versionName": name,
            "category": "apps",
            "genre": listing["genre"],
            "mode": listing["mode"],
            "description": listing["description"],
            "apkUrl": f"{RAW}/{ID}.apk",
            "changelogUrl": f"{RAW}/changelogs/{ID}.json",
            "iconUrl": f"{RAW}/Icons/{ID}.png",
            "images": [f"{RAW}/Images/{ID}/{i}.jpg" for i in (1, 2, 3)],
        })
    else:
        entry["versionCode"] = code
        entry["versionName"] = name
        entry.update(listing)  # this app's own listing text (name, genre, description)
    with open(apps_path, "w", encoding="utf-8") as f:
        f.write(json.dumps(apps, indent=2, ensure_ascii=False) + "\n")

    files = [f"{ID}.apk", f"Icons/{ID}.png", f"Images/{ID}", f"changelogs/{ID}.json", f"sources/{ID}-source.zip", "apps.json"]

    # News: ONLY the first time the app is added (one item ever, kind "new"). Never for updates.
    hub_path = os.path.join(store, "hub.json")
    hub_raw = open(hub_path, encoding="utf-8").read()
    hub = json.loads(hub_raw)
    news_id = "nightframe-new"
    if entry is None and not any(n.get("id") == news_id for n in hub.get("news", [])):
        if json.dumps(hub, indent=2, ensure_ascii=False) + "\n" != hub_raw:
            sys.exit("hub.json is not in the expected format – not touching it")
        hub["news"].insert(0, {
            "id": news_id,
            "date": today,
            "title": "New app: NightFrame",
            "text": "A night sky planner for photographers: find the Milky Way core and its best nights, moon phases and full moons, "
                    "golden and blue hour, eclipses and blood moons, meteor showers and planets, with a map planner, an AR sky view "
                    "and widgets. Find it under the Applications tab.",
            "kind": "new",
        })
        with open(hub_path, "w", encoding="utf-8") as f:
            f.write(json.dumps(hub, indent=2, ensure_ascii=False) + "\n")
        files.append("hub.json")
    sh("git", "add", "--", *files, cwd=store)
    # Safety: nothing else may be staged.
    staged = sh("git", "diff", "--cached", "--name-only", cwd=store).splitlines()
    bad = [s for s in staged if s not in ("apps.json", "hub.json") and not s.startswith((f"{ID}.apk", f"Icons/{ID}.png", f"Images/{ID}/",
                                                                         f"changelogs/{ID}.json", f"sources/{ID}-source.zip"))]
    if bad:
        sys.exit(f"unexpected files staged: {bad}")
    diff = sh("git", "diff", "--cached", "--", "apps.json", "hub.json", cwd=store)
    print(f"Staged {len(staged)} files; apps.json diff lines: {len(diff.splitlines())}")
    if a.dry_run:
        print(diff[:3000])
        # Undo everything (only this app's paths were touched).
        sh("git", "reset", "-q", "--", *files, cwd=store)
        for j in ("apps.json", "hub.json"):
            sh("git", "checkout", "--", j, cwd=store)
        for p in files:
            if p not in ("apps.json", "hub.json") and not sh("git", "ls-files", "--", p, cwd=store):
                full = os.path.join(store, p)
                shutil.rmtree(full) if os.path.isdir(full) else os.remove(full)
            elif p not in ("apps.json", "hub.json"):
                sh("git", "checkout", "--", p, cwd=store)
        return
    sh("git", "commit", "-m", f"NightFrame {name}", cwd=store)
    sh("git", "push", cwd=store)
    print(f"Published NightFrame {name} ({code})")


if __name__ == "__main__":
    main()
