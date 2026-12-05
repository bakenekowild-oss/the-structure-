# The Structure — Personal Voice Assistant (Android)

Your phone obeys ONLY your voice — literally.

Say **"The Structure"** anywhere — lock screen, home screen, inside any
app, screen off — and it wakes, checks it is really your voice, asks for
your passcode, then does what you say. The brain is Gemma 3 4B Abliterated
v2 running on the phone itself. No accounts, no subscription, no expiry.
An optional free Groq key ("Jarvis mode", Settings) makes chat answer in
seconds; without it the on-device brain answers. Groq is the AI API
company — it is NOT Grok.

**v2.0.0 — what changed:** a clean rebuild from scratch. Every file was
rewritten for this version; the behaviour is the same as v1.7.0, but the
codebase is fresh and the old build failures are gone. JARVIS OS is in:
skills + memory vault + voice + one-screen dashboard. (1) Skills — each
skill is one task in a SKILL.md file on the phone
(filesDir/jarvis-skills/&lt;skill-id&gt;/SKILL.md), routed by voice/typed/
dashboard; built-ins are "Run Inbox Brief" (summarises the notifications
already kept in memory — last 30 only, never uploaded — and saves the
brief) and "Run Plan Tomorrow" (tomorrow's plan from vault notes and
saved routines). A skill file you add later runs with its SKILL.md as the
instruction to the brain (Groq → Gemini → Gemma) and its answer is saved
to the vault. (2) Memory vault — an Obsidian-style folder of markdown,
no database, nothing uploaded: raw/ (one voice-log file per day), wiki/
(notes the plan skill reads), outputs/ (one file per completed skill/brain
task), CLAUDE.md (map, rebuilt on every save). (3) Dashboard face — a
JARVIS tab: skills as buttons, today's plan, a real voice button (Google
en-IN first, Vosk fallback, same as the chat mic), and live vault data.
(4) SPEAK-ROUTE-REMEMBER-REPEAT — voice routes to skill, phone command
or brain, then the result is remembered in the vault. (5) Fast Stop —
"Stop" / "Aapu" (voice, typed, dashboard button, or the Aapu button on
the voice screen) stops speech and stops the on-device brain; a cloud
answer already in flight is discarded, not interrupted — no time is
claimed for the stop, and while a command is running the service is not
listening, so a spoken Stop mid-command is only heard on the next turn.
Same package and signing key, so v2.0.0 installs as an update — no
uninstall, no setup redo.

**Phone:** Realme Narzo 80 Pro, 8 GB RAM, Android 16
**Package:** `com.heygobi.app`

---

## How it works (the short version)

| Piece | What it does |
|---|---|
| Wake word | Vosk (small English model, ~40 MB) listens for "The Structure" (also "da structure" and the bare word "structure" — "the" is often mumbled or dropped) |
| Voice lock | WeSpeaker ECAPA-TDNN voiceprint — only YOUR voice wakes it |
| Passcode gate | 4–8 digit passcode after waking, before any phone access |
| Brains | Groq (free key, Jarvis mode) → Gemini (free key) → Gemma 3 4B Abliterated v2 Q5_K_M (2.8 GB, on-device, llama.cpp) |
| Phone control | AccessibilityService: tap, scroll, type, open apps, unlock |
| Notifications | Notification listener: reads other apps' notifications aloud, replies by voice (WhatsApp etc.) |
| Display over apps | Suggestion bar over any app while voice typing |
| Battery | REQUEST_IGNORE_BATTERY_OPTIMIZATIONS — Setup asks Android to leave the listener alone |
| Screen-lock unlock | Your PIN/password/pattern, stored encrypted, entered by the service |
| Voice | System TTS (Telugu preferred) — fast commands never wait on the brain |
| Skills | SKILL.md files on the phone; built-ins are Inbox Brief and Plan Tomorrow |
| Memory vault | Markdown folder (raw/, wiki/, outputs/, CLAUDE.md) — no database, nothing uploaded |

**Two speeds:** simple commands (open app, call, type, scroll, routines)
run on a fast local path and answer instantly. Chat answers go to Groq
first when a key is saved (Jarvis mode, seconds), then Gemini, then the
Gemma brain, which is slow on this phone (a few seconds per reply) —
that is an honest limit of a 4 GB model on a phone CPU.

