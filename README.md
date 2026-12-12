# Lyrical

Android app that scans your Music folder, reads each song's metadata, searches **Lyricsify** (with **LRCLIB** fallback) for synced lyrics, and saves `.lrc` files next to your audio files with the **same basename** — so your music player shows lyrics automatically.

- **App name:** Lyrical
- **Android package / application ID:** `com.man3ric.lyrical`

## How it works

1. **Onboarding** — grant `READ_MEDIA_AUDIO`, pick your Music folder (SAF), log in to Lyricsify once.
2. **Login** — a WebView opens `lyricsify.com/login`. You solve any captcha yourself. The app saves **only the session cookie** (encrypted via Android Keystore) — never your password.
3. **Scan** — MediaStore lists audio files; metadata (title/artist/album) is extracted with filename fallback (`"Artist - Title.mp3"`). By default, Lyrical ignores clips of 60 seconds or less and shows only songs without a same-basename `.lrc` in their subfolder; both filters are configurable.
4. **Search** — Lyricsify direct slug (`/lyrics/{artist}/{title}`) first, then search-page scrape; LRCLIB API as fallback. Candidates are scored by title/artist similarity.
5. **Hybrid batch** — matches with confidence ≥ 0.75 auto-download; lower-confidence matches are queued as **Needs review** so wrong lyrics are never saved silently.
6. **Save** — `.lrc` is written next to the audio file as `{basename}.lrc` via SAF or direct file I/O.
7. **Appearance** — optional smoked dark mode uses a low-glare charcoal palette and is remembered between launches.

## Tech stack

- **Kotlin + Jetpack Compose** (Material 3), MVVM
- **Room** (song/match cache), **WorkManager** (background batch), **OkHttp + Retrofit + Jsoup** (network/scraping)
- **EncryptedSharedPreferences** (session cookie), **MediaStore + SAF** (storage)
- Min SDK 26, Target SDK 34

## Project structure

```
app/src/main/java/com/man3ric/lyrical/
├── MainActivity.kt          # Nav host (Onboarding → Login → Library → Settings)
├── LyricalApp.kt            # DI container (DB, clients, session store)
├── data/
│   ├── db/AppDatabase.kt    # Room entities + DAO
│   ├── music/MusicScanner.kt
│   ├── lyrics/LyricsifyClient.kt  # slug search + LRC extraction
│   ├── lyrics/LrclibClient.kt     # fallback provider (lrclib.net API)
│   ├── network/NetworkModule.kt
│   └── storage/SessionStore.kt + LrcWriter.kt
├── domain/model/Song.kt
├── domain/usecase/          # SearchLyricsUseCase, DownloadLyricsUseCase
├── ui/                      # onboarding, login (WebView), library, detail, settings
└── worker/BatchDownloadWorker.kt
```

## Build

Open in **Android Studio** (Hedgehog or newer), let Gradle sync, run on a device/emulator (API 26+).

```bash
# CLI (requires Android SDK + JDK 17)
./gradlew assembleDebug
```

## Phase 0 recon checklist (do before first real download)

- [ ] In Chrome DevTools, log in to Lyricsify; note login POST, cookies, captcha type.
- [ ] Search a song; note search URL + HTML structure.
- [ ] Click Download; note exact download URL/headers, whether login is required.
- [ ] Confirm `LyricsifyClient.extractLrc()` selectors still match the live page.
- [ ] Test on Android 13/14/15 (scoped storage + permissions).

See [PLAN.md](PLAN.md) for the full architecture, risks, and phased plan.

## Notes

- Personal-use tool. Be polite to Lyricsify: the app rate-limits to ~1 request/1.2s and only runs on user action.
- Lyrics remain the property of their writers/publishers. Don't redistribute downloaded `.lrc` files.
