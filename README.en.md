# mitv-toolkit — old Mi TV cleanup + a self-built minimal launcher

[中文](README.md) | **English**

A complete toolkit for 2014–2017 Mi TVs (MIUI TV, Android 4.4–6; tested on Mi TV 2S / Android 5.1.1):

- **Boot-speed diagnosis**: pinpoint exactly where boot time goes with a boot-timeline log
- **Ad/background cleanup**: two tiered package lists + reversible `pm hide`, with a restore script
- **Boot-ad eradication**: the full downgrade-to-factory-launcher play (on this generation the boot ad lives inside the updated launcher APK)
- **MiniHome**: a self-built minimal launcher APK (compiled against stock Android 5.1, zero dependencies) with one-key input switching, WiFi status, weather and a big clock

## Measured results (Mi TV 2S, Android 5.1.1)

| Metric | Before | After |
|---|---|---|
| Boot to usable launcher (from power button) | ~52 s (incl. ~20 s unskippable boot ad) | ~35 s (no ad, no boot video, straight to launcher) |
| Auto-started processes | 75 | 40 |
| Boot ad | 20 s unskippable | None |
| Background memory pressure (swap) | Nearly full | Basically zero |
| Screensaver/fake-standby randomly killing adb | Yes | Can be disabled |
| Where boot lands | Old launcher (manual) | Auto-returns to MiniHome within ~1 min of boot (see "The HOME battle") |

## Why not an existing project?