---

## Push to GitHub (Termux, like the Altius flow)

Do these in Termux, one command at a time. The zip below contains the
whole project. The repo is `bakenekowild-oss/the-structure-` on GitHub.

```bash
cd ~
unzip ~/storage/downloads/the-structure-v2.zip -d the-structure
```

If you already have a repo for this app, clone it first instead and copy
the files in:

```bash
git clone https://github.com/bakenekowild-oss/the-structure-.git the-structure
```

Then, inside the project folder:

```bash
cd ~/the-structure
git add .
git commit -m "The Structure v2.0.0 - clean rebuild"
git push origin main
```

**First push to a brand-new empty repo** (create it on github.com first,
empty, no README):

```bash
cd ~/the-structure
git init
git branch -M main
git remote add origin https://github.com/bakenekowild-oss/the-structure-.git
git add .
git commit -m "The Structure v2.0.0 - clean rebuild"
git push -u origin main
```

GitHub Actions then builds the debug APK automatically (5–15 minutes,
the llama.cpp native build is the slow part). Download it from the
repo's **Actions** tab → the finished run → **Artifacts** →
`hey-gobi-app-debug-apk`.

**What is NOT in the repo:** the 2.8 GB model (never bundled in the APK
either), `local.properties`, keystores, build output. See `.gitignore`.
The committed `app/debug.keystore` is a DEBUG key with the public
default password — it only exists so every CI build signs with the same
key and updates install cleanly. Never use it for a release build.

---

## First-run setup (on the phone, in order)

1. **Install the APK** from the Actions artifact. Allow "Install unknown apps" if asked.
2. **Copy the brain model to Downloads** (Termux on the phone):
   ```bash
   cp ~/ai/models/gemma-3-4b-it-abliterated-v2.q5_k_m.gguf ~/storage/downloads/
   ```
3. Open **The Structure → Setup tab** and work down the list:
   1. **Permissions** — microphone, notifications, contacts, calls, SMS, location.
   2. **Battery — Unrestricted.** This is the step that matters most:
      without it Android kills the listener.
   3. **Accessibility service** — Settings → Accessibility → The Structure control → On.
   4. **Brain model** — tap "Import model", pick the .gguf from Downloads,
      then "Load brain (test it)". Takes a minute; the file is 2.8 GB.
   5. **Voice spotter model** — downloads Vosk (~40 MB, internet once).
   6. **Voiceprint model** — downloads WeSpeaker (~25 MB, internet once,
      SHA-256 verified).
   7. **Voice enrollment** — say "The Structure" 3 times, clearly, in a quiet room.
   8. **App passcode** — 4–8 digits.
   9. **Screen-lock credential** (recommended) — your phone's own PIN /
      password / pattern. Stored encrypted on-device only, never sent
      anywhere. Without it, unlock the phone by hand when it wakes.
   10. **Emergency contact** (optional) — saying "Help" calls this person at once.
   11. **Notification access** (optional, recommended) — lets The Structure
       read your notifications aloud and reply in WhatsApp etc. by voice.
       Android shows a warning when enabling it; that is normal.
   12. **Display over other apps** (optional) — suggestion bar over any
       app while voice typing. Without it, suggestions are voice-only.
4. Tap **"Start listening"**, then **"Mark setup done"** (so the listener
   restarts itself after a reboot).

After that, everything is offline. Internet is needed only once for the
two small model downloads, for the optional Groq/Gemini cloud brains,
and for weather/NJK status in routines.

---

## What to test on the phone (in priority order)

1. **Chat works** — Chat tab, type a message. The brain replies in
   Tanglish. If it fails, re-check step 4 above (model import).
2. **"The Structure" wakes it** — lock the phone, say "The Structure". The passcode
   screen should appear. If it never wakes, go to Settings → wake mode →
   **Full listening** and try again (the word "the" is often mumbled or
   dropped in speech — the app also answers to "da structure" and the
   bare word "structure" — and full listening is the recommended mode).
