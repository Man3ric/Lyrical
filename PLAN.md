# Lyrical — Android Lyrics Downloader (Lyricsify)

> **Goal:** Scan the device Music folder → read each song's metadata → search Lyricsify → download the `.lrc` → save it next to the audio file with the *same basename* so music players (Poweramp, GoneMAD, Musicolet, Symfonium, etc.) pick it up automatically.

---

## 1. What we know about Lyricsify (from research)

- Site: `https://www.lyricsify.com/` — catalog of synced lyrics in LRC format.
- Song pages follow a predictable URL pattern: `https://www.lyricsify.com/lyrics/{artist-slug}/{song-slug}`
  - Example: `/lyrics/mariah-carey/all-i-want-for-christmas-is-you`
- Song pages show a **Download** button and the full LRC text inline (Enhanced LRC / Plain Text tabs).
- Login page exists at `/login` (Username + Password + "Forgot password?").
- **Open question:** Is download gated behind login? Is there reCAPTCHA / Cloudflare Turnstile on login, search, or download? The page renders a Download button for guests, but that doesn't prove the actual download endpoint is open. **Phase 0 must verify this in a real browser + DevTools.**

## 2. The reCAPTCHA problem — and the right way to solve it

Your idea — *"require sign-in first, then save credentials and use them to download"* — is the correct direction, but with one important correction:

### ❌ Don't store the password and automate login with OkHttp
- If login is protected by reCAPTCHA, an automated `POST /login` with username/password will fail (captcha token missing/invalid) and may get the account/IP flagged.
- Storing a plaintext (or even encrypted) password long-term is a security liability and unnecessary.
- Programmatically solving reCAPTCHA is against Google's ToS and will break constantly.

### ✅ Do this instead: WebView login once → reuse the session cookie
1. First launch (or when session expires): open a **WebView** pointed at `https://www.lyricsify.com/login`.
2. The user logs in manually — they solve any reCAPTCHA/Cloudflare challenge themselves, in a real browser context. This is legitimate and reliable.
3. After successful login, the app reads the session cookie via `CookieManager.getInstance().getCookie(...)` and stores **only the cookie/session token** (encrypted with Android Keystore via `EncryptedSharedPreferences`). No password is ever stored.
4. All subsequent search/download requests are made with OkHttp, attaching that cookie (`CookieJar` / `CookieManager` sync). The site sees an authenticated session, so downloads work without re-solving captcha.
5. If the cookie expires (401 / redirect to login), prompt the user to log in again via WebView.

**Why this works:** reCAPTCHA is designed to verify a *human* is present. A WebView login *is* a human present. We never try to bypass it — we just let the user pass it once, then ride the session.

**Risk to verify in Phase 0:** If the *download endpoint itself* shows a captcha on every click (not just login), batch automation breaks. Mitigations:
- If captcha is only on login → WebView approach fully solves it.
- If captcha is per-download → fallback: open the song page in WebView and intercept the download via `DownloadListener` / `WebViewClient`, letting the user tap through occasionally; or add LRCLIB as a no-captcha fallback provider (see §7).

## 3. High-level architecture

```
┌─────────────────────────────────────────────────────────┐
│  UI (Jetpack Compose, MVVM)                             │
│  • Onboarding (permissions + Lyricsify login)           │
│  • Library list (songs, status badges)                  │
│  • Detail / manual match picker                         │
│  • Settings (folder, overwrite, rate limit)             │
├─────────────────────────────────────────────────────────┤
│  Domain / Data                                          │
│  • MusicScanner (MediaStore + SAF)                      │
│  • MetadataExtractor (MediaMetadataRetriever)           │
│  • LyricsifyClient (search, download, session)          │
│  • LrcWriter (same-basename save + MediaScanner)        │
│  • Room DB (songs, matches, download history)           │
│  • WorkManager (batch download worker)                  │
└─────────────────────────────────────────────────────────┘
```

