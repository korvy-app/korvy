# Korvy Launcher™

A private, fast Android home screen, with an optional assistant that runs entirely on your phone.
Website: [korvy.app](https://korvy.app)

- **Private by design:** no accounts, ads, analytics or crash reporting, and no server of ours. Online features
  (weather, news, stock prices, model and voice downloads) are off by default, each with its own switch.
- **Fast:** an instant home screen even on older phones; animations switch off automatically on slower ones.
- Search apps (initials, typos), contacts and the web with the engine you choose; a calculator in the search bar.
- Hide apps, or hide them and lock them behind your fingerprint or PIN.
- Home-screen grid, widgets, your own backgrounds and slideshow, app suggestions for the time of day.
- **Korvy, the assistant (optional):** pick a local model (Gemma, Qwen, SmolLM and others, via llama.cpp). It opens
  apps, texts and calls (always asking first), sets alarms and timers, gives directions, plays music, and answers.
  Teach it notes, phrases and nicknames in its notebook. Voice input with whisper.cpp or the phone's on-device
  recognizer, natural offline voices (sherpa-onnx), and the power button.
- Device stats screen and overlay.

## Screenshots

| Home screen | Folders | Search | Hide and lock |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/home.jpg" width="200" alt="Home screen with a clock, app grid and search bar"> | <img src="docs/screenshots/folder.jpg" width="200" alt="An open folder on the home screen"> | <img src="docs/screenshots/search.jpg" width="200" alt="Search showing apps, the assistant and web suggestions"> | <img src="docs/screenshots/hide-and-lock.jpg" width="200" alt="App menu with Hide and Hide and lock"> |
| **On-device assistant** | **Pick your model** | **Grid that fits the screen** | **Online features, each opt-in** |
| <img src="docs/screenshots/assistant.jpg" width="200" alt="The assistant listing what it can do and answering a question"> | <img src="docs/screenshots/models.jpg" width="200" alt="Model list with sizes and licenses"> | <img src="docs/screenshots/grid.jpg" width="200" alt="Home screen grid settings"> | <img src="docs/screenshots/online-features.jpg" width="200" alt="Online features, each with its own switch and the hosts it contacts"> |

**[Get it on Google Play](https://play.google.com/store/apps/details?id=app.korvy.launcher)**: free, with a one-time Pro
unlock (and a 7-day free trial) that supports development.

**[Get the open-source build from GitHub Releases](https://github.com/korvy-app/korvy/releases/latest)**: everything
included, no Google code. For automatic updates, add this repo to [Obtainium](https://github.com/ImranR98/Obtainium).
Signing certificate SHA-256: `ED:F9:CD:7E:B2:22:F0:F0:88:A5:EE:41:E6:B3:03:16:EC:6E:B1:16:FD:68:51:F4:39:54:EB:74:AB:36:F0:74`.
An F-Droid release is planned for 2027. See [REQUIREMENTS.md](REQUIREMENTS.md) for the plan and decisions.

Bugs and ideas: [Issues](https://github.com/korvy-app/korvy/issues), or support@korvy.app.

## Build
JDK 17+ (see CLAUDE.md for the exact setup), then:
```
git submodule update --init      # llama.cpp, whisper.cpp and KleidiAI
./scripts/fetch-libs.sh          # sherpa-onnx (checksummed)
./gradlew assembleFossDebug      # or assemblePlayDebug
./gradlew testPlayDebugUnitTest
```

## License
GPL-3.0-or-later. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). "Korvy" is a trademark of the project: forks are welcome, under
another name.
