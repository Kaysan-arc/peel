<p align="center"><img src="docs/icon.png" width="96" alt="Peel's icon"></p>
<h1 align="center">Peel</h1>
<p align="center">Turn photos, GIFs, videos and Telegram packs into WhatsApp stickers, inside an app that's nice to look at.</p>
<p align="center">
  <img src="https://img.shields.io/badge/Android-8.1%2B-6fbf5d" alt="Android 8.1 or newer">
  <img src="https://img.shields.io/badge/Java-no%20Kotlin-f79a45" alt="Written in Java">
  <img src="https://img.shields.io/badge/licence-BSD--3--Clause-8f7bf5" alt="BSD 3-Clause licence">
</p>

![Peel in five of its themes](docs/hero.webp)

Peel makes sticker packs on your phone. There is no account, no ads and no server of its own. Pick some files, trim them if you like, and add the pack to WhatsApp with one tap.

**[Download the app](https://github.com/Kaysan-arc/peel/releases/latest)** (Android 8.1 or newer), or [build it yourself](#build-it).

- [What it does](#what-it-does)
- [Themes](#themes)
- [Sample packs](#sample-packs)
- [Build it](#build-it)
- [Put your own packs in](#put-your-own-packs-in)
- [How it works](#how-it-works)
- [Privacy](#privacy)
- [Licence and credits](#licence-and-credits)

## What it does

<table>
  <tr>
    <td width="33%"><img src="docs/list.webp" alt="The list of packs"></td>
    <td width="33%"><img src="docs/pack.webp" alt="One pack"></td>
    <td width="33%"><img src="docs/editor.webp" alt="The editor"></td>
  </tr>
  <tr>
    <td align="center">All your packs</td>
    <td align="center">Inside a pack</td>
    <td align="center">The editor</td>
  </tr>
</table>

**Make packs**
- From photos, GIFs, WebP files and videos, many at once
- From a Telegram sticker link, including animated (`.tgs`) and video (`.webm`) stickers with see-through backgrounds
- From another app's share button
- Stickers can keep a video's sound

**Edit stickers, before or after**
- Crop, trim, rotate and flip
- Cut black bars off a video in one tap
- Put text or emoji on top

**Keep packs tidy**
- Rename, combine and reorder packs, and move or copy stickers between them
- Choose the pack's icon and the emoji for each sticker
- See how full a pack is: WhatsApp allows 30 stickers
- Undo the last 10 changes, even after closing the app
- Save everything to one backup file and load it again

## Themes

There are 13, and all of them move gently. Every scene is drawn in code, so there are no background pictures in the app. The motion can be switched off in Settings.

<p align="center"><img src="docs/demo.webp" width="300" alt="Swiping through the themes"></p>

| | | | |
|:-:|:-:|:-:|:-:|
| ![](docs/themes/koi-garden.webp)<br>Koi Garden | ![](docs/themes/lantern-sky.webp)<br>Lantern Sky | ![](docs/themes/saturn-drift.webp)<br>Saturn Drift | ![](docs/themes/neon-rain.webp)<br>Neon Rain |
| ![](docs/themes/jelly-deep.webp)<br>Jelly Deep | ![](docs/themes/nocturne-bloom.webp)<br>Nocturne Bloom | ![](docs/themes/ethereal-dune.webp)<br>Ethereal Dune | ![](docs/themes/astral-lagoon.webp)<br>Astral Lagoon |
| ![](docs/themes/crimson-haze.webp)<br>Crimson Haze | ![](docs/themes/jade-whisper.webp)<br>Jade Whisper | ![](docs/themes/velvet-twilight.webp)<br>Velvet Twilight | ![](docs/themes/amber-mirage.webp)<br>Amber Mirage |
| ![](docs/themes/midnight-sakura.webp)<br>Midnight Sakura | | | |

## Sample packs

![The 40 sample stickers](docs/stickers.webp)

The app comes with 40 stickers in four packs: Mochi Moods, Critters, Good Vibes and Snack Time. The first three move. They were drawn for this project in [plain canvas code](tools/stickers/draw.html), so you may use and change them under the same licence.

## Build it

You need JDK 17 and the Android SDK with platform 30. Android Studio brings both.

```sh
git clone https://github.com/Kaysan-arc/peel.git
cd peel
./gradlew assembleRelease
```

On Windows, use `gradlew.bat` in place of `./gradlew`. If Gradle can't find the SDK, open the folder in Android Studio once, or put `sdk.dir=/path/to/sdk` in a file called `local.properties`.

The app is then at `app/build/outputs/apk/release/app-release.apk`:

```sh
adb install app/build/outputs/apk/release/app-release.apk
```

It is signed with your own debug key, which is fine for your phone. To share the app with others, change `applicationId` in [app/build.gradle](app/build.gradle) and sign it with a key of your own.

### Run the tests

The tests make, edit, combine and undo real packs, so they need a phone or an emulator. They also need the internet, for the Telegram ones.

```sh
./gradlew connectedDebugAndroidTest
```

They run inside Peel itself, so use a phone without packs you care about. If a test seems stuck, the phone's battery saver has probably paused the app: open Peel and it goes on.

## Put your own packs in

Built-in packs are in [app/src/main/assets](app/src/main/assets): one numbered folder for each pack, and `contents.json` with their names and emoji. WhatsApp is strict about them:

| | Rule |
|---|---|
| Stickers in a pack | 3 to 30, all still or all moving |
| Picture | WebP, exactly 512 × 512 |
| Still sticker | 100 KB at most |
| Moving sticker | 500 KB and 10 seconds at most |
| Sound | Ogg Opus, 256 KB at most |
| Pack icon | PNG, 96 × 96, 50 KB at most |

Packs made in the app follow the rules for size and format by themselves, and more than 30 files become several packs. Peel also lets you make a pack with one or two stickers, although WhatsApp's guide asks for three.

To change the sample stickers, edit `tools/stickers/draw.html`, then run this with Python and Pillow:

```sh
python tools/stickers/make.py path/to/chrome
```

## How it works

Most of the work is in getting files into the exact shape WhatsApp accepts, without a server and without a big video library. [docs/how-it-works.md](docs/how-it-works.md) goes through the code.

## Privacy

- Your files are converted on the phone and never uploaded.
- The internet is only used for Telegram packs. Public ones are looked up through [fstik.app](https://fstik.app)'s catalogue. For the others, Peel asks once for a free bot key from Telegram's BotFather, keeps it on the phone and talks to Telegram directly.
- WhatsApp reads your packs through Android's own content provider, and only apps with WhatsApp's sticker permission may ask for them.

## Contributing

Bug reports and pull requests are welcome. For a bug, say which phone and Android version you have, and what kind of file it was. For anything big, please open an issue first.

## Licence and credits

Peel is under the [BSD 3-Clause licence](LICENSE).

- It started from [WhatsApp's sample sticker app](https://github.com/WhatsApp/stickers), which has the same licence. Files from it keep their original notice.
- The font is [Outfit](https://github.com/Outfitio/Outfit-Fonts), under the [SIL Open Font Licence](app/src/main/assets/Outfit-OFL.txt).
- [Fresco](https://github.com/facebook/fresco) shows the stickers, and [Lottie](https://github.com/airbnb/lottie-android) draws Telegram's animated ones.

Peel is not made or endorsed by WhatsApp, Meta or Telegram. Only make packs from pictures you're allowed to use.
