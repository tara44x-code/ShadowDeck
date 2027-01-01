<p align="center"><img src="logo.png" width="180" alt="ShadowDeck"></p>

# ShadowDeck

لانشر نيون لألعاب ويندوز على أندرويد: مكتبة بأغلفة، وإعدادات أداء لكل لعبة، وأزرار لمس، بالعربي والإنكليزي.

ShadowDeck runs Windows games on Android tablets and phones. It is a fork of [Winlator](https://github.com/brunodev85/winlator) 11.3 with its own library, covers and per-game performance settings. It installs next to Winlator and does not touch its data.

## التثبيت

1. نزّل `ShadowDeck.apk` من صفحة [Releases](https://github.com/tara44x-code/ShadowDeck/releases).
2. افتحه واسمح بالوصول إلى الملفات، وانتظر تثبيت ملفات النظام (مرة واحدة فقط).
3. انسخ مجلد لعبتك إلى Download، ثم اضغط **إضافة لعبة** واختر ملف ‎`.exe`.

**يحتاج:** أندرويد 8 أو أحدث، ومعالج 64 بت (arm64). الأفضل Snapdragon مع Adreno.

## إذا الفريمات غير ثابتة

اضغط ⋮ على اللعبة وجرّب بالترتيب، وغيّر شيئًا واحدًا كل مرة:

1. وضع **متوازن** (720p وحد 40)، ثم **توفير** إذا بقي التأرجح.
2. من الإعدادات المتقدمة: إصدار Turnip أو DXVK آخر.
3. إذا أُغلقت اللعبة وحدها: التوافق ← متوسط، ثم مستقر.
4. فعّل **سجل الأخطاء**، شغّل اللعبة، ثم أرسل الملف من `Download/ShadowDeck/Logs`.

## What is not in this repository

No games, and no Microsoft or NVIDIA installers beyond what Winlator already ships. Add your own copies from the **Game runtimes** screen.

Cover search sends only the game title to the public Steam store search. Covers are stored on the device until you remove them.

## Building

GitHub Actions builds the APK on every push to `main`. Locally: JDK 17, NDK 24.0.8215888, CMake 3.22.1, then `./gradlew assembleRelease`.

The key in `signing/beta.jks` is public and only signs local and test builds. Releases are signed with a private key held as the repository secret `SIGNING_KEY`; `signing/sign.sh` links it to the old key, so that Android 9 and newer update in place and then refuse files signed with the public key alone. `signing/release.sha256` is the fingerprint of the release certificate.

`applicationId` must stay 12 characters long: the prebuilt Wine, Box64 and Mesa files contain the original path, and `PathRelocator` swaps it in place while extracting.

## License and credits

LGPL-2.1, same as Winlator by BrunoSX. See [LICENSE](LICENSE) and [UPSTREAM_README.md](UPSTREAM_README.md). Based on [winlator-app `94a5a4e`](https://github.com/brunodev85/winlator-app/commit/94a5a4ee02a775705d421fa45f05110baf4bcf0d). Wine, Box64, Mesa, DXVK, VKD3D and the other components keep their own licenses.

Frame generation runs on [Bloodframe](https://github.com/ducvd89/bloodframe) 2.1.0 (MIT, unchanged, commit `a025620`) with dxbc (zlib), pe-parse (MIT) and volk (MIT). Sources and licences are in [native/bloodframe](native/bloodframe). `Lossless.dll` is not included or downloaded: each player picks it from an own copy of Lossless Scaling.
