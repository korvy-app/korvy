# Korvy setup progress

Tracks the rename and launch steps from the Korvy naming guide. Tick items as they're done.

## Settled
- Name: Korvy ("KOR-vee"), wake word "Hey Korvy". Domain korvy.app (Namecheap, expires 2027-11-23).
- GitHub org: a variant such as `korvy-app` (the `korvy` user is taken).
- GPLv3; free on F-Droid/GitHub, $4.99 Pro unlock on Play.

## Found in the repo (2026-11-23)
- Old name: the placeholder "Launcher" (`app_name`, wake word "Hey Launcher", docs). No About screen,
  no `fastlane/` store metadata, no translations yet (UI text is in Kotlin, US English).
- Package/applicationId: `com.hiddenoutlier.launcher` (`.foss` and `.debug` suffixes).
- Wake word engine: sherpa-onnx open-vocabulary keyword spotter (3.3M gigaspeech model). A new phrase is a
  config change (word pieces + threshold), no training. "Hey Korvy" → `▁HE Y ▁K OR V Y`.
- Published? Not to Play, F-Droid or GitHub releases. Test APKs only, on the owner's 9 Pro and the test 4a.
- GitHub: no remote yet (`gh` not signed in). Checked 2026-11-23: `korvy` taken; `korvy-app`, `korvyapp`,
  `korvylauncher` available → use **`korvy-app`**.
- Owner is US-based (USPTO only; no attorney required for US-domiciled filers).

## Phase 1: Rename in the codebase
- [x] Owner confirms: never published, OK to change applicationId to `app.korvy.launcher`
- [x] List of hits reviewed by owner
- [x] User-facing name → Korvy (app label), "Korvy Launcher" for store/About
- [x] Package / namespace / source folders → `app.korvy.launcher`
- [x] Build, tests, launch on the test phone

