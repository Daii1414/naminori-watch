<div align="center">

# 波乗り Naminori Watch

**Review Naminori flashcards from your wrist.**
A Wear OS companion for [Naminori](https://naminori.fun): today's due count, a one-screen answer, an offline deck and wrist gestures — built for a round 450×450 watch.

[![Release](https://img.shields.io/github/v/release/Daii1414/naminori-watch?style=for-the-badge&label=release&color=F08A2C)](https://github.com/Daii1414/naminori-watch/releases/latest)
[![Wear OS](https://img.shields.io/badge/wear%20os-3%2B-4285F4?style=for-the-badge&logo=wearos&logoColor=white)](#install)
[![Kotlin](https://img.shields.io/badge/kotlin-jetpack%20compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#build-from-source)

<a href="https://github.com/Daii1414/naminori-watch/releases/latest"><img src="docs/home.png" width="260" alt="Naminori Watch: today" /></a>

**[Download APK](https://github.com/Daii1414/naminori-watch/releases/latest)** &nbsp;·&nbsp; [Screenshots](#screenshots) &nbsp;·&nbsp; [Features](#features) &nbsp;·&nbsp; [Offline deck](#offline-deck) &nbsp;·&nbsp; [Install](#install) &nbsp;·&nbsp; [Build](#build-from-source)

</div>

> 波乗り (*naminori*) means "riding waves" in Japanese — that is the name of the study app.
> Naminori Watch is a personal companion: one glance at the watch shows how many cards are due, and a whole card fits the round screen without flipping pages.

## Screenshots

| Today | Front | Answer | Long answer |
|:---:|:---:|:---:|:---:|
| <img src="docs/home.png" width="170" /> | <img src="docs/front.png" width="170" /> | <img src="docs/answer.png" width="170" /> | <img src="docs/answer-long.png" width="170" /> |
| Due count, deck picker, offline status | Word to recall | Word and meaning; swipe up for the example | Bright photo, outlined text |

| Stats | Decks | Offline deck | Review settings |
|:---:|:---:|:---:|:---:|
| <img src="docs/stats.png" width="170" /> | <img src="docs/decks.png" width="170" /> | <img src="docs/offline.png" width="170" /> | <img src="docs/settings.png" width="170" /> |
| Time, Flame heatmap, streak, goal | Anki-style deck tree with due counts | Download, refresh or delete the saved deck | Font size, furigana, blocks, gestures, photo |

## Features

### Today
- Big due count for today, with a note when offline ratings are waiting for a network.
- **Deck picker** in Anki style: all decks or one deck with its subdecks. The choice is kept in `SharedPreferences` and synced to the watch tile.
- Orange **Review** button fills the whole bottom arc (becomes **Check** when nothing is due).
- **Offline button** at the right end of the deck band: ↓ not saved, progress ring while downloading, ✓ saved. Opens the offline deck panel.
- Goal ring right at the edge of the screen; swipe left for stats.

### Stats
- Study time today vs your time goal.
- Month **heatmap** in the Naminori Flame palette (same as the phone widget), with the month total.
- Cards today / goal, current streak, best streak, cards waiting.
- Refresh and Token buttons, deck progress bar, phrase of the day, offline deck block.

### Decks
- Anki-style tree: **All decks** first, then every deck with indentation by depth.
- Exact "due now" numbers from `/api/v1/due` (a parent deck includes its subdecks).
- The list opens scrolled to the selected deck; the selected row is highlighted with an orange dot and count.

### Review card
- The content takes almost the whole circle: settings, sound (the counter `1/50` on the front) and close are tiny icons at the top arc, with a larger touch area. Text is measured line by line against the circle: short lines may stand high under the arc, long ones use the wide middle, so the type is as large as the screen allows.
- **Front:** the word, bold and large. Tap the screen or **Ответ** to reveal. Sound is not generated or played on the front.
- **Back**, two pages:
  1. **Word** with furigana above it (orange) and its **meaning**, in the largest type that fits the circle.
  2. Swipe up: the **Japanese example**, its translation and the note. A longer page scrolls. Two dots on the right show the page.
- **Photo background:** the card photo fills the round screen and stays bright (only a 14% veil, 36% behind the example). The text has a black outline and a soft shadow, like film subtitles, so it is readable on any picture.
- **Grading:** two small buttons at the bottom arc, **Again** («Снова», rating 1) and **Know** («Знаю», rating 3), never over the text; swipe right-to-left = Know, left-to-right = Again (the card follows the finger and the target word lights up).
- **Wrist gestures:** shake shows the answer on the front and means Know on the back; a quick flick toward the face means Know, away means Again. A live hint at the top shows what the watch feels.
- **Sound** (back side only): the speaker button repeats the answer sound; it plays automatically when the answer opens if auto-sound is on in your Naminori account. Anki cards use their own recordings (`audioExample`) with `/api/v1/audio` speech synthesis as a fallback.
- The screen stays on while reviewing.

### Review settings
Gear button next to the close cross (saved immediately in `SharedPreferences`, keys `rv_*`):
- **Font size** 80–150% in 5% steps, **Bold text**.
- **Furigana on top** — reading above the word or under it.
- **Wrist gestures** on/off, with a live test line (shake dots, flick percentage, last fired action).
- Back side blocks: furigana, translation, note, example, example translation, **Photo background**.
- The top «Карточка» button or system Back closes the panel.

### Done
- Orange check ring, how many cards were reviewed in the session. If cards are still due — **Continue** with the remaining count, otherwise **Home**.

### Offline deck
- Downloads the selected deck into the watch memory: the day queue, all started cards of the deck and all their photos and audio (for the 人間合格 deck: 8 315 cards and 2 606 files, ≈ 50 MB).
- Panel «Offline deck»: live counters (cards, files, MB, progress bar), **Cancel**, after the download **Refresh** and **Delete** (asks for a second tap). Refresh fetches only what is missing.
- Without a network the home screen switches to the saved deck by itself; **Review** runs through the saved queue, **Again** returns the card later in the same session (up to 2 times), photos and audio play from the watch.
- Ratings of offline reviews are queued («waiting for network N») and sent when the connection returns; then the saved deck refreshes itself.
- The screen is kept on while downloading (otherwise the system freezes background work).

### Watch tile
- Wear Tiles tile **Naminori**: big due count, selected deck name and an orange **Review** button along the bottom arc.
- Tapping the tile opens the app and starts reviewing at once (`MainActivity.EXTRA_QUICK_REVIEW`); with nothing due it opens the home screen.
- The tile reads a snapshot stored in `SharedPreferences` and refreshes it in the background via `/api/v1/due` (fresh for 30 minutes).
- Add it on the watch: swipe left from the watch face → scroll to **Add tiles** → choose **Naminori**.

## Install

1. Download the APK from [Releases](https://github.com/Daii1414/naminori-watch/releases/latest) (`NaminoriWatch-0.11.0.apk`, Wear OS 3+).
2. Install it over ADB (wireless debugging must be on):

```bash
adb connect <watch-ip>:<port>
adb -s <watch-ip>:<port> install -r NaminoriWatch-0.11.0.apk
adb -s <watch-ip>:<port> shell monkey -p com.nagi.naminori.watch 1
```

3. Enter your Naminori API token: open the app → **Enter token** (Wear OS input), or send it over ADB:

```bash
adb shell am broadcast -n com.nagi.naminori.watch/.TokenReceiver \
  -a com.nagi.naminori.watch.SET_TOKEN --es token "nmn_..."
```

The token is stored only on the watch (`SharedPreferences`, file `naminori_watch`, app backup is off).

## Build from source

Requirements: JDK 17+ and Android SDK platform 37. Set `ANDROID_HOME` (or `sdk.dir` in `local.properties`), then:

```bash
./build.sh
# APK: app/build/outputs/apk/release/app-release.apk
```

`compileSdk 37`, `minSdk 30` (Wear OS 3), Compose BOM 2026.09.00, `androidx.wear:wear-input:1.2.0`, `androidx.wear.tiles:tiles:1.6.2` + `androidx.wear.protolayout:protolayout:1.4.2`. Inter (Regular / SemiBold / Bold) is bundled in `res/font`; Chinese and Japanese glyphs come from the system Noto Sans CJK. Release builds are signed with the local debug keystore (personal sideload).

`./gradlew :app:testDebugUnitTest` renders every screen and the tile at 450 × 450 px into `app/build/screens` (no watch, token or network needed).

## Project layout

```
app/src/main/java/com/nagi/naminori/watch/
  MainActivity.kt        one activity, switches screens, keeps the screen on
  AppViewModel.kt        state: home, review, done, token; review queue and offline sync
  NaminoriApi.kt         API v1 client + card parsing (vocab / anki / grammar)
  Audio.kt               card sound: deck recordings /api/media and /api/v1/audio speech
  Gestures.kt            wrist gestures: shake and flick (accelerometer + gyroscope)
  Photo.kt               card photos (rich.image): decode and small in-memory cache
  Offline.kt             offline deck: filesDir/offline/<deck> (cards.jsonl, meta.json,
                         done.txt), media file names, OfflineSyncer
  NaminoriTileService.kt Wear Tiles tile: due count, deck and Review button
  Models.kt              HomeData / Deck / Card / PendingReview / ReviewPrefs
  Store.kt               token, selected deck, offline rating queue, rv_* settings, tile snapshot
  Theme.kt               palette (black, white alpha steps, Flame), Inter, bezel arc,
                         segmented bar, ring, buttons, chevron, heatmap
  Round.kt               round geometry: 212 dp grid, bands along the ring, circle scroll
  Screens.kt             screens: Today, Stats, Decks, Review, Done, Token; text fitting
```

## API

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/v1/overview` | streak, daily goal, cards left, deck, deck tree (`decks[]`) |
| GET | `/api/v1/stats/today` | phrase of the day |
| GET | `/api/v1/stats?days=365` | cards per day for the heatmap |
| GET | `/api/v1/due` (`?deckId=<id>`) | cards due now: all decks or one deck with subdecks |
| GET | `/api/v1/queue?type=vocab&limit=50&intervals=1&deckInfo=1&fresh=1` (`&deckId=<id>`) | vocab and imported Anki cards |
| GET | `/api/v1/queue?type=grammar&limit=25&intervals=1&ghosts=1&examples=1&fresh=1` | grammar |
| POST | `/api/v1/review` | rating: `cardId`/`ghostId`, `rating`, `elapsedMs`, `reviewedAt`, `surface: "api"` |
| GET | `/api/v1/me` | `audioAutoplay` and `audioMixer` (sound volumes) |
| GET | `/api/v1/audio?q=…` (`&jp=…&kana=…`) | Japanese speech synthesis (MP3, up to 200 chars) |
| GET | `/api/media/<file>` | card recordings and images from `rich` (no token) |

All three queue item shapes are supported: `kind: "vocab"`, `kind: "anki"` (HTML `<br>`/`<ruby>` is cleaned; the reading comes from `view.reading`, answer blocks from `rich`) and grammar (`question` → `answer`). Ratings go to a local queue first and are sent at once; if the network is down they stay in `SharedPreferences` and are sent on the next launch or return to the home screen. A repeat with the same `reviewedAt` is a duplicate for the server. `out_of_range` is retried once with `reviewedAt = now − 60 h`.

## Known limitations

- Speech synthesis covers Japanese only: English and Chinese cards play their own recordings only (`4000 English Words` has none, the speaker button is dim).
- No typed answer and no Hard/Easy ratings (Naminori itself has neither).
- No watch-face complication yet (there is a tile).
- Grammar is not split into decks: it arrives only in **All decks** mode.
- No multi-deck selection (all decks or one deck).
- No auto-rotation of the screen.
- Offline review speech works only if the clip is already cached on the watch.
- The offline deck is saved for one selected deck (or All decks); new cards above the daily limit are not included.