### 3.1 Music folder scanning
- **Android 13+ (API 33+):** request `READ_MEDIA_AUDIO`. Query `MediaStore.Audio.Media` for all audio files.
- **Android 11–12 (API 30–32):** `READ_EXTERNAL_STORAGE` + optionally `MANAGE_EXTERNAL_STORAGE` (All files access) for direct Music folder access.
- **Android 10+ scoped storage:** writing `.lrc` next to the audio file requires either:
  - **SAF (Storage Access Framework):** user picks the Music folder once via `ACTION_OPEN_DOCUMENT_TREE`; app gets a persistent `DocumentFile` tree URI and writes `.lrc` files there. Most robust.
  - **MediaStore `createWriteRequest` / `ContentResolver.openOutputStream`:** for files the app doesn't own.
- **Recommended:** Support both — MediaStore for listing, SAF tree URI for writing. Let user pick the Music folder in onboarding.

### 3.2 Metadata extraction
For each audio file, extract:
- `title`, `artist`, `album`, `duration`, `trackNumber` via `MediaStore` columns (fast, no file I/O).
- Fallback: `MediaMetadataRetriever` for embedded ID3 tags when MediaStore is empty.
- Fallback 2: parse the **filename** (`"Artist - Title.mp3"` → artist/title split) when tags are missing.
- Store both: `metadataTitle` (for search) and `fileBasename` (for saving — this is the critical one, see §5).

### 3.3 Lyricsify search & matching
- Build a search query from metadata: `"{artist} {title}"`.
- Try direct slug URL first: `/lyrics/{artist-slug}/{title-slug}` (fast path, no search needed if it 200s).
- Else scrape the search results page and score candidates by:
  - Title similarity (normalized Levenshtein / token overlap)
  - Artist similarity
  - Duration delta (if available)
  - Album match (bonus)
- If best score < threshold → mark as "Not found" / "Needs review" instead of downloading the wrong lyrics.
- Allow **manual override**: user can search, pick the correct match, and the app remembers it.

### 3.4 Download
- With the session cookie attached, GET the song page and extract the LRC content (either from the inline `<pre>`/textarea or via the download endpoint — Phase 0 will confirm which).
- Save as UTF-8 `.lrc` next to the audio file.
- Call `MediaScannerConnection.scanFile()` so the file appears in other apps immediately.
- Rate-limit: 1 request / 1–2s, with exponential backoff on 429/5xx. Respect the site — don't hammer it.

### 3.5 Database (Room)
- `songs` (uri, basename, title, artist, album, duration, status)
- `matches` (songId, lyricsifyUrl, confidence, chosenByUser)
- `downloads` (songId, timestamp, success, error)
- Enables resume, skip-already-done, and "retry failed" without re-scanning.

### 3.6 Background batch
- `WorkManager` `CoroutineWorker` for "Download all missing" — survives app close, respects battery/Doze, shows foreground notification with progress.
- Per-song retry (3x), then mark failed with reason (not found / network / auth expired / captcha).

## 4. File naming — the detail that makes or breaks it

Music players find sidecar lyrics by **basename match**:

```
Audio:  /Music/Mariah Carey - All I Want for Christmas Is You.mp3
Lyrics: /Music/Mariah Carey - All I Want for Christmas Is You.lrc   ✅
```

- Use the **storage filename without extension** (not the ID3 title) as the `.lrc` name.
- Same folder as the audio file.
- Skip if `.lrc` already exists (unless "overwrite" is enabled).
- Handle edge cases: duplicate basenames, illegal chars, very long names, `.LRC` vs `.lrc` casing.

## 5. Permissions & onboarding flow

