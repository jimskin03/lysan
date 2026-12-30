# TinyASR Keyboard

An open-source Android keyboard with **offline voice typing built in**. It combines three open-source projects in one app:

- **[HeliBoard](https://github.com/Helium314/HeliBoard)** (GPL-3.0): the base keyboard for typing, layouts, themes, gestures and the mic key.
- **[TinyASR](https://github.com/dkaraush/tinyasr)** (Apache-2.0): Telegram's on-device speech recognition engine, 75 languages in 30–38 MB packs, CPU only, no network.
- **[Kõnele](https://github.com/Kaljurand/K6nele)** (Apache-2.0): ideas and code for the voice panel, voice editing commands and the standard Android speech interfaces.

No account, no internet permission, and audio never leaves the phone.

> Status: **planning**. See [docs/PLAN.md](docs/PLAN.md). Nothing is built yet.

## License

GPL-3.0, because the app is based on HeliBoard. TinyASR and Kõnele are Apache-2.0, which can be combined into a GPL-3.0 app. Their notices are kept in `LICENSES/`.