3. **Voice lock blocks strangers** — have someone else say "The Structure".
   Nothing should happen: no passcode screen, no sound. If it wakes for
   them, raise the voice threshold in Settings (0.65 → 0.75).
4. **Passcode gate** — enter the right passcode: the phone unlocks (if
   you saved the lock credential) and the app listens for one command.
   Enter a wrong one 5 times: it locks for 60 seconds.
5. **"WhatsApp open cheyyi"** — the app opens WhatsApp.
6. **"Type cheyyi"** — open any text field first, then say what to type.
7. **"Help"** — calls your emergency contact at once (warn them first).
8. **"Good morning"** — reads the routine (weather needs internet).
9. **"Idi enti?"** — with any app open, it reads the screen back.
10. **Screen off** — turn the screen off, wait a minute, say "The Structure".
    It should still wake. If it stops waking after a while, re-check
    battery Unrestricted (step 2 above).
11. **Reboot** — after a restart, the listener should come back on its own
    (only if you tapped "Mark setup done").
12. **Notifications** — send yourself a WhatsApp message from another
    phone, then say "The Structure" → "Notifications chaduvu". It should read
    it aloud. Then "WhatsApp lo reply hello" — the reply should arrive.
13. **JARVIS dashboard** — JARVIS tab, tap "Run Inbox Brief" and
    "Plan Tomorrow". Both save a markdown file in the vault and show up
    under "Recent vault outputs".

---

## Voice commands (fast local path — no brain wait)

| Say | What happens |
|---|---|
| "The Structure" | Wake (then voice check, then passcode) |
| "WhatsApp open cheyyi" / "<app> open cheyyi" | Opens the app |
| "Type cheyyi" | Types what you dictate, with suggestions |
| "Call Raju" / "Message Raju ..." | Reads back, sends/calls after your "yes" |
| "WhatsApp lo Raju ki ..." | WhatsApp message, same confirmation |
| "Notifications chaduvu" / "Ye messages vachayi" | Reads the latest notifications aloud |
| "WhatsApp lo Raju ki reply hello" | Replies to Raju's WhatsApp message by voice |
| "Reply hello" | Replies to the latest replyable notification |
| "Idi enti?" | Reads the current screen aloud |
| "Good morning" | Routine: weather + schedule + NJK status |
| "Work mode" | Silences the phone, opens the SAB checklist |
| "Help" | Calls your emergency contact at once |
| "Back" / "Home" / "Lock" | Navigation / lock the phone |
| "Scroll cheyyi" / "Scroll up" | Scrolls the screen |
| "Volume tagginchu" / "Silent cheyyi" | Volume / do-not-disturb |
| "Time enti?" / "Weather enti?" | Time, date, weather (weather needs internet) |
| "Routine create cheyyi" | Builds a routine by voice, step by step |
| "Run inbox brief" / "Run plan tomorrow" | Runs the built-in JARVIS skill |
| "Stop" / "Aapu" | Stops the running skill, speech and local brain |
| Anything else | Falls back to the brain for an answer |

Chat (in the app) goes to the brain for everything.

---

## Honest limits (read this before judging it)

- **No power off / restart.** A normal app cannot power off or restart
  the phone — Android does not allow it.
- **No direct toggle of mobile data, airplane mode, hotspot or
  location.** A normal app cannot flip those switches; the commands open
  the exact Settings panel and say so.
- **Alarm and timer need a tap to save.** The Clock app opens pre-filled
  with your alarm/timer — tap Save/Start there.
- **SMS, calls, messages and uninstalls need voice confirmation.** The
  app reads the message/call back first and only sends after your "yes";
  uninstall opens Android's own uninstall screen (tap OK there), and
  The Structure itself can never be uninstalled this way.
- **No system dark mode toggle** (needs WRITE_SECURE_SETTINGS, a
  signature permission a normal app cannot hold) and **no closing the
  current app** (Back/Home are not Close).
- **Notification access needs a manual enable.** Setup step 11 (or
  Settings) opens the Android notification-access screen; the warning
  there is normal. Replies use the notification's own reply button, so
  they work where the messaging app offers one (WhatsApp, Telegram,
  SMS apps). Notifications are kept in memory only — never saved,
  never uploaded.