Phase 1 notes: About screen added (Settings → About Korvy); welcome tour rewritten (it wrongly said "no internet
permission"); README rewritten; network User-Agent now "Korvy/1". Installed copies under the old ID must be
reinstalled (settings and downloads don't carry over).

## Phase 2: Wake word
- [x] Default phrase "Hey Korvy"
- [ ] Near-miss list and threshold tuning (recordings) — **open: needs a real-voice test by the owner**
  - 2026-11-23 findings (bench: `scripts/kws-bench`, 6 macOS voices × "Hey Korvy" + 7 near-misses):
    the 3.3M keyword model hears "Korvy" as korvi/corvie, never as spelled (`K OR V Y`: 0/6 voices).
    Sounds-alike spellings (korvy/corvy/korvie/corvie/korvi/corvi) → 3/6 voices, 0 false triggers at
    every threshold; spellings that catch the other 3 voices fire on "hey curvy"/"hey coffee".
    Over the air (Mac speaker → 4a) "Hey Korvy" didn't wake; control "Hey Siri" did.
    Fixed: wake service crashed on a keyword label with a space ("@Hey Korvy").
  - Built: two-step check. Step 1 (keyword model) listens for 12 permissive spellings; step 2 sends the last
    ~3 s to Whisper (base.en, else tiny.en, downloaded by the user) and wakes only if the transcript has the name
    (`core/WakeCheck`: sound key, exact match). Whisper tiny on the bench voices writes "Hey Corvie" for Hey Korvy
    (5/6 voices) and never for a near-miss; all 15 near-miss transcripts are unit tests.
  - Phone tests with synthetic speech are inconclusive: Mac speaker across the desk reaches the mic at ~1% level;
    the 4a's own speaker into its mic: step 1 fired on 2/3 "Hey Korvy" and 0/2 near-misses, but Whisper heard
    distorted audio ("K-core V.", "Hey Tori V") and rejected. **Needs a real voice test by the owner.**
- [x] Spoken prompts/TTS with the old name updated (no "Launcher"/"Hey Launcher" left in strings or code, checked 2026-12-15)

## Phase 3: GitHub
- [x] Org created (korvy-app, free)
- [x] Repo created in the org and pushed (korvy-app/korvy, private; site: korvy-app/korvy.app, public, Pages on)
- [x] korvy.app verified (TXT record `_github-pages-challenge-korvy-app` in place)
- [x] Links updated (README, site, Play listing, About screen)

## Phase 4: korvy.app website
- 2026-11-24: **korvy-app/korvy made public** after a history audit (no secrets, home-network details, owner
  email/name or real contact data); THIRD_PARTY_NOTICES.md added; issues on; homepage korvy.app.
- 2026-11-23: site built (~/claude/korvy-site → korvy-app/korvy.app), Pages enabled with CNAME korvy.app.
  Owner added Namecheap records (4×A 185.199.108-111.153, 4×AAAA 2606:50c0:800x::153, www CNAME
  korvy-app.github.io) and the GitHub Pages TXT challenge; at 23:5x they weren't live on dns1.registrar-servers.com yet.
  Next: confirm records with dig, owner clicks Verify (org Settings → Pages), enable HTTPS (`gh api -X PUT
  repos/korvy-app/korvy.app/pages -F https_enforced=true` once the certificate exists).
- [x] Static site on GitHub Pages with CNAME (korvy.app, HTTPS enforced; blog added 2026-12-14)
- [x] DNS records added and checked
- [x] Privacy policy matching the code (docs/privacy.md = korvy.app/privacy, updated with each change; last 2026-12-15)

## Phase 5: Trademark (owner files; tracked here)
- Decision 2026-11-23: register the word **KORVY** alone (standard characters), not "Korvy Launcher": it covers
  future Korvy products, and "launcher" is descriptive (it would have to be disclaimed anyway). Store/About
  keep "Korvy Launcher" as the product name. Class 9 first; Class 42 only if a hosted service ever exists.
- [ ] Searches done — not started; owner decided to wait until Korvy shows traction (2026-12-15)
- [ ] Classes and basis decided
- [ ] Filed

## Phase 6: Store and release
- 2026-11-24: payments profile set up; `pro_unlock` ("Korvy Pro", $4.99, 174 regions, purchase option `buy`,
  legacy-compatible) created and ACTIVE via the one-time products API (the old inappproducts API is retired).
  Privacy policy URL set in App content. FGS/QUERY_ALL_PACKAGES declaration videos made (on the share).
- 2026-11-23: Play app created ("Korvy: Private Launcher", free, automatic protection off), service account
  given testing-track access, upload key created (`~/.config/play/korvy-upload.jks`, password in
  `~/.config/play/korvy-upload.txt` and local.properties; back it up), Play build drops the wake-word mic
  service. **0.12.0 (code 29) uploaded to internal testing as a draft.** `app.korvy.launcher` is now permanent.
  Store assets ready (fastlane/metadata/android/en-US: icon, featureGraphic, 6 phoneScreenshots; also on the
  share in apps/launcher/play-store). Drafts: docs/play/listing.md, docs/play/app-content.md, docs/privacy.md.
  Store listing (text, icon, feature graphic, 6 screenshots) uploaded via the API on 2026-11-23
  (`./scripts/play-upload.sh listing`). Still needed in the Console: contact email, privacy policy URL, App content forms.
  Upload key backed up off this Mac (location in CLAUDE.local.md).
  Build: `./scripts/build-upload.sh`; upload: `./scripts/play-upload.sh upload … --track internal --notes … --draft`.
- [x] Play listing / F-Droid metadata (Play in 5 languages / 8 listings; fastlane metadata for F-Droid)
- 2026-11-24: F-Droid ready to submit (docs/fdroid/README.md): foss flavour without sherpa-onnx, KleidiAI
  submodule, fastlane text in 5 languages, recipe checked with fdroidserver (scanner: 0 problems), tag v0.14.2.
  Owner: GitLab account + merge request to fdroiddata.
- 2026-12-10: F-Droid merge request opened: https://gitlab.com/fdroid/fdroiddata/-/merge_requests/61623
  (fork `haysoos/fdroiddata`, branch `korvy`, recipe at v0.19.0 with the full commit hash). CI didn't start on the
  new account (GitLab identity check); asked the maintainers to trigger it, as their template says.
- 2026-12-12: F-Droid closed the MR: new apps must have been maintained for more than 6 months. First commit was
  2026-11-22, so **resubmit from 2027-05-22** (same recipe, bumped to the latest version; new GitLab token needed).
- 2026-12-13: **Korvy is live in production on Google Play** (0.19.1, code 41).
  https://play.google.com/store/apps/details?id=app.korvy.launcher. korvy.app and the README link to it.
- [x] Release checklist (below)

### Release checklist
1. Bump `versionCode`/`versionName` in `app/build.gradle.kts`.
2. Notes: `fastlane/metadata/android/{en-US,es,pt-BR,fr,de}/changelogs/<code>.txt` and `docs/release/<version>.txt`.
3. `./gradlew testPlayDebugUnitTest`, then check a release build launches on the 4a (R8 full mode).
4. Status-log entry in `REQUIREMENTS.md`; privacy policy (repo + korvy-site) if data handling changed. Commit, tag `v<version>`, push.
5. `./scripts/build-upload.sh`, then upload to internal, alpha and production with the notes in all 8 Play languages.
6. `./scripts/build-foss-release.sh`, then `gh release create v<version> … korvy-<version>-foss.apk` (Obtainium).

## Phase 7: Growth (2026-12)
- [x] Product Hunt launch booked for 2026-12-23 00:01 PT (launch 1362031), demo video https://youtu.be/9x_AAkHYPJc
- [x] Blog on korvy.app (Gemma on a Pixel 4a; no server); GitHub topics; ASO ("launcher" in title/short text)
- [x] In-app rating note (0.19.3); FOSS APKs on GitHub Releases from 0.19.3
- [x] Google Ads App campaign (2026-12-15): all countries, English, $7.50/day (automatic pause rules suggested; check they exist)
- [ ] Reddit post (r/androidapps) around 2026-12-27–30; Show HN ~2nd week of January 2027
- [ ] Review ad results by country after 1–2 weeks; translate store listings for top new languages after 2–3 weeks
- [ ] Referral idea (share Korvy, earn Pro): owner idea 2026-12-15, design pending
- [ ] F-Droid resubmission and offa/android-foss PR from 2027-05-22 (IzzyOnDroid ruled out: no AI-written code)
- [x] First real Pro purchase (a friend, Play production; payout received)
