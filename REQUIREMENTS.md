# Korvy – requirements (source of truth)

Name: **Korvy** ("KOR-vee"), chosen 2026-11-23; store and About name "Korvy Launcher". Wake word "Hey Korvy".
Domain korvy.app; GitHub org `korvy-app`. Trademark and launch steps: `docs/KORVY_SETUP_PROGRESS.md`. Owner decisions are recorded here; read this first.

## Values, in priority order
1. **Privacy**: nothing leaves the phone unless the user asks (a web search). No accounts.
2. **Performance**: the home screen must feel instant on mid-range and older phones (test device: Pixel 4a).
3. **Clean and modern**: nice animations, but never at the cost of performance.
4. **Less LLM**: plain code wherever it works; the model only where language is messy.

## Background images
- Custom background from the user's photos (Android photo picker, no storage permission). Images are copied
  and scaled to the screen size once, so drawing them is cheap.
- **Slideshow (toggle):** rotate through chosen images with a smooth crossfade; interval setting; shuffle.
  Implemented as the app's own live wallpaper so the transition is smooth and also covers the lock screen
  where the phone allows. Pauses when the screen is off or in battery saver. Off by default on low-tier phones.

## Home-screen grid
- A grid of app icons between the clock and the suggestion row (4 × 5 for now; size setting later). Stored as
  `core/HomeGrid` in DataStore; hidden apps are removed from it (the layout is not encrypted, so no hidden app's
  key may stay there) and uninstalled apps drop out.
- One gesture per touch on any app icon (`ui/Drag.kt` → `appGestures`): **tap** opens; **hold** shows the menu;
  **hold and move** drags (the menu closes). Icons claim their touch, so holding an icon never also opens
  Settings; holding empty home space does. Swiping up opens the app list even when the swipe starts on an icon.
- Drag from the app list, search results or suggestions onto the grid (the list fades but keeps the gesture);
  drag within the grid to move (an occupied target swaps; from the list, the occupant moves to the nearest
  free cell); drag to "Remove from home" at the top. Menu: Add to home / Remove from home.
- **Widgets live in the grid (owner request 2026-11-26).** A widget is full width and 1–3 rows high
  (`HomeGrid.widgets`, saved as "#id=page.row.rows"). Hold it for the menu (Small / Medium / Large, Add another
  widget, Remove); hold and move to drag it to any row or page (edge turns the page, "Remove from home" target).
  Apps and folders under it move to the nearest free cells (a new page if needed); another widget in the way swaps
  when it fits. New widgets take the first free rows; widgets from the old stack above the grid move into the top
  rows of page 1 once. The clock and search bar stay fixed. Tests: HomeWidgetsTest.
- **Home pages (owner request 2026-11-24, built 2026-11-25).** The icon grid swipes left/right between pages
  (`core/HomeGrid.pages`; cells number on across pages; "4x5x3" when saved, old layouts load as one page). The
  clock, widgets, suggestions and search bar stay fixed; page dots under the grid. While dragging an icon an extra
  empty page waits on the right (hollow dot); holding the icon near the left/right edge for ~0.65 s turns the page.
  "Add to home" uses the first free cell on any page, or opens a new page (max 10). Empty pages close by
  themselves. Home pressed on the home screen goes back to the first page; coming back from an app keeps the page.
  **Parallax:** the user's own picture is shown 10% larger and slides as the pages are swiped; with the phone's
  wallpaper, Android gets `setWallpaperOffsets` so scrolling wallpapers follow. No parallax with animations off.