- [tv-detox](https://github.com/Ansub/tv-detox): targets Android TV 9+ / Google TV; package lists are all TCL/OnePlus/Google
- [cleanyourtv](https://github.com/Gathin23/cleanyourtv): great (our `pm hide` approach matches), but its minimal launcher needs Android 8+ and its Mi model list doesn't cover the 2015 generation

This generation also faces extras: `pm disable-user` rejected by MIUI, `setprop persist.*` locked, plus a pile of Android 5.1 build/HTTPS legacy traps — all documented in "Pitfalls of this generation" below.

---

## Quick start

### 0. Enable ADB (this firmware has no tappable "build number")

```
Settings → About → Product model   press OK on the remote 7 times
Settings → Accounts & Security → ADB debugging → On
```

```bash
export TV_IP=192.168.x.x        # your TV's IP
adb connect $TV_IP:5555
```

### 1. Read-only audit (changes nothing)

```bash
scripts/audit.sh                 # version/storage/memory/auto-start processes/hidden list
scripts/boot-timeline.sh         # run right after a reboot: this boot's timeline
```

Reading slow boots: in the `boot_progress` timeline, the `pms_data_scan_start → pms_scan_end` segment is the /data app scan; at this generation's storage speed ~13 s is the physical floor, and **only actually uninstalling apps shortens it** (`pm hide` doesn't — see below).

### 2. Cleanup (reversible)

```bash
scripts/debloat.sh debloat/tier1-ads-telemetry.txt    # ads/telemetry/push — safe to hide
scripts/debloat.sh debloat/tier2-optional.txt         # optional — decide item by item
scripts/restore.sh  debloat/tier1-ads-telemetry.txt   # one-key restore
```

How it works: this MIUI refuses `pm disable-user` from shell (SecurityException); the equivalent, reversible move is `adb shell pm hide <package>` / `pm unhide`. Hidden packages don't run and receive no broadcasts, but **still take part in the boot package scan**.

### 3. Boot-ad eradication

The boot ad is **not a standalone app**: the updated launcher `com.mitv.tvhome` embeds Xiaomi's ad SDK, which fetches from `api.ad.xiaomi.com` at boot and the launcher's BootActivity plays it before letting you in. The on-device switch `persist.sys.adswitch` is SELinux-locked and the cache in `/data/data` is unreachable — so the right fix is **downgrading the launcher to the factory version** (the 2015 factory launcher has no ad SDK):

```bash
adb shell pm path com.mitv.tvhome                  # confirm a /data updated copy exists
adb pull /system/vendor/app/TvHome/TvHome.apk .    # factory version (path may differ per model)
adb install -r -d TvHome.apk                       # -d allows downgrade; same-signature system package, no confirm dialog
```

With MiniHome from step 4 installed and the old launcher `pm hide`n, boot goes straight into MiniHome and the ad carrier is gone entirely.
**Undo**: `adb install -r <your backed-up newer launcher.apk> && adb shell pm unhide com.mitv.tvhome`.

### 4. MiniHome minimal launcher (v5.10 wallpaper edition)

```
┌──────────────────────────────────────────────┐
│  (album wallpaper + 3-layer gradient skin)   18:13      │
│                              Oct 24, Saturday │
│  All apps                    City, cloudy 15°C│
│  [Quark][Album][Files][Calendar] ┌───────────┐│
│  [Cast][Music][Weather][Settings]│Launch     ││
│  …(auto-scans all installed apps)│Switch     ││
│  [Old system](dashed tile)       │Cable TV on││
│                                  └───────────┘│
│ OK launch · long-OK hide/reorder · long-press Old system to manage│
└──────────────────────────────────────────────┘
```

- Pure Android framework code, zero dependencies; all classes are top-level (the d8 compiler has an NPE bug with inner/anonymous classes)
- **Wallpaper**: photos from USB/local album as the base (rotated by "day + boot count" — a new photo each boot), a 3-layer gradient skin keeps text readable; falls back to the local photo pool on decode failure, with a 30 s self-healing patrol (safe even when storage isn't ready early in boot). Wallpaper changes never flash: the previous photo is cached and shown on the first frame, the new one cross-fades over it
- **Fixed tiles**: "Old system" + "TV settings" dashed tiles keep a narrow fixed width and can't be hidden or reordered; MIUI's TV settings expose no LAUNCHER intent (invisible to the app wall), so the tile launches it by explicit component
- **Uniform icons**: every tile icon renders in the same 96px box (fit-center), so nothing looks bigger or smaller
- **App wall**: `queryIntentActivities` auto-scans all launchable apps (real icons + names, sorted), 4-column grid; long-OK pops up "move up/down/hide/manage", order and hidden list live in SharedPreferences; long-pressing the "Old system" tile opens the hidden-apps panel for restores
- **Two action cards**: Launch Switch (straight to HDMI2) / Cable TV on (straight to the TV tuner, no panel)
- **Focus animation**: 1.06× zoom + orange glow + thicker outline, 150 ms; scaling applied to the inner card to avoid clipping; manual four-way navigation between grid and card column (native beam focus search dead-ends in this layout)
- Weather over plain HTTP (ip-api geolocation with a fixed-city fallback + open-meteo, dodging Android 5.1 certificate issues), refreshed every 30 min, failures never blank the previous reading
- **Boot self-healing pops once per boot** (v5.9): after boot, MiniHome brings itself to the foreground through "account periodic sync + a gate" — exactly once per boot (bookkeeping keyed on the kernel `boot_id`; it only counts once the launcher has actually reached the foreground), and never while media is playing. Earlier versions had no such gate: for the first 5 minutes after boot they forced the launcher forward every 60 s, covering whatever was casting or playing — which looks exactly like a "crash" (see "The truth about crashing" below)

Build (first run auto-downloads the SDK; builds work offline too, icons become placeholders):

```bash
cd launcher
TV_IP=192.168.x.x ./build.sh   # build + unattended install (auto-dismisses MIUI's install confirm dialog)
./build.sh --no-install        # build only
```

#### Switch timer (removed by default in v5)

"Launch Switch" goes straight to HDMI2 with no timer (removed per family needs; `TimerService` source is kept if you want it back).
The school-night "no Switch" reminder is kept (edit `isSchoolNight()`).
Field note: this TV's MIUI **allows** `TYPE_SYSTEM_ALERT` overlay badges (the earlier "overlays always blocked" conclusion came from phone MIUI) — TimerService's live countdown badge works, with a banner Activity as fallback.

#### Photo screensaver

After 10 idle minutes the launcher enters a photo screensaver (any key exits): USB photos first
(plug and play, jpg/png, up to 200 shuffled), falling back to the TV's local `/sdcard/屏保/`.
Cross-fade + slow Ken Burns pan, translucent clock in the bottom-right corner.
**Deliberately not using DreamService**: that would mean re-enabling screensaver_enabled/screen-off timers —
exactly what was disabled to keep adb alive. The built-in screensaver changes zero system settings.

#### Family files (direct local folder access)

The "Family files" tile on the launcher opens `/sdcard/家庭文件/` on the TV's local storage:
one tile per folder inside, nested browsing; videos open in the system player, images view directly, works offline.
Load content from a computer: `adb push localdir/* TV_IP:/sdcard/家庭文件/`, or via USB drive.

> On putting **cloud-drive folders (e.g. Quark)** directly on the launcher: not feasible. Its TV build is
> just a runtime shell (eskit/extscreen) — every page is delivered from the server at runtime, and the APK
> has no routes, no exported content interface, no public API. Cloud content can only be viewed inside its
> own app. Local copies of frequently used content are the right answer for an old TV.

### Input switching (reversing results)

Switch interface: `com.xiaomi.mitv.tvplayer/.ExternalSourceActivity`

```bash
adb shell am start -n com.xiaomi.mitv.tvplayer/.ExternalSourceActivity \
    --ei input 24 --ez no_launch_panel true
```

- The extra key is **`input`** (not source / inputsource — wrong key = silent no-op)
- `no_launch_panel=true` switches directly without the picker panel
- Numbers come from the firmware's `TVSdkImpl.smali` sparse-switch (measured on 2S): HDMI1=23, HDMI2=24, HDMI3=25, AV=2, TV tuner=1. **May differ per model** — to dig your own: baksmali your TV's `MiTVTVPlayer.apk` and grep `"HDMI1"`
- Verify: logcat shows `set source done` / `onCurrentSourceChanged <n>`

---

## The HOME battle: fighting MIUI's hardcoded default launcher (the toughest fight in this project)

To make a third-party launcher replace the 2015 launcher at boot, this is the path that actually worked:

1. **MIUI hardcodes HOME to the system launcher**. Evidence: with the old launcher `pm hide`n, HOME correctly lands on MiniHome; one `pm unhide` and it grabs HOME right back; while the old launcher is foreground, pressing HOME is it launching itself (explicit intent from uid=1000).
2. **`addPreferredActivity` doesn't work**: `SET_PREFERRED_APPLICATIONS` is signature-level; normal apps get rejected at install time (logcat: `Not granting permission ... protectionLevel=2`).
3. **The system chooser's "Always" works but is voided by reinstalls**:
   `adb shell am start -n android/com.android.internal.app.ResolverActivity -a android.intent.action.MAIN -c android.intent.category.HOME -f 0x10000000`
   brings up the chooser; pick MiniHome + Always → writes `mAlways=true`, survives reboots; but **every reinstall of the package voids it**.
4. **All boot broadcasts are blocked by the auto-start policy**: neither `BOOT_COMPLETED` nor `MEDIA_MOUNTED` arrives (the package never appears in the boot process table).
5. **Breakthrough: account periodic sync self-healing**. Android's sync scheduling is restored by the system framework itself after boot — **no broadcasts, not subject to MIUI's auto-start rules**:
   - Stub account (`AccountAuthenticator` stub) + `SyncAdapter` + empty `ContentProvider`, 60 s period
   - Triggers (either hits): kernel uptime <5 min **and nothing has been brought forward yet this boot** (covers quick power cycles); or the system really slept (a sudden jump in accumulated sleep time — long power-offs count too)
   - **Once per boot** (the `HealGate` gate): bookkeeping keyed on the kernel `boot_id`, confirmed by the launcher's own `onResume`; never steals the foreground while media is playing
   - Idle syncs are zero-disturbance; after every `install -r`, the `MY_PACKAGE_REPLACED` broadcast (this one *does* arrive) auto-brings the new launcher forward
   - Side effect: one invisible stub account in the system account list
   - **Hard lesson**: the 5.8 self-heal had no memory of "already brought forward". For the first 5 minutes after boot it forced the launcher forward every 60 s, covering whatever was casting or playing. To the user that reads as "everything crashes right after boot" — and it took over a month to trace it back to our own change. See "The truth about crashing" below

Result: **boot → (old launcher/input source for at most ~1 min) → MiniHome comes to the foreground automatically**. The old launcher stays visible so the "Old system" tile can jump straight in, and Back exits. Escape hatch included: MiniHome also registers `CATEGORY_LAUNCHER`, so it can always be opened manually from the old launcher's app list.

## Ops cheat sheet (this machine's hidden traps)

- **The adb server wedges**: ping works but `adb connect` says `No route to host` → `adb kill-server && adb start-server`
- **`adb install` long connections can silently fail while looking successful**: the safe two-step is `adb push` + `pm install`; when MIUI's install-confirm dialog is stuck, adb still works — `uiautomator dump` for coordinates + `input tap` to dismiss it (built into build.sh)
- **Every reboot turns ADB debugging off**: re-enable it in Settings → Accounts & Security (system behavior, can't be changed). If a verification depends on a reboot, agree up front that someone re-enables ADB afterwards — otherwise the evidence trail goes dead
- **Don't put the SDK in /tmp**: macOS purges it after days of no access and your build environment evaporates overnight
- **"Mystery crash / kicked back to the launcher": classify before you blame**. Empty `logcat -d -b crash`, no crashes in `dumpsys dropbox`, no lowmemorykiller in `dmesg`, and the process still alive → something covered it with another Activity. Read `am_resume_activity` in `logcat -d -b events`: whatever came to the foreground at that exact moment is the culprit

## The truth about "crashing": not the cloud-drive app — our own launcher's boot self-heal was kicking things off

Symptom: right after boot, everything you open drops back to the launcher within a minute — casting, Quark, any app. The trail is easy to misread:

- crash buffer empty, zero crashes in dropbox, no watchdog reset, no lowmemorykiller in dmesg → nothing actually happened to the system
- the app's process never dies → it didn't crash

The truth (visible second by second in the system event log): the launcher's own account-sync self-heal was **forcing the launcher to the foreground every 60 s during the 5-minute window after boot**, covering whatever was playing. The cast receiver ends its session as soon as it loses the foreground; other apps were merely pushed to the background. Fixed in 5.9 by the `HealGate` once-per-boot gate.

Two lessons (both learned the hard way):

1. **"Process alive, no crash record" is the classic signature of being covered by another Activity.** Check `am_resume_activity` in `logcat -b events` first; don't jump to memory pressure — the memory pressure and GC thrashing in the logs are a reaction to being covered, not the cause.
2. We first blamed "Quark's self-protection under memory pressure", then "the video CDN cutting the stream". Neither was ever confirmed; both were wrong. **When something weird starts right after you changed the launcher, suspect your own change first.**

Cloud-drive TV apps (the eskit shell) really are heavy on an old TV's RAM, and exiting fully with Back after use is a good habit — but that is a problem of a different order, not the subject here.

---

## Pitfalls of this generation (all measured; reading this saves you hours)

| Symptom | Truth | Workaround |
|---|---|---|
| adb refuses port 5555 after a while | TV "fake standby" (port 6095 still up), adbd dies with standby | Any remote key wakes it. **A reboot is different**: MIUI turns the ADB switch off, someone must re-enable it |
| Everything "crashes" right after boot (casting/apps drop back to the custom launcher within a minute), no crash logs at all | The launcher's boot self-heal brings itself to the foreground on every sync inside the boot window, covering the player; the process never dies | Any "bring myself to the foreground" logic must pass a once-per-boot gate (`HealGate` since 5.9); diagnose with `logcat -b events` |
| Old launcher crashes after a bare `am start -n com.mitv.tvhome/.MainActivity` | Its `onNewIntent` has no null guard | Use an intent with `ACTION_MAIN`+`CATEGORY_HOME`, or go through MiniHome's "Old system" tile |
| `pm disable-user` → SecurityException | MIUI refuses shell changes to uid=1000 packages | `pm hide` / `pm unhide` |
| `setprop persist.*` → could not set property | SELinux | No fix |
| Changing TV DNS (ndc/net.dns/static IP) | All overridden by netd/IPv6 RA | Ad-domain blocking only works router-side; or remove the ad carrier (step 3) |
| adb install of third-party APK hangs | TV popped an "allow install" confirm dialog | Allow with the remote; system-signed packages don't prompt |
| `pm uninstall com.mitv.tvhome` | Hangs, PackageManager deadlock | Use `install -r -d` downgrade instead |
| Explicitly launching the hidden old launcher → Error type 3 | Hidden packages can't launch; unhiding grabs HOME, and Android 5.1 has no `cmd`/set-home | The two launchers can't coexist for switching; swap with hide/unhide |
| `uiautomator dump` reports FATAL | The tool itself crashes | Ignore it; the dump file is still usable |
| Android 5.1 vs modern HTTPS | Expired root certs | Plain-HTTP APIs only (weather: ip-api.com + open-meteo.com) |
| d8 NPE at build: `Cannot invoke "String.length()"` | d8 always crashes on **inner/anonymous classes** | Write every class as a top-level standalone .java file |

## Safety net

- Save a `adb shell dumpsys package` snapshot before and after changes
- `adb pull` a backup of launcher APKs before touching them (keep both the newer and factory versions on your computer)
- Use `pm hide` for all package operations (reversible); keep `pm uninstall` only for third-party apps you truly mean to delete
- Recovery path if the system launcher breaks: adb stays online (unaffected by launcher crashes) — `install -r backup.apk` or `pm unhide` brings it back

## Layout

```
mitv-toolkit/
├── README.md
├── debloat/            two-tier cleanup lists + never-touch list
├── scripts/            audit / boot-timeline / debloat / restore
├── launcher/           MiniHome sources + one-command build script
│   └── res/xml/        authenticator/syncadapter/device_admin configs for sync self-healing
```

## License

MIT (MiniHome); cleanup lists and docs under CC-BY-4.0.
Input-source icons are extracted from your own device's firmware at build time; no Xiaomi-copyrighted assets are distributed in this repo.