1. **Welcome** → explain what the app does.
2. **Grant audio access** (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`).
3. **Pick Music folder** (SAF) — needed to write `.lrc` files on Android 10+.
4. **Log in to Lyricsify** (WebView, one-time) — solves captcha legitimately.
5. **Scan** → show library with status per song (Has lyrics / Not found / Failed / Pending).
6. **Download** (single or batch) → progress + results.

## 6. Tech stack (proposed)

| Layer | Choice |
|---|---|
| Language | **Kotlin** (native Android) |
| UI | Jetpack Compose + Material 3 |
| Architecture | MVVM + Clean-ish layers, Coroutines/Flow |
| Networking | OkHttp + Retrofit (API) / Jsoup (scraping) |
| DB | Room |
| Background | WorkManager |
| Storage | MediaStore + SAF (`DocumentFile`) |
| Secure storage | EncryptedSharedPreferences (Keystore) for session cookie |
| Image loading | Coil (album art) |
| Min SDK | 26 (Android 8.0) — covers ~95% of devices; Target SDK 34/35 |

## 7. Fallback provider (strongly recommended)

Lyricsify scraping is fragile (site changes, captcha, ToS). **LRCLIB** (`lrclib.net`) has a free, public, no-auth, no-captcha API (`/api/get`, `/api/search`) with millions of synced LRCs. Design the `LyricsProvider` interface so we can plug in:
- `LyricsifyProvider` (primary, per your request)
- `LrclibProvider` (fallback when Lyricsify fails / no match)

This makes the app resilient even if Lyricsify blocks automation.

## 8. Phased execution plan

### Phase 0 — Recon (1–2 days) ⚠️ Do this first
- [ ] In Chrome DevTools, log in to Lyricsify; note login POST URL, cookies, CSRF, captcha type (reCAPTCHA v2/v3? Turnstile?).
- [ ] Search a song; note search URL + response HTML structure.
- [ ] Click Download; note exact download URL, headers, whether login is required, whether captcha appears.
- [ ] Test: does download work logged-out? Does it work in an incognito window?
- [ ] Decide: cookie-reuse via OkHttp, or WebView download interception.
- **Exit criteria:** We can describe the exact request/response for search + download.

### Phase 1 — MVP (1–2 weeks)
- [ ] Project scaffold (Kotlin + Compose + Room + WorkManager).
- [ ] Permissions + SAF folder picker + MediaStore scan.
- [ ] Metadata extraction + library list UI.
- [ ] WebView login + encrypted cookie storage.
- [ ] Lyricsify search (slug + scrape) + single-song download + same-basename save.
- [ ] Manual match picker for ambiguous results.
- **Exit criteria:** Download LRC for one song end-to-end; player shows lyrics.

### Phase 2 — Batch & polish (1 week)
- [ ] WorkManager batch worker + progress notification.
- [ ] Confidence scoring + "needs review" queue.
- [ ] LRCLIB fallback provider.
- [ ] Settings (overwrite, rate limit, folder), retry failed, history.
- [ ] Error states (auth expired → re-login prompt).

### Phase 3 — Release prep
- [ ] Icon, name, README, screenshots.
- [ ] Test on Android 13/14/15 (scoped storage + permissions).
- [ ] F-Droid / GitHub Releases (APK) — open-source friendly.

## 9. Risks & mitigations

| Risk | Mitigation |
|---|---|
| reCAPTCHA on every download | WebView interception; LRCLIB fallback; manual confirm mode |
| Site HTML changes break scraping | Isolate scraping in one `LyricsifyClient`; add tests with saved HTML fixtures |
| Rate limiting / IP ban | 1–2s delay, backoff, batch only on user action, never loop silently |
| Scoped storage blocks `.lrc` writes | SAF tree URI (user picks folder once) |
| Wrong lyrics downloaded | Confidence threshold + manual review queue; never auto-download low-confidence |
| Session cookie expires | Detect 401/redirect → prompt WebView re-login |
| ToS / copyright | Personal-use tool; respect rate limits; don't redistribute lyrics; consider LRCLIB (open) as primary long-term |

## 10. Open questions for you

1. **Tech stack:** Native Kotlin (recommended for storage/MediaStore), Flutter, or KMP?
2. **Captcha reality check:** Can you test Lyricsify in an incognito window — does Download work without login? Does a captcha appear on login, download, or both? (This determines Phase 0.)
3. **Batch mode:** Fully automatic "download everything missing" or confirm each song manually?
4. **Fallback:** Lyricsify-only, or Lyricsify + LRCLIB fallback (recommended)?

---

*Next step after answers: scaffold the Android project (Gradle + Compose + Room) and implement Phase 0 recon checklist.*