- **The brain is slow.** Gemma 3 4B on a phone CPU answers in a few
  seconds per reply. Voice commands never wait on it; only chat does.
- **Speech recognition is English (Tanglish).** A Telugu speech model
  exists (vosk-model-small-te-0.42) but its published word error rate
  is ~88% — effectively unusable — so the app listens in English and
  you speak Tanglish. The word "the" is often mumbled or dropped in
  speech, so the app also answers to "da structure" and the bare word
  "structure". Full listening is the recommended wake mode.
- **Voice verification is similarity matching, not a security proof.**
  A very good recording of your voice could fool it. The passcode gate
  is the real lock — that is why both exist.
- **Pattern unlock is device-dependent.** PIN and password unlock are
  the reliable paths; pattern works only if the device exposes the
  pattern view. If it fails, unlock by hand.
- **Screen-off listening needs the service running + battery
  Unrestricted.** Android may still kill it under heavy memory
  pressure — reopen the app to restart it.
- **The voice you hear is the system TTS voice**, not your cloned voice.
- **No calendar is connected**, so Plan Tomorrow never pretends to know
  calendar events — it only uses vault notes and saved routines.
- **No in-app editor for wiki notes** — a note is a .md file in the
  vault folder. **The vault does not sync** to a laptop Obsidian vault.
- **First run needs internet once** for the two small model downloads.
  Weather and NJK status in routines need internet each time.
- **The model is never in the APK.** If you uninstall the app, import
  the model again — the .gguf in Downloads stays put.

---

## Project layout

```
the-structure-/
├── .github/workflows/android.yml   # GitHub Actions: builds + verifies the APK
├── app/build.gradle.kts            # AGP 8.8.2, Kotlin 2.0.21, NDK 27.2.12479018
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── cpp/
│   │   ├── CMakeLists.txt          # FetchContent llama.cpp v1.1.0 (ggml-org)
│   │   └── llama_jni.cpp           # JNI bridge (batch_ext API, no deprecated calls)
│   └── java/com/heygobi/app/
│       ├── HeyGobiApp.kt           # Application + singletons
│       ├── jarvis/                 # Skill, Vault, JarvisRunner (JARVIS OS)
│       ├── brain/                  # LlamaBridge (JNI), ChatRepository, SystemPrompt
│       ├── audio/                  # AudioCapture, MelFeatures, VoskManager, TtsEngine
│       ├── voice/                  # WakeWordService, CommandEngine, SpeakerVerifier,
│       │                           # VoiceEnrollment, VoiceIO, SessionState, SuggestionEngine
│       ├── notifications/          # GobiNotificationListenerService (read + reply)
│       ├── control/                # GobiAccessibilityService, ScreenLockUnlocker, AppLauncher
│       ├── security/               # SecureStore (encrypted), PasscodeManager
│       ├── service/                # BootReceiver, ReminderReceiver
│       ├── data/                   # Room: chat, routines, command log
│       └── ui/                     # MainActivity, Chat/Setup/Settings screens,
│                                   # PasscodeActivity, ModelImportActivity, Theme,
│                                   # JarvisDashboardScreen
└── README.md
```

## Building locally (optional)

```bash
export JAVA_HOME=~/jdk-21
./gradlew assembleDebug
```

The llama.cpp native build takes 10–20 minutes on a small machine.
GitHub Actions is the canonical build path — the workflow verifies the
APK contains `lib/arm64-v8a/libheygobi.so` with llama symbols and fails
otherwise.

**Note on this VM:** the Gradle daemon cannot run in this particular
development VM (it starts, then the client-daemon handshake fails and
the daemon exits — verified across Gradle 8.2.1 and 8.11.1, all heap
sizes, both daemon modes). That is an environment limitation, not a
code problem, and it does not affect GitHub Actions.

---

## Privacy

Everything runs on the phone. No cloud database — history, voiceprint,
passcode, settings and notifications live on the phone only. API keys
(Groq, Gemini) are pasted in the app's own Settings and stored encrypted
on-device; they are never sent anywhere except to the provider you chose
when you ask a chat question. Nothing else is ever uploaded.