## Online features (decided 2026-11-22)
- One app (owner's choice). Android can't make INTERNET a runtime permission, so: **online features are off by
  default**; all network access goes through one gate class that refuses while they're off; each source
  (model downloads, weather, news, stocks, web search) has its own switch in Settings showing where it
  connects. GrapheneOS users can also block network for the app at the OS level. Settings and the tour say so.
- The assistant runs on **llama.cpp** (owner's choice), so it works in the F-Droid build too.

## Assistant implementation (0.3.0)
- **Engine:** llama.cpp as a git submodule at `app/src/main/cpp/llama.cpp`, pinned to release **b12634**; our JNI
  bridge is `app/src/main/cpp/assistant_jni.cpp` (load, complete with optional GBNF grammar, stop, unload).
  arm64 only; ggml picks the best CPU variant at runtime (`GGML_BACKEND_DL` + `GGML_CPU_ALL_VARIANTS`, so
  `jniLibs.useLegacyPackaging = true`). NDK 30.0.16248370, CMake 4.1.2. The APK grew from ~2 MB to ~11 MB.
- **Separate process:** `AssistantService` runs in `:assistant`; `AssistantClient` binds on use and unbinds after
  2 min idle; the service frees the model and kills its process on unbind. The launcher never holds a model.
- **Order of handling a request (less LLM):** `Calc` (maths, always code: small models get arithmetic wrong) →
  `AgentCore.quickParse` (open app, timer, weather, news, stock, dial, search) → the model, which may only output
  `{"action": …, "arg": …}` (grammar-constrained; few-shot examples; `enable_thinking=false`). Tools format results
  in code (`assistant/Tools.kt`); no second model pass. Hidden apps are never offered to it.
- **Models:** `assistant/Models.kt` catalog (Qwen 2.5 0.5B/1.5B/3B, Llama 3.2 1B/3B, Gemma 3 1B/4B, SmolLM2 1.7B,
  Phi 3.5 mini; Q4_K_M GGUF from Hugging Face, sizes and SHA-256 recorded). Private storage, resumable downloads,
  checksum verified, Wi-Fi only unless allowed, RAM warning per model. Downloads run in `ModelDownloadService`, a
  foreground service (type dataSync) with a progress notification and Pause, holding a Wi-Fi lock and partial wake
  lock only while running; dropped connections retry with backoff (2–60 s, 6 tries without progress) and resume.
- **Personality:** `agent.md` in private storage (`assistant/Personality.kt`), presets, size meter; rules come
  after it in the system prompt so it can't override them.
- **Online sources** (`platform/Net.kt`, https only, host allow-list per source, redirects re-checked):
  Model downloads (huggingface.co, hf.co), Weather (Open-Meteo), News (NPR, BBC RSS), Stocks (Yahoo Finance
  public chart API: the only keyless quote source that worked; Stooq and Nasdaq failed), Quick answers
  (DuckDuckGo instant answers), Web search suggestions (DuckDuckGo autocomplete, **opt-in** even when online is on).
- Android's ICU regex differs from the desktop JVM (e.g. a bare `}` is an error on Android): regexes in `core/`
  must be checked on a device, not only by unit tests.

## Power button and voice (0.4.0)
- **Power button:** `AssistActivity` answers `android.intent.action.ASSIST`, which qualifies the app for Android's
  Digital assistant role (verified on Android 13). The user picks it in Default apps → Digital assistant app
  (Settings → Assistant shows the steps and a button); on Pixels the power button must also be set to
  "Digital assistant" under Gestures. The panel is a see-through activity in its own task (not in Recents) that
  slides up over the current app, shares the conversation (`assistant/AssistantController`, app-wide in
  `LauncherApp`), closes itself when a request opens an app or page, and can expand to the full assistant screen.
- **Voice input:** `assistant/VoiceInput` uses `SpeechRecognizer.createOnDeviceSpeechRecognizer` only (Android 12+);
  no online fallback, ever. Mic permission is asked on first use. Starts automatically when opened by the power
  button (setting). The mic is on only while listening (Android shows its indicator).
- **Spoken replies:** `assistant/Speaker` wraps Android TextToSpeech (any installed engine); Settings → Assistant →
  Voice: speak Always / When I speak to it (default) / Never, engine, voice (offline voices by default), speed,
  pitch, test. Model answers are spoken sentence by sentence as they stream (`core/SentenceSplitter`).
- Later: bundled open-source recognizer (whisper.cpp / Moonshine) and voices (Piper), wake word.

## Actions in other apps and contacts (0.6.0)
- Actions: **text** ("recipient: message"), **call**, **ride** (Uber universal link with the destination filled in;
  Lyft opens with the destination copied, since its link needs coordinates), **navigate** (`geo:` intent, any maps
  app). Plain-code parsing covers "text Alex saying…", "text mom I'm late" (name split against contacts:
  `core/TextArgs`), "call…", "get me an uber to…", "directions to…".
- **Nothing is sent, called or booked without a confirmation card** in the chat (Send / Call / Open, Cancel; the
  message is editable). Confirming hands off to the user's own app (Messages, dialer, Uber), where they send / call /
  book. No SMS or call permissions.
- **Contacts** (READ_CONTACTS) are optional and asked for only when first needed ("Allow contacts" on the card, or
  Settings → Privacy → Contacts). Without them: Android's contact picker for just one person. Lookups run in code on
  the phone (`assistant/Contacts`); the model only ever outputs the name the user said, never sees contacts.
- **Contacts in search** (switch, on once access is granted): matching people with Text and Call buttons.

## People shortcuts and app choices (0.8.0)
- **People shortcuts** (`assistant/PeopleShortcuts`, encrypted `people.bin` via `platform/SecureFile`, never backed
  up, never given to the model): "Jen" → one particular Jennifer, nicknames like "wife". Resolution order: shortcut
  → Android Nickname field → contact names. Several matches → a "Which Jen?" card with photos and "Always use this
  person for 'Jen'" (ticked by default) that saves a shortcut. Settings → Assistant → People shortcuts to add/remove.
- **Apps the assistant uses** (`platform/AppChoices`): per task (texting, calls, maps, rides, music, web, email) the
  installed apps that can do it; the choice is applied with `setPackage` and told to the model in the system prompt.
- New actions: **play** (MEDIA_PLAY_FROM_SEARCH to the chosen music app) and **help** ("what can you do?").
- Also: contact photos (thumbnail or initial), news headlines link to their articles, spoken replies include the
  details (`core/Speech`: no "Source:" lines, "·" as a pause, degrees/percent spelled out), weather never repeats a
  place name ("New York, New York" → "New York") and speaks only the city, optional approximate location for weather
  (ACCESS_COARSE_LOCATION, asked from a card, rounded to ~1 km, LocationManager, no Play services).

## Notebook: teaching the assistant (0.10.0)
- One encrypted `notebook.md` (`core/Notebook`, `assistant/NotebookStore`), editable in Settings → Assistant → Notebook,
  capped at 4,000 characters with a size meter and Tidy (dedupe). Never backed up.
- Taught by talking (`core/Lesson`, plain code): "remember …" (note), "when I say X, do A and B / then C" (phrase:
  steps are ordinary requests run in order, each with its own reply, confirmation cards still apply), "when I say X
  I mean Y" (Y a contact → encrypted people shortcut; an app → phrase "open Y"; else a note), "forget …",
  "what do you remember?". The model can propose a note (`remember` action) but it always shows a Save card.
- Phrases never reach the model. Notes do, but only those relevant to the question (shared words, then newest),
  at most ~600 characters, and they're sent with the question, not in the system prompt, so the cached prompt
  prefix stays the same and answers don't slow down as the notebook grows.

## Search
- Ranking (`core/AppSearch.kt`): exact > starts with > a word starts with > initials ("gm" → Google Maps) >
  contains > **typo match** > letters in order. Accents and case are ignored.
- Typos: Damerau–Levenshtein distance (a swap of neighbouring letters counts as one) against the start of the
  name and of each word. Allowed mistakes: 0 for queries under 4 letters, 1 for 4–6, 2 for 7+.

- **Autocomplete:** the rest of the top app's name shows greyed after the cursor (`core/Completion`, only when the
  name starts with the typed text); the → button accepts it. Maths typed in search shows its result (`core/Calc`).
  With the opt-in "Web search suggestions" source, DuckDuckGo suggestions appear under the apps (debounced 250 ms).

## Device stats (Settings → Device stats)
- This app: CPU share, memory, frames drawn per second and dropped frames (FrameMetrics; a frame is dropped
  past twice the refresh budget, the AndroidX JankStats rule), with a "smoothness test" animation because an
  idle screen draws nothing.
- Phone: RAM used/total, core count and current speed per core, battery level, drain/charging current, power,
  voltage, temperature, thermal state and headroom. Read live every second while open; nothing is stored.
- Later: the same as a small **overlay** on top of other apps (needs the "display over other apps" permission).

## Distribution and money
- Open source, **GPLv3**, on GitHub. Name and logo trademarked so forks can't impersonate it.
- Public promise: never sold to an ad-tech or data company.
- **Play** build: free download, **$4.99 one-time Pro unlock** (Play Billing; local prices per country, launch sale).
- **F-Droid / GitHub** build: everything unlocked, **no Google code at all**, donation link.

## Telemetry
- **None.** No analytics, no crash reporting, and no server run by the developer (nothing for the app to
  contact, and nothing for anyone to attack). Play Console's Android vitals (collected by Android itself, no code in the app) is the only crash
  signal.
- Feedback: GitHub Issues, a "Report a problem" button that opens a pre-filled email, a Play beta channel.
- Maybe later: opt-in, anonymous reporting to a third-party privacy-focused service. Not in v1.

## Home screen and search
- Home screen, app drawer, type-to-search, gestures, widgets.
- Search order: apps, contacts, settings, calculator (all local), then the web.
- Web search engine is the user's choice: DuckDuckGo (opens results), Brave Search, others.

## Suggested apps (time and day patterns)
- A local database of app launches (app, hour, day of week; later optional signals such as headphones or
  charging). Plain scoring code, not the language model: frequency weighted by time-of-day and weekday
  closeness, with older launches fading out. The assistant can use it to answer "what do I usually open now?".
- Shown as a small, fast suggestion row. Hidden apps are never recorded or suggested.
- Stored only on the device, excluded from backups. "Forget history" button and per-app "never suggest".
- Launches from inside the launcher need no permission; counting launches from elsewhere would need Usage Access,
  which stays optional.

## Hidden apps
- **Level 1 – Hide:** removed from home, drawer, search, suggestions, widgets, the assistant's view and any logs.
  Reachable from Settings → Hidden apps (optionally by typing the exact name).
- **Level 2 – Hide and lock:** the hidden list and launching those apps need fingerprint, face or the phone PIN
  (AndroidX BiometricPrompt, not Play services).
- The hidden list is stored on the device, encrypted, and excluded from backups.
- Nothing outside the locked/hidden screens reveals that hidden apps exist: no counts or badges (Settings shows
  only "Hidden apps", never how many).
- The app says plainly that hiding only applies in this launcher (apps still show in Android Settings).
- Later: Android 15+ Private Space support (check the permission requirements first).

## On-device assistant (optional, off by default)
- Default: **None**. The launcher is fully usable without it.
- User chooses a model: Gemma (Google), Qwen, Llama, Phi, SmolLM, others. Each shows maker, size, license and
  memory needed. Warn when the phone has too little memory.
- Engine: llama.cpp (one engine for all models); optionally Google LiteRT-LM for speed on new phones.
- Downloads: Wi-Fi only by default, checksum verified, one-tap delete.
- Runs entirely on the phone; prompts are never sent anywhere.
- **Personality: `agent.md`**, editable in the app.
  - Built-in presets (e.g. Concise, Friendly, Playful); import and export.
  - Length limit: small models are slowed by long prompts, so the editor shows a size meter.
  - Fixed rules the personality can't override: ask before sending messages, calling, or changing settings;
    never see hidden apps.
- Jobs: plain-language commands (text, call, timers, open apps, settings toggles), smart search, notification
  summaries. Not: live facts (use web search), booking or acting on websites.

## Voice
- **Ways to start listening:** mic button; **holding the power button** (the app registers as the phone's digital
  assistant, and the user picks it in Settings → Default apps → Digital assistant; works where the phone maker
  routes the power-button hold to the default assistant, e.g. Pixels); and an optional **wake word**.
- **Wake word (opt-in, off by default):** the app's name or a word the user picks (e.g. "Phone"). Runs on a tiny
  open-source keyword model (e.g. openWakeWord), never the big model. Android requires an ongoing notification
  and shows the green mic indicator while it listens; costs some battery; pause it in battery saver. Words must
  be distinctive (3 syllables), so plain words like "Phone" will trigger falsely more often; the app warns.
- **Speech input** (microphone), user's choice:
  - Bundled open-source on-device recognizer (e.g. whisper.cpp or Moonshine; Vosk for older phones).
  - Or the phone's own on-device recognizer.
  - Nothing is sent to a server; the microphone is only on while the user is holding or tapping the mic button.
- **Speech output** for the assistant's replies, user's choice of engine and **voice**:
  - Bundled open-source neural voices (e.g. Piper, many voices and languages; Kokoro for higher quality on
    fast phones), downloaded on demand.
  - Or the phone's own text-to-speech engine and any voice installed there.
  - Speak sentence by sentence as the reply is generated, so speech starts quickly.
  - Speed and pitch settings; a mute button.

## Performance rules
- **Device tiers** chosen on first run: RAM, CPU core count and speed, Android version, Android's performance
  class. Low tier (e.g. under 4 GB RAM, fewer than 6 cores, or Android older than 10) defaults animations, the
  wallpaper slideshow and the wake word to **off**. Every one is a user toggle in Settings.
- Cold start to a usable home screen: target under 300 ms on the Pixel 4a. Baseline profiles from day one.
- Animations at the display's refresh rate (60/90/120 Hz); spring-based motion; follow Android's
  "Remove animations" setting; lighter effects (no heavy blur) on low-end phones.
- **AI and voice run in a separate process** that is only started when used and stopped after idle, so the
  launcher itself stays small in memory and Android doesn't kill and redraw the home screen.
- Models are never loaded at launch. Benchmarks for startup, scrolling and search on every release.

## Engineering (same choices as Piano Notes)
- Kotlin + Jetpack Compose, Material 3; minSdk 26, targetSdk/compileSdk 37; AGP 9.5, Gradle 9.8, JDK 17 target
  (build with `JAVA_HOME=$(/usr/libexec/java_home -v 20)`).
- Package `app.korvy.launcher` (renamed from the placeholder `com.hiddenoutlier.launcher` before any release; it can't change after the first
  Play upload). Flavours: `play` and `foss` (`.foss` suffix). Debug builds add `.debug`, so all can coexist.
- No Google Play services, Firebase, analytics or network libraries. The app has **no INTERNET permission**.
- Storage: DataStore (settings), plain SQLite (`usage.db`, launch history), Keystore-encrypted file
  (`privacy.bin`, hidden apps). `allowBackup=false` and data-extraction rules exclude everything.
- Code map: `core/` pure logic with unit tests (Suggest, AppSearch, DeviceTier); `data/` stores and the app
  list (LauncherApps); `platform/` Android services (Auth, Device, Stats); `ui/` Compose screens.

## Test on a phone
- Unit tests: `./gradlew testPlayDebugUnitTest`. Each change must build and pass them; new logic gets tests.
- Try it: `./gradlew installPlayDebug` on a test phone (see `CLAUDE.local.md` for the owner's devices).
- **Performance must be judged on release builds** (debug Compose is several times slower):
  `./scripts/publish-test.sh` builds the optimised APK and copies it to a file share on the owner's network
  (set in `local.properties`, never committed). On a phone: open the share with a file manager that speaks SMB
  (e.g. Material Files: Add storage → SMB server), tap `launcher-play-latest.apk`, allow installs from that app.
- Measured 2026-11-22, Pixel 4a, release APK (2.1 MB): cold start 417 ms (target < 300 ms; baseline profiles
  next). Debug build: 1.7 s.

## Startup profile (0.6.1)
- `:baselineprofile` module (androidx.baselineprofile 1.6.0-alpha02; 1.5.0 registers no tasks with AGP 9.5):
  `BaselineProfileGenerator` records startup + app list + search; `StartupBenchmark` measures cold start.
- Regenerate after big UI changes: `./gradlew :app:generateBaselineProfile
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` (phone connected, Android 13+, unlocked).
  It writes `app/src/main/generated/baselineProfiles/{baseline,startup}-prof.txt`; `dexLayoutOptimization = true`
  makes R8 put startup code first in the dex files. Afterwards uninstall `.foss` and `.baselineprofile` from the
  phone and set the launcher as home again (reinstalling resets it). **The runs clear the app's data** on that phone
  (settings, downloaded models and voices), so use a test phone.
- Measured on the Pixel 4a (time to first frame, cold, 8 runs): 348 ms median without, **312 ms with** the profile.

## Status / log
- 2027-01-01: **Freeze (ANR) fixes and private crash reports** (from the Play vitals review; user-perceived ANR
  rate on 0.19.8 was 0.7–1.4%, over Play's 0.47% line). Main-thread calls into other processes moved off it: widget
  size is only sent when it changes (`ui/Widgets.kt`, Gionee P61 ANR); widget provider info is cached and looked up on
  IO (`data/Widgets.info`, Galaxy A06 ANR), widget clean-up at start runs on a background thread; Voice settings reads
  the TTS voice list on IO and only once the engine is ready (itel A50 ANR; the wait loop never stopped early);
  the grid's screen size is read off the main thread (Android 10 lock, Gionee P61 ANR).
  **Phantom widget hold fixed:** a quick swipe that started on a widget fired its long-press 0.4 s later
  (onInterceptTouchEvent stops seeing events once no child takes the touch), briefly holding the pages. Now cancelled
  in `WidgetView.dispatchTouchEvent`. Found with the new breadcrumbs; likely behind "stuck on page 5" reports.
  **Private crash reports** (owner decision; Play vitals can't carry breadcrumbs and strips exception messages, and
  Crashlytics would break the privacy promise): `core/Breadcrumbs` (ring of 60, never app names or typed text) and
  `platform/CrashLog` (main process only). Crashes write a report with the stack and breadcrumbs, then go on to
  Android as before. Android 11+: at the next start, ANRs and native crashes from ApplicationExitInfo become reports
  (main-thread trace, previous run's breadcrumbs, 128-byte process state summary). Newest 3 kept. Settings → Help →
  Crash reports shows the full text; Send by email (support address, user picks the app) or Delete. Nothing is sent
  automatically. Verified on the 4a: forced crash (am crash) and freeze (SIGSTOP + taps → ANR dialog) both reported
  with breadcrumbs; dialog, share sheet and delete work; 6 fast swipes over a widget no longer log a hold.
  Released as **0.19.14** (versionCode 54) on internal, alpha and production (100%, in review) and GitHub FOSS;
  release APK launch-checked on the 4a (537 ms, no crash). Replied to François's review (page 5 stuck, French).
- 2026-12-31: **Liquid glass style** (Settings → Look and feel → Liquid glass, off by default; asked for by a user by
  email). Panels become see-through frosted glass with a bright rim (`Modifier.panel` / `Glass` in ui/Theme.kt): the
  home search bar, the set-as-home card, folder icons, the open-folder panel and the drawer's search field. Behind the
  app drawer and open folders the background blurs: the system wallpaper through Android 12's cross-window blur
  (ui/Backdrop.kt, `Window.setBackgroundBlurRadius`, follows the system's blur on/off switch), our own background
  pictures with a RenderEffect blur, and the home screen itself behind an open folder. Not on low-end phones
  (performance rules: no heavy blur), and where there is no blur the drawer and folder keep darker, solid fills so
  text stays readable. Checked on the Pixel 4a (Android 13, which has no cross-window blur): picture blur, folder
  over blurred home, the no-blur fallback; unit tests pass, no crashes. On the Pixel 9 Pro the wallpaper blur first
  did nothing: `Window.setBackgroundBlurRadius` only works on translucent windows (the launcher's is opaque), and
  blur-behind with a dim of 0 leaves SurfaceFlinger's dim layer "invisible" so it skips the blur. Fixed with
  FLAG_BLUR_BEHIND + FLAG_DIM_BEHIND at dimAmount 0.01; verified on the 9 Pro (wallpaper blurred behind the drawer,
  cleared on close, no crash; debug build uninstalled after). Released as 0.19.13 (versionCode 53).
  Play listing (all 8): two captioned Liquid glass screenshots per language (1b_glass, 1c_glass_home; made with
  scripts/store_shot.py from 4a captures over a generated abstract picture, demo-mode status bar) and a Liquid glass
  bullet in the full description, which also names the English term in the translations so the search finds it.
  play_upload.py `listing` now uploads each translated folder's own screenshots.
- 2026-12-30: **Release 0.19.12 (versionCode 52)**: the pager-freeze / drawer-on-sideways-swipe fix (below), to all 3
  Play tracks at 100% + GitHub FOSS. Notes in five languages repeat the recent changes (stacks, hide search bar,
  drawer flick, reachable pages, resize fix) with the new fix first. Release APK launch-checked on the 4a (474 ms, crash:0).
- 2026-12-30: **Fix: home pages stop swiping (and holds/swipes open Settings then the drawer).** Owner's screen
  recording (with touch dots): on page 2 of 3, sideways swipes never turned the page, and holds opened Settings
  followed by the app drawer; reached by playing with a widget (also seen on older versions). Cause: holding a widget
  sets `DragController.holding`, which disables the home pager (so a sideways drag reaches the widget). Only the
  widget's release callback cleared it, and when the finger lifted with no move after the long-press, `WidgetView`
  intercepted that lift (the child got a cancel, `onTouchEvent` never saw it), so `onRelease` never ran and the
  pager stayed frozen for good. With the pager frozen nothing consumed sideways swipes, so the 0.19.9 flick detector
  read their upward drift as a drawer flick. Fixes: (1) `WidgetView` ends the hold on an intercepted lift/cancel and
  on detach; (2) safety net: every fresh first touch on home clears any stale hold or drag (Initial pass);
  (3) closing the widget menu (dismiss or item) ends the hold; (4) the drawer swipe ignores mostly-sideways gestures;
  (5) once a hold opens Settings, the rest of that touch is consumed so it can't also open the drawer. Reproduced on
  the Pixel 4a before the fix (hold widget, lift without moving, close menu: three swipes, page never changed) and
  verified after: pages swipe both ways, drifting sideways swipe turns the page without the drawer, swipe-up and quick
  flick still open the drawer, hold-empty-then-move opens Settings only, widget menu, stack swipe and widget drag
  (stack moved row 0→3) all work; crash:0. Unit tests pass. Released in 0.19.12.
- 2026-12-29: **Release 0.19.11 (versionCode 51): widget stacks**, to all 3 Play tracks at 100% + GitHub FOSS. As the
  owner asked, the notes list every recent change (widget stacks, hide-search-bar option, drawer flick, reachable
  home pages, widget-resize fix), in all five languages (`fastlane/metadata/android/*/changelogs/51.txt`); 0.19.10's
  Play notes had gone out in English only. `play_upload.py upload` now takes `--notes-dir` (per-language notes from
  the fastlane changelogs, mapped to all 8 Play listing languages) and a comma-separated `--track`
  (internal,alpha,production in one edit). The three new strings (home_search_bar, its description, remove_from_stack)
  are now translated (de/es/fr/pt-BR). Release APK launch-checked on the Pixel 4a (597 ms, crash:0).
- 2026-12-29: **Widget stacks (François's review request) — built, not yet released.** Several widgets can share one
  home slot and show one at a time. **Create:** drag one home-screen widget onto another (mirrors app folders).
  **Switch:** horizontal swipe within the stack, with a dots indicator; the stack consumes the swipe, so home
  pages still change by swiping elsewhere. Model in `HomeGrid.stacks` (all members share one `WidgetPlace`; move,
  resize and remove act on the whole stack); `stackWidget`/`unstackWidget`/`moveWidgetTo`, stack-aware
  `resizeWidget`/`removeWidget`, and compact/resized/serialize-parse round-trip. UI: a `HorizontalPager` per stack
  in `GridPage` + dots; `placeOnHome` routes a widget dropped onto another to `stackWidget`; widget menu gains
  "Remove from stack". Unit tests cover create/add-third/move/resize/remove/unstack/serialize/resize-grid. Verified
  on the Pixel 4a: drag-to-create, swipe between members (home page unchanged), unstack, resize menu; crash:0.
- 2026-12-29: **Review-reply follow-ups + support email.** Replied to all three Play reviews (fr/es/pt); the es reply
  (Nixon) was updated once 0.19.10 shipped to say the hide-search-bar option is done. A support email (pt) asked for
  a more minimalist home and lower RAM use — answered with the new hide-bar option, animations-off and
  assistant-off (on-demand, separate process) tips. Backlog from it: a one-tap "Minimal home" preset and a "Lite
  mode". Android vitals checked: v47/v48 at 0.00% crashes for 5+ days; ANR ~0.7–0.9% (device-specific); healthy.
- 2026-12-29: **Release 0.19.10 (versionCode 50).** Ships the hide-home-search-bar option (below) on top of the
  0.19.9 bug fixes. Because 0.19.10 was submitted while 0.19.9 was still in review (so 0.19.9 never reaches
  production users), the 0.19.10 store/GitHub notes **combine** both: the three bug fixes *and* the new option,
  so the fixes aren't lost. All 3 Play tracks at 100% + GitHub FOSS release.
- 2026-12-29: **Optional: hide the home-screen search bar (Nixon's review suggestion), for the next release.**
  New setting **"Search bar on the home screen"** (Settings → Home screen, default **on** so nothing changes for
  existing users). When off, the bottom bar (search + assistant + settings gear) is removed from the home screen;
  search moves to the app drawer, Settings stays reachable via long-press on the home screen, and — when the
  assistant (Pro) is enabled — the assistant becomes a one-tap ✨ in the drawer's search field (trailing icon,
  opens the assistant with an empty prompt). `Settings.homeSearchBar` flag + `setHomeSearchBar`; Home.kt gates the
  bottom Row on `showSearchBar`; Drawer.kt adds the ✨ trailing icon when `onAsk != null` and the field is empty.
  No new core logic, so no new unit test; existing suite passes. Verified on the Pixel 4a: toggling off hides the
  bar (widgets intact), drawer still opens on a flick and shows the ✨ which opens the assistant, long-press-home
  opens Settings; crash:0. Not released yet (will ride the next version bump). Shipped 0.19.9 already covers the
  three review bugs.
- 2026-12-29: **Drawer-swipe sensitivity fix + release 0.19.9 (versionCode 49).** The swipe-up-to-open-the-drawer
  gesture is now velocity-aware: a quick upward flick opens the drawer once it passes a small 12dp gate and
  exceeds ~500dp/s, and the deliberate-drag distance threshold dropped from 60dp to 48dp. Uses a `VelocityTracker`
  in `Home.kt`; on finger-lift before the distance threshold it checks the fling velocity. Verified on the
  Pixel 4a: a ~110px fast flick (previously ignored — needed ~200px) opens the drawer; a slow/medium short drag
  stays home; long-press-empty-for-Settings unchanged; crash:0. This 0.19.9 release bundles the three review bug
  fixes: widget-resize vanish, home-page discoverability, and drawer sensitivity.
- 2026-12-29: **Home pages discoverable (fix for the "can't reach pages 2/3" report).** Two changes: (1) the
  home always keeps one empty page past the last that you can swipe to even when idle (its dot shows hollow,
  as the drag-time "new page" already did) — reuses the existing trailing-page machinery, just ungated from
  drag-only; dropping onto it makes it real and a fresh spare appears. (2) A newly added widget lands on the
  page you're *viewing* (`HomeGrid.addWidgetOn(page, …)`, fed by `vm.homePage`) instead of always the first
  free page — so you swipe to a new page and add a widget there. New unit tests (addWidgetOn: viewed page,
  spare-page creation, fallbacks); all pass. Verified on the Pixel 4a: idle 1-page home shows the hollow
  spare dot; adding a widget while viewing the spare page created page 2 and placed it there (grid
  `…|#4=1.0.1`), with a fresh spare after; crash:0. Not yet released. Drawer-swipe sensitivity (next):
  reproduced — needs ~200px (~73dp) upward drag and ignores fast flicks; fix would be velocity-aware.
- 2026-12-29: **Play reviews triage.** Three text reviews in the last 7 days (`play_reviews.py`): a 5★ (pt),
  and two with bugs/suggestions. Fixed the confirmed one: **resizing a widget over a neighbour made the
  neighbour vanish** — `placeWidget` swapped the displaced widget into the resized widget's *old* top row,
  which the now-taller footprint still covers, so they overlapped and one was hidden. Now the displaced
  widget is moved to free rows clear of the new footprint (or the resize is refused). Genuine drag-swaps
  between widgets are unchanged. Regression test `resizingOverAnotherWidgetPushesItOutInsteadOfOverlapping`;
  all unit tests pass. Reproduced the "can't swipe to home pages 2/3" report on the Pixel 4a (seeded
  2-page grids via the DataStore): paging works fine on empty pages AND over widgets — swiping over both a
  Calendar month widget and a Chrome-bookmarks ListView still turned the page, so widgets do NOT eat the
  swipe here. Root cause is page *discoverability*: empty pages are auto-compacted away and new pages are
  only made by dragging an item/widget to the right edge mid-drag (no visible "add page" affordance), so a
  user who wants to organise widgets onto pages 2/3 can't easily create them — "can't go to page 2/3"
  because they don't exist for them. Proposed fix: a discoverable way to add/reach a new page. Also open:
  app-drawer swipe feels insensitive (60dp threshold), and feature requests (widget stacks, aesthetics).
- 2026-12-23: Vitals check with the new `scripts/play_vitals.py` (Play Developer Reporting API, same key). All 11
  crash issues are on versions 45-47 and are covered: `AppRepository.refresh` BadParcelable/DeadSystem (and the
  obfuscated `fh.p` ones) stop at 46 (fixed in 0.19.7); every Compose IllegalArgumentException is
  `CornerBasedShape.createOutline` from the home pager, the folder corner fixed in 0.19.8 (the only computed corner
  in the app). One ANR (v46, Infinix, Android 13, "Input dispatching timed out (No focused window)", main thread idle,
  no app frames): not actionable. No reports on 48 yet (released Dec 22; data lags). No new release needed.
- 2026-12-22: **0.19.8** (code 48): Play (Dec 22) shows no `getActivityList` crashes on 0.19.7. Fixes the remaining
  Compose crash (`CornerBasedShape.createOutline`, IllegalArgumentException, Redmi and Motorola, versions 45–47): a home
  cell shorter than 30 dp (split screen, large display size) gave a negative icon size, so the folder icon got a
  negative corner. `core/homeIconSizeDp` keeps it at zero or above (tested); `FolderIcon` and `AppIcon` draw nothing
  at size 0. Notes in all five languages (0.19.7's went out in English only).
- 2026-12-20: **0.19.7** (code 47): fixes the crashes Play reported on 0.19.5 and 0.19.6 (`DeadSystemException`,
  `BadParcelableException` from `LauncherApps.getActivityList`, on Motorola and Infinix phones). `core/Reloader` retries a
  failed read (0.3, 1, 3, 10 s), then keeps the current list and tries again on the next return home; requests that
  pile up share one read. Unit tests cover it; the exact crash was not reproduced (killing the system process on an
  emulator), so watch Play's crash page for `AppRepository.readApps`.
- 2026-12-18: **0.19.6** (code 46): small Developer options clean-up. Notes repeat the recent changes (sharing, headset
  voice button, memory), as the owner asked.
- 2026-12-15: **0.19.5 released** (code 45): Share Korvy. Unit tests pass; release build launches on the 4a (444 ms, no crash).
- 2026-12-15: **Share Korvy** (owner: start of a referral idea; the reward/thank-you step is not built). Button in
  Settings → About row and on the About screen; Android share sheet with a short localized note + `core/ShareLink`
  (tested): Play build → Play page with `referrer=utm_source=korvy&utm_medium=share` (same for everyone, lets Play
  Console count installs from shares), FOSS → korvy.app. Privacy policy (repo + site) updated. Verified on the 4a
  (release build): sheet opens with the message and link, no crash.
- 2026-12-15: **0.19.4 – smaller bitmaps** (Play's pre-launch report: "BitmapFactory without downsampling"). Coil
  considered and not used (adds size and startup work for three one-off decodes). `core/SampleSize` (tested) picks
  inSampleSize; contact photos are decoded at most 256 px, saved backgrounds at most the screen's long side, and the
  Android 8 background path uses the same helper. Verified on the 4a: a 6000 × 4000 picture added as a background,
  cropped, saved and loaded after a restart (no crash); test picture and background removed afterwards. Contact photos
  not exercised on the 4a (no contacts permission there, and its contacts are real).
- 2026-12-15: **FOSS releases on GitHub (Obtainium).** New FOSS signing key (`korvy-foss`, RSA 4096, CN=Korvy, O=Korvy, cert
  SHA-256 ED:F9:CD:7E:…:F0:74), kept next to the upload key outside the repo; `-PfossRelease` + `scripts/build-foss-release.sh`.
  0.19.3-foss: 12 MB, no Google code (checked), launch-checked on the 4a (474 ms). IzzyOnDroid skipped: its policy rejects
  apps with AI-written code. offa/android-foss needs 6 months of development: submit from 2027-05-22 with F-Droid.
- 2026-12-15: **0.19.3 released** (code 43) to internal, closed (alpha) and production with notes in all 8 listing
  languages; release APK launch-checked on the 4a (394 ms, no crash). Same day: English short description and first line
  now say "launcher" (a cold ASO email pointed out Korvy isn't on page 1 for "private launcher"; ranking is mostly
  installs and ratings, so no keyword stuffing).
- 2026-12-14/15: **Rating note (0.19.3).** Play build only: once ever, after 7 days as the default home app,
  0.8 s after the user goes home from Settings or the assistant (`core/RatePrompt`, tested), Korvy shows its own
  "A note from Korvy's maker" (`ui/RateNote`, 5 languages, owner's wording: one person, spare time, no ads or
  tracking, ratings help people who care about privacy find it). "Rate on Google Play" opens the Play page;
  "Not now" closes it; either way it's marked shown first and never returns. First built with Google's in-app review
  card (`com.google.android.play:review`), replaced the next day: its text can't be changed, and Google advises
  against triggering it from a button. No Google library is used now. Google's rules respected: no "do you like it?"
  first, no hint about stars. About → "Rate Korvy on Google Play" (Play build only). Verified on the 4a (installed with
  installer = Play): note after leaving Settings, button opens the Play page, never shown again. Privacy policy
  updated (site goes with the release). Same day: Play screenshots replaced with captioned ones in 5 languages
  (`fastlane/metadata/android/*/images/phoneScreenshots`, uploaded to all 8 listings) and the demo video added.
- 2026-12-13: **0.19.2 – headset voice button.** Bluetooth headsets and smart glasses send `ACTION_VOICE_COMMAND`
  (double tap / long press), which only Google and Home Assistant answered. The assistant panel now answers it and
  starts listening (again on a second press while open). Verified on an API 33 emulator (the 4a was not connected):
  Android's chooser lists Korvy next to Google; Korvy opens the panel listening; a second press listens again in the
  same panel. Then verified on the owner's Pixel 9 Pro with real smart glasses (double-tap → chooser →
  Korvy → listening; heard the owner; tapping again reused the panel; debug app removed afterwards). Known limits: Korvy listens with the phone's microphone (using the headset's needs Bluetooth voice
  recognition and the Nearby devices permission); with the phone locked the panel shows after unlocking (on purpose:
  the conversation shouldn't show on the lock screen). First release straight to production (also on the internal and closed tracks).
- 2026-12-10: **0.19.1 – long model names.** A tester's custom model (`[ARM-Friendly]-L3-8B-Stheno-v3.2-Q4_0-imat`)
  squeezed the Settings model row and the Assistant title into a one-letter column. The name is now capped in width and
  shortened in the middle (`TextOverflow.MiddleEllipsis`) in both places; the Settings Voice value is capped too, for long
  translations. Verified on the Pixel 9 Pro with a fake custom model in the debug build (debug app removed afterwards).
  F-Droid merge request opened the same day (see docs/KORVY_SETUP_PROGRESS.md).
- 2026-11-28: **0.19.0 – per-model settings, grid size.** (1) Models → Advanced is per model (`core/ModelTuning`,
  tested; "id|temp|max|ctx" lines, defaults not stored); 0.18.0's global values move to the model chosen then.
  Verified: 1.0 on Gemma 4 E2B, Qwen 2.5 1.5B kept 0.2, back to Gemma still 1.0. (2) Home grid size (Settings →
  Home screen grid): Auto fits the screen from its portrait size (`core/GridSize`, tested: 3 columns on small phones,
  4 on most, 5 on XL, up to 8 on tablets; rows 4–8), or 3–8 columns / 4–8 rows; resizing keeps apps where they
  still fit and moves the rest to the nearest free cell or a new page; widgets shrink to fit (`HomeGrid.resized`,
  tested). "Same columns in the app list" makes the list use the home columns. Found on the 4a: displayMetrics
  leaves out the system bars, so Auto first chose 4 × 4 and shrank the layout; now the full display size is used
  (WindowMetrics). Verified: 4a Auto 4 × 5, 5 × 6, app list 4 → 5 columns, simulated tablet (800 × 1280 dp) 8 columns,
  3 columns moved the 4th-column apps without losing any.
- 2026-11-28: **0.18.0 – tester requests + smart search.** (1) Gemma 4 E4B (Google QAT, 5.2 GB, Apache 2.0) in the
  catalog for flagships (12 GB+); on the 4a it loads and answers (first words ~6 s, ~3 tok/s). (2) Models →
  Advanced (closed by default, Reset to defaults): temperature 0–1.5 (0.2), longest reply 100–1000 tokens (220),
  conversation memory 4K/8K (the model reloads for a new size). Replies cut off by the limit now show as far as they
  got instead of "I got confused". (3) Custom models from a Hugging Face link to a .gguf (huggingface.co/hf.co only,
  `core/HfLink`, tested): size and SHA-256 from Hugging Face's own record (its lfs oid = the file's SHA-256, checked
  against the E2B file), downloads verified, must start with "GGUF"; licence and "sources you trust" warnings; kept
  in `data/CustomModels`. Verified on the 4a with Qwen3 0.6B (added, downloaded, answered). (4) Smart app order in
  search (Settings → Search, on): likely apps first when search opens, and among equally good name matches while
  typing (`core/SmartOrder`, tested); the order comes from the suggestion pass and is saved to likely_order.txt, so
  search opens instantly on any phone. Verified: Calculator, Camera first (A–Z with it off); "c" → Calculator, Camera.
- 2026-11-28: **Search fixes (owner).** (1) With many results the best app scrolled out of view: the results list
  kept its top row (e.g. "Search the web") anchored while new matches appeared above it; it now jumps to the top
  whenever the text or the best match changes. (2) Suggestions come from the chosen engine (DuckDuckGo, Brave,
  Startpage; DuckDuckGo for Mojeek, which has none) and search offers to turn them on in one tap ("Turn on" /
  "No thanks"); turning them on enables only suggestions (if Online features were off, every other source stays
  off). Still opt-in: each letter typed is sent. Verified on the 4a (Clock on top after a no-match query; offer;
  DuckDuckGo then Brave suggestions). Privacy policy updated.
- 2026-11-26: **Widgets can be moved** (see Home-screen grid). Verified on the 4a with the Clock widget: added
  (incl. its own style screen), dragged to the top row (icons moved out), dragged across two pages to a new page,
  resized to Large, removed (empty page closed). Found and fixed: the page swiper stole a sideways widget drag
  (the widget now claims the touch at the long press), and a drag across 2+ pages was cancelled because the
  source page left composition (all pages stay alive while dragging; this also affected icons).
- 2026-11-26: **The assistant can read the screen** (step 1 of 3 agreed with the owner; notifications and
  in-app control are not planned now). Korvy is now a full digital assistant (`assistant/AssistService`:
  VoiceInteractionService + session; the old ACTION_ASSIST panel still works for people who chose Korvy before).
  Holding the power button over an app hands its visible text to the panel ("Reading: Chrome" chip with ✕,
  "Summarise this" / "What's important here?"). Never hidden or locked apps, Korvy itself, password/card/OTP fields;
  selected text wins; capped at 1,500 characters (`core/ScreenText`, tested). Only requests about the screen
  ("this", "here", "summarise", in EN/ES/PT/FR/DE) use it, and they go to the on-device model (Pro). Settings
  switch "Read the screen when I call Korvy" (on) plus Android's own "Use text from screen". Verified on the 4a
  with Gemma 4 E2B: summarised korvy.app (first words 7.7 s), "directions to this place" on Wikipedia → Maps
  query "Golden Gate Bridge", hidden Clock not read. Found on device: Android's ICU regex rejects (?U) (the JVM
  tests didn't), which crashed the launcher process; fixed and screen reading is now crash-proof.
  Privacy policy updated (docs/privacy.md; site update goes out with the release).
- 2026-11-25: **Model refresh** (docs/models.md, scripts/model-eval). 15 models scored on Korvy's real prompt and
  grammar (44 requests, English + Spanish) and timed on the 4a. New list: Gemma 4 E2B QAT (recommended; 40/44,
  Apache 2.0), Qwen 3.5 4B (42/44, flagships), SmolLM3 3B (fully open), Qwen 2.5 1.5B (fast), Gemma 3 1B (smallest).
  Retired (still shown if installed): Qwen 2.5 0.5B/3B (3B was non-commercial), Llama 3.2 1B/3B, Gemma 3 4B,
  SmolLM2, Phi 3.5. Native: the saved fixed prompt is now the part every request shares (render with two dummy
  questions; Qwen 3.5's template formats a final message differently), and models that can't rewind part-way
  (hybrid/recurrent) reload it from disk before each request (Qwen 3.5 4B: 45 s → 6.6 s to first words on the 4a).
- 2026-11-25: Pro trial can only start within 30 days of installing (`PackageInfo.firstInstallTime`, which survives
  clearing app data; uninstall + reinstall still resets it, accepted). Owner: keep the free trial for now; revisit
  removing it much later, after seeing how the user base grows.
- 2026-11-25: **Home pages with parallax** (see Home-screen grid); verified on the 4a (edge page turn, drop on a new
  page, empty page closes, Home → first page, wallpaper offset 0→1, own picture slides). "Reset Pro trial" is now
  in debug builds only (in a release anyone with Developer options could restart the trial). Play build rechecked
  after the F-Droid split: natural voices listed and speaking (sherpa-onnx loads), AI 2.7 s to first words.
- 2026-11-24: **Model speed (Pixel 4a, Qwen 2.5 1.5B, release build).** Before: first question after opening
  ~23 s to the first word (655-token fixed prompt read from scratch at 30 t/s), replies written at 6.6 t/s.
  Causes found: (1) the :assistant process sat in the "foreground" cpuset (cores 0-5,7: one of the two fast cores
  missing) → bind with BIND_IMPORTANT (now top-app); (2) 4 threads mixed fast and slow cores → `core/Threads`:
  fast cores only for writing, all cores for reading (llama-bench: tg 2t 10.6 vs 4t 8.7; pp 8t 57 vs 4t 44);
  (3) the fixed prompt (system + examples) was read on every cold start → read at warm-up (`Native.prefill`) and
  saved to disk (`<model>.prompt-state`, ~20 MB, restored in ~50 ms); the date moved from the system prompt into
  each question so the fixed part stays the same; earlier turns are replayed exactly as sent so follow-ups reuse
  the cache. After: first words 2.5–2.7 s (first and follow-up questions), writing 8.4–8.5 t/s. Model load stays
  ~6 s (weight repacking; repack off = 2.3× slower prompt reading) but runs at warm-up; Whisper now has its own
  thread so speech isn't queued behind it. Q4_0 instead of Q4_K_M: only ~5% faster, not worth re-downloads.
- 2026-11-24: **0.14.0 – languages.** All UI text, assistant replies, notifications and catalog text are in
  strings.xml; translations in Spanish, Portuguese (Brazil), French and German (tables in docs/i18n/<lang>.txt →
  `python3 scripts/mkres.py docs/i18n/<lang>.txt <qualifier>`, which checks placeholders). Per-app language picker
  (locales_config). Spanish quick commands and teaching without the model (`core/Spanish`, SpanishTest); the model
  answers in the app's language; Spanish natural voices Piper Ald (es_MX, Unlicense) and Davefx (es_ES, CC0).
  pt-BR/fr/de: UI translated, commands still English (examples kept in English there). Store listings translated
  (docs/play/listing.<lang>.md). Verified on the 4a in Spanish and German (layouts wrap; chip rows are FlowRows).
- 2026-11-24: Background pictures easier to remove (owner request): a dark round ✕ badge that shows on any photo,
  and tapping a picture asks "Remove this picture?". Verified on the 4a.
- 2026-11-24: **0.13.0 – Pro redefined (owner decision).** Free: launcher, search, folders, widgets, hide, and the
  assistant's plain-code quick commands (apps, alarms, timers, maths, calls, texts, rides, directions, music,
  weather/news/stocks, power button with the phone's voice). Pro ($4.99): the on-device AI model (open questions,
  models screen), teaching (notebook, phrases, nicknames incl. "always use this person"), personality editor,
  natural voices, Whisper, hide-and-lock (new locks only: existing locks always stay), slideshow, stats overlay.
  7-day trial (`core/Trial`, `platform/ProAccess`; local, honour-based). Developer options → "Test Pro locks"
  simulates an unbought Play install. Verified on the 4a: AI/teaching/hide-and-lock prompts, free alarm still
  works, trial unlocks immediately ("7 days left"). Also: i18n step 1 (strings.xml) for translations.
- 2026-11-24: **0.12.1** – Piper "Lessac" voice removed: its dataset (Blizzard 2013 Lessac) is licensed for research
  only, and natural voices are part of paid Pro. Replaced by Piper LJSpeech (female) and Norman (male), both trained
  on public-domain recordings. A downloaded Lessac voice is deleted at startup and anyone using it falls back to
  the phone's voice. Rule: only offer voices/models whose licences allow commercial use.
- 2026-11-23: **0.12.0** – Home-screen folders (`core/HomeGrid`: folders map, "folder:<id>" cells, saved with the
  grid). Drop an icon on the middle of another (within ~1/3 of the cell centre) → folder; on a folder → added;
  near the edge → swap as before. Tap opens the folder (tap the name to rename, whole name selected); hold an app
  to drag it out; a folder left with one app becomes that app; hold a folder → Open and rename / Ungroup; folders
  drag like apps but never nest; hidden/uninstalled apps drop out of folders. Verified on the 4a: Calendar onto
  Clock → folder, Camera onto folder → 3 apps, renamed "Daily", Camera dragged back out, Back closes it.
- 2026-11-23: **0.11.4** – "Remember (that) when I say X, do Y" is a phrase, not a note (old notes like that are
  converted on load); "send a message to Sam that says \"…\"" understood (message without "says"/quotes).
  0.11.3: mic/stuck-assistant fixes (see git log). Verified on the 4a with a temporary contact: taught the owner's
  exact sentence, "Do the thing" → Which Sam? → "Text Sam Zedtest: Turn off the lights" (cancelled, cleaned up).
- 2026-11-23: **0.11.1** – "Hey Korvy" wake word: two-step check (keyword model with sounds-alike spellings, then
  Whisper confirms the words), crash fix for multi-word labels, Whisper check reads model files directly (the wake
  process's list was stale), Settings offers Whisper tiny when none is installed. Bench in `scripts/kws-bench`.
  Not yet verified with a human voice (see docs/KORVY_SETUP_PROGRESS.md, Phase 2).
- 2026-11-23: **0.11.0 – renamed to Korvy.** Package `app.korvy.launcher` (was the placeholder
  `com.hiddenoutlier.launcher`, never published), label "Korvy", About screen, "Hey Korvy" default wake word, the
  assistant introduces itself as Korvy, tour and README updated. Also: stock prices by company name ("nvidia stock
  price" → NVDA via Yahoo's symbol search on the same host; a 404 for an unknown ticker falls back to search).
  Verified on the 4a: installs and launches as home; NVDA, MSFT and AAPL looked up by name.
- 2026-11-23: **0.10.1** – Alarm action ("set alarm at 8pm", "wake me up at 6:30", `core/AgentCore.parseClock`; an
  hour without am/pm means its next occurrence) via AlarmClock.ACTION_SET_ALARM. Grounding guard: a model's text or
  call is refused unless the person's name (or number) is in the request (a model had turned "set alarm at 8pm"
  into texting "sister" from the examples). Verified on the 4a: "set alarm at 8pm" → Clock has an 8:00 PM alarm
  (turned off again afterwards).
- 2026-11-23: **0.10.0** – Notebook (see its section). Verified on the 4a: taught "when I say morning, weather and
  then 15% of 80" → "morning" ran both steps; "remember I like temperatures in Celsius"; "when I say snapper I mean
  Camera" → "snapper" opened the camera; "what do you remember?" listed all three; "forget …" removed them.
- 2026-11-23: **0.9.0** – Whisper speech recognition (whisper.cpp v1.9.5 submodule, built on llama.cpp's ggml;
  models tiny/base/small, English or 99 languages; energy endpointing in `core/Endpointer`; audio only in memory and a
  temp file deleted after). Pro unlock (`platform/ProStore`: Play Billing 8.3 in `play` only, product `pro_unlock`;
  F-Droid and non-Play installs unlocked; Pro = natural voices, Whisper, wake word, slideshow, stats overlay).
  Wake word (sherpa-onnx keyword spotter, 3.3M gigaspeech model, any phrase via `core/WordPieces` unigram encoder
  matching the model's examples; `:wake` process, mic foreground service, pauses in battery saver / screen off).
  Stats overlay (specialUse foreground service, draggable). Widgets (stack under the clock, own picker, hold for
  size/move/remove; hidden apps' widgets never offered). WhatsApp (wa.me, prefilled) and Telegram (tg://resolve,
  clipboard) for texting, "text Jen on WhatsApp …". Screen rotation setting (follow phone / portrait / landscape).
  Fixes: first sentence of a natural voice was silent; whole replies now spoken sentence by sentence; a Whisper
  download no longer becomes the chat model; "weather in Seattle tomorrow", "what was the weather like" and a
  model-invented time as the place ("4:26 PM") now handled.
  Verified on the 4a: Whisper base.en transcribed speech played from the Mac's speaker exactly; Kokoro read-aloud
  (spinner → stop → done); Pro shows unlocked on a sideloaded build; F-Droid APK has no billing classes; landscape
  lock rotates the home screen; the weather phrasing. **Not yet tried on a phone:** wake word, overlay, widgets,
  WhatsApp/Telegram hand-off, a real Play purchase (needs `pro_unlock` created in Play Console and a Play install).
- 2026-11-23: **0.8.3** – Read-aloud button follows the real speech: spinner while the voice gets ready, Stop while
  speaking (tap either to stop), back to 🔊 when done; also on replies spoken automatically. Android TTS reports
  start/done per utterance; natural voices send MSG_SPEAK_START/DONE from the assistant process.
  Signal as a texting app: it no longer handles smsto:, so it's added by package; texts open
  `https://signal.me/#p/<E.164>` in Signal with the message on the clipboard (Signal can't be handed a message), or
  share the text to Signal when the number can't be made international. Signal not installed on the 4a: untested.
- 2026-11-23: **0.8.1** – 🔊 button beside Copy on every assistant reply reads it aloud (details included) even when
  spoken replies are off; tap again to stop. Verified on the 4a with spoken replies off.
- 2026-11-23: **0.8.0** – People shortcuts, apps per task, play/help, contact photos, news links, spoken details,
  weather location and no repeated names. On the Pixel 4a: news headlines link to articles (opened in Firefox);
  "weather" → location card → approximate location → "Clear, 51°F in your area"; two test "Zelda" contacts →
  "Which zelda?" card → picked one with "always" → next "call zelda" went straight to that person; Maps chosen in
  Settings → directions opened Maps directly; "what can you do?" listed the tools. Test contacts and the shortcut
  were removed again. Note: the 0.6.1 profile/benchmark runs reset the 4a's app data (Macrobenchmark clears it).
- 2026-11-22 (later): **0.6.1** – Baseline + startup profiles with dex layout optimization (cold start 348 → 312 ms
  median on the Pixel 4a). Contacts now come before "Ask the assistant" in search results.
- 2026-11-22 (later): **0.6.0** – Actions in other apps with confirmation cards, optional contacts, contacts in
  search; natural voices (Kokoro, Piper via sherpa-onnx 1.13.8, which still has the espeak phonemizer that 2.0
  removed; the JNI audio callback is a kept named class, since as a lambda R8 merged it away and the voice process
  aborted); copyable chat messages, clickable links (default browser), searchable voice list. On the Pixel 4a:
  Kokoro speaks 0.5 s after a request once loaded (3.6 s first load); Piper and Kokoro downloads verified and
  unpacked; "text zed on my way" → asked for contacts → card with the message → Messages opened (no SIM, so it
  couldn't start the conversation; nothing sent); "uber to the airport" → Uber opened; "directions to Costco" →
  maps chooser; contacts in search with Text/Call. A test contact was added and removed again.
- 2026-11-22 (later): **0.4.5** – Speaker button in the assistant screen and the power-button panel: on = speak
  every reply (says a short confirmation, which also proves the volume is up); off = only after you talk.
  Turning it on, and Test voice, warn on screen when the media volume (used for speech) is below 20%.
- 2026-11-22 (later): **0.4.4** – The gear fix in 0.4.3 didn't hold: pressing Home in another app reset the
  "close instantly" flag before a frame was drawn. Now a return from another app always closes instantly, and
  taps are swallowed on the list's outer layer while it closes. Verified on the Pixel 4a: launch from search,
  Home, tap the gear after 0 / 0.3 / 0.6 s → never an app; Settings opens at 0.3 s+. Also verified 0.4.3's
  assistant memory on the 4a (Qwen 0.5B): "weather in Paris" → "what about Seattle" → weather for Seattle
  (18 s: model load + 501-token prompt from scratch) → "and London" → weather for London in 7 s with 484 of 572
  prompt tokens reused from the cache.
- 2026-11-22 (later): **0.4.3** – Assistant: keeps the conversation (last 4 exchanges, with tool results carried into
  the next question; `AgentCore.historyMessages`); llama.cpp reuses the cached prompt prefix between requests
  (only new text is read); model preloads when the assistant opens and stays loaded 5 min; status shows
  "Loading model…" vs "Thinking…"; a 90 s no-progress watchdog stops a stuck reply. Context window 4096.
  Fixed: tapping the Settings gear right after returning from an app could open an app from the (still closing,
  invisible) app list; the list now closes instantly on return, and closing screens swallow taps.
- 2026-11-22 (later): **0.4.2** – Fixed: long model downloads failed after a while (the app was paused with the
  screen off). Downloads now run in a foreground service with a progress notification, keep Wi-Fi/CPU awake while
  running, and retry dropped connections automatically.
- 2026-11-22 (later): **0.4.1** – Privacy fix: Settings no longer shows how many apps are hidden.
- 2026-11-22 (later): **0.4.0** – Hold the power button for the assistant (panel over any app), voice input
  (on-device recognizer only) and spoken replies with engine/voice choice. The assistant moved into an app-wide
  `AssistantController`. Checked on the Pixel 4a release build: the app was accepted as Digital assistant; the
  assist key opened the panel over Calculator; mic permission prompt then "Listening…" with the system mic
  indicator; silence timed out cleanly; typed weather answered in the panel; Test voice and a spoken weather
  reply played through Google's embedded (offline) voice. Speaking to it wasn't tested (no way to talk to the
  test phone remotely).
- 2026-11-22 (later): **0.3.0** – On-device assistant (see "Assistant implementation"), Online features with
  per-source switches, autocomplete in search, calculator, picture crop step, and fixes:
  - Fixed: scrolling search results could start a drag (a scroll was mistaken for a long press). Now a drag
    needs a still long-press; moving first = scrolling.
  - New: pictures that aren't screen-shaped open a crop screen (drag the screen-shaped frame, pinch to zoom);
    only that part is saved (`core/CropFrame`).
  - Privacy: the app is excluded from autofill services (Google's autofill had offered to save typed text).
  - Fixed: Enter in the assistant box added a new line instead of sending; the search bar label wrapped.
  - Checked on the Pixel 4a release build: scrolling results, hold-and-drag from results, crop of a wide picture
    (exact part shown on home), weather and stock answers, Qwen 0.5B download (checksum OK) and a model answer.
    The 0.5B model answered "18% of 64" wrongly (115.2), which is why maths now always goes to `Calc`.
- 2026-11-22 (later): **0.2.0** – Home-screen grid with drag and drop (see "Home-screen grid"). Fixed: slideshow
  never advanced for people who leave the home screen often (the countdown restarted on every return); the
  picture now follows the clock (`core/slideshowIndex`). Checked on the Pixel 4a: drag from list to grid, move,
  swap, remove, hold = menu only, tap, swipe up from an icon, list scroll; slideshow with 4 pictures at 1 min
  advanced on home and across leaving and returning. 33 unit tests.
- 2026-11-22 (later): **0.1.2** – Fixed: the keyboard flashed for a moment when returning home after opening
  an app from search (now hidden and unfocused before leaving; `stateAlwaysHidden`). Fixed: the clock lagged up
  to a minute after the phone's time or time zone changed (e.g. airplane mode off after travel); it now follows
  Android's TIME_TICK / TIME_CHANGED / TIMEZONE_CHANGED / DATE_CHANGED broadcasts and refreshes on resume.
  Checked on the Pixel 4a: time-zone switch updated the clock within ~1.5 s; keyboard stayed hidden after Home.
- 2026-11-22 (later): **0.1.1** – Fixed: choosing "Make this my home screen" on the tour's last page restarted
  the tour (Android relaunches the new default home app before the tour was marked done). Asking for the home
  role from the tour now counts as finishing it. New: if the tour is skipped and this isn't the default home
  app, a dismissible "Make this your home screen?" card sits above the search bar (Not now remembers the
  choice; Settings keeps the same button). Checked all three paths on the Pixel 4a release build.
- 2026-11-22: **Prototype 0.1.0.** Requirements gathered from the owner, then built:
  - Home screen (clock, time-of-day suggestions, search bar, swipe up for all apps, long-press for Settings),
    app drawer with ranked and typo-tolerant search and web search (DuckDuckGo, Brave, Startpage, Mojeek).
  - Hidden apps: Hide and Hide and lock (BiometricPrompt), encrypted list, reveal by exact name (toggle),
    never recorded in history. Long-press menu: Hide, Hide and lock, Never suggest, App info, Uninstall.
  - Suggestions from local launch history (`Suggest`), "Forget app history".
  - Device tiers set animation defaults (Pixel 4a = mid); animations toggle.
  - Custom backgrounds (photo picker, scaled copies) and crossfading slideshow (1/5/15/60 min).
  - First-run tour (6 pages, re-openable), "Make this my home screen" (RoleManager).
  - Device stats screen.
  - 22 unit tests pass. Checked on the Pixel 4a: tour, home, search ("pn" → Piano Notes, launch), hide and
    reveal-by-name, settings, stats (54 fps / 3% dropped in the smoothness test on debug), release build.
  - Not built yet: assistant/model, voice, wake word, power-button assistant, Private Space, widgets,
    stats overlay, baseline profiles, Pro unlock, UI tests.
