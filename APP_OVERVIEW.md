# StoryStream v2 — App Overview & Feature Blueprint

This document summarizes the agreed vision for **StoryStream v2**, based on your review of [FEATURES.md](file:///X:/Projects/Hobby/Storystream/storystream_v2/FEATURES.md). It defines what the new, focused **Native Android** app will do, how its screens and workflows fit together, the chosen tech stack, and what is deferred to Phase 2.

---

## 1. Core Identity & Guiding Principles

StoryStream v2 is a **personal Native Android (Kotlin + Jetpack Compose) audiobook & live TTS reader** powered by your self-hosted **Kokoro-FastAPI** server (over home LAN or remotely via Tailscale).

### What makes v2 cleaner and better than v1
- **Instant playback, zero mandatory waiting:** A unified **streaming / lookahead TTS engine** starts reading in ~1 second while continuing to buffer ahead in the background (even while paused). Books can still be pre-generated for offline listening, but you're no longer forced to wait for a full chapter before hitting Play.
- **Opinionated, clutter-free defaults:** Your go-to voice profile (**`af_heart`**, generated at **`1.2×`** in the background and baseline-pitched to **`0.9×`**) is locked in code. To you, that sounds like normal **`1.0×`**, with zero voice/generation-speed clutter in Settings.
- **80–90% smaller storage + flexible chapters:** Requests compressed **MP3/Opus** from Kokoro instead of raw WAV, and keys chapter audio by **UUID** instead of chapter index so splitting, deleting, or reordering chapters never breaks existing audio.
- **Built-in Live Reader replaces the fragile scraper:** Instead of maintaining hardcoded scrapers and hidden WebViews, you browse pages normally inside the app, pick what you want read (automatically, by tapping a container, or by highlighting text), and optionally turn any site into a **Web Book** in your library.
- **Protected reading progress:** Double-tap to jump + an **"Undo jump"** safety net ensures accidental touches never lose your place.

---

## 2. App Structure & Navigation

A clean, modern UI built around **two primary tabs**, a **top bar with live server status + Settings**, and a **cleanly integrated persistent Mini-Player**:

```
┌─────────────────────────────────────────┐
│ StoryStream         [● Online] [⚙]     │  ← Live Kokoro status dot + 1-tap Settings
├─────────────────────────────────────────┤
│                                         │
│         Active Tab Content              │
│       (Library  or  Live)               │
│                                         │
├─────────────────────────────────────────┤
│  ▶  Chapter 12 · Book Title       [⏸]  │  ← Persistent Mini-Player (taps to expand)
├─────────────────────────────────────────┤
│      [ 📚 Library ]   [ 🌐 Live ]       │  ← Bottom Navigation
└─────────────────────────────────────────┘
```

- **Server Status Indicator (`● Online` / `● Offline`)**: Visible from the top bar so you always know whether Kokoro is reachable (crucial for Live mode and Tailscale usage). Tapping it opens **Settings** or retries the connection.
- **Persistent Mini-Player**: Built into the root scaffold layout (no awkward nested-navigator hacks), showing current title/source (whether playing a Book or a Live session), thin progress bar, and Play/Pause. Tapping expands the full **Player**.

---

## 3. MVP Features (Phase 1)

### 3.1 Library & Books
- **Library Home Screen**:
  - Lists active books with source badge (`EPUB`, `PDF`, `TXT`, `WEB`), chapter count, audio readiness progress, and cached storage size.
  - **Sort & Filter**: Sort by *Last Updated* or *Alphabetical (A–Z)*; toggle archived books.
  - **Actions**: Rename, **Archive** (permanently wipes audio + chapter text to free space while keeping the book as a dimmed "finished" record), and Delete.
  - **Lightweight queries**: Only loads book metadata/counts for the home screen — never pulls full chapter text into memory until a chapter is opened.
- **Content Import**:
  - Import **EPUB** (spine sections), **PDF** (heading heuristics), and **TXT** (`# Title` chapters).
  - Create **Web Books** directly from the in-app Live Browser (see §3.3).
- **Storage Manager & Cleanup**:
  - Displays disk space used per book (and total app audio cache).
  - One-tap **"Clear audio for finished chapters"** (deletes cached audio for chapters before your current bookmark while keeping text intact).

### 3.2 Unified Streaming & Offline Audio Engine
- **Kokoro Client**:
  - Fixed voice `af_heart`, generation speed `1.2×`, output format `mp3` (or `opus` depending on Kokoro-FastAPI + Android decoder support; MP3 is universally rock-solid).
  - Supports **Primary URL** (e.g., Home LAN) + optional **Fallback / Tailscale URL** (automatically tries the second URL if the first isn't reachable — handy when leaving home Wi-Fi!).
- **Lookahead Streaming Player** (powers Live mode, and optionally instant book listening):
  - Splits text into sentences and requests sentence `N` immediately.
  - Starts playback as soon as sentence `N` arrives while a background worker pre-fetches `N+1, N+2, ...` into a rolling cache.
  - **Pausing playback does NOT stop buffering** — generation continues filling the buffer so resuming is instant and smooth.
- **Offline Batch Pre-Generation (Books)**:
  - Queue single or multiple chapters to generate in the background via an **Android Foreground Service** (with live chapter/sentence progress notification).
  - **Two-stage stop**: 1st tap finishes the current chapter then stops; 2nd tap aborts immediately and discards partial audio.
  - **Delete & Regenerate** audio for any single chapter (keeping text).
  - **UUID-based storage**: Audio lives under `projects/<projectId>/chapters/<chapterUuid>/` instead of index folders.

### 3.3 Live Reader & Web Books
Everything lives cleanly inside the **Live** tab (no external Android intent complexity):

1. **In-App Reader Browser (WebView)**:
   - Standard address bar, back/forward, bookmarks, and recent pages.
   - Real WebView with persistent cookies — logins, dark-mode preferences, and Cloudflare challenges work naturally.
   - **Three ways to pick what gets spoken**:
     - **Auto-Extract ("Read Page")**: Injects Readability.js to extract clean article text automatically.
     - **Tap-to-Pick Container**: Toggle "Pick area" mode → tapping highlights DOM blocks (`<div>`, `<article>`, `<section>`) on the page so you can choose the exact text container to read.
     - **Select Text / Paragraph**: Highlight text or tap a paragraph → **"Read Selection"** (speaks only that part) or **"Read from here"** (speaks from that point onward).
   - **Reading View & Controls**: Play/pause, skip sentence, speed/pitch, and either in-page sentence highlighting or a clean distraction-free Reader View toggle.
2. **Site Profiles → Library Web Books**:
   - When you pick a container (and optionally a "Next Chapter" button) on a site, you can **save that site profile** so subsequent pages on that domain work with one tap.
   - One-tap **"Add to Library as Web Book"** promotes the story into your Library (linking the site profile, current URL, and saved chapters). From there, you can keep reading live chapter-by-chapter *or* batch-crawl & pre-generate chapters for offline listening using the exact same profile.
3. **Quick Read Box**:
   - Fast scratchpad right on the Live tab: paste any text (or tap **Paste from Clipboard**), optionally hit **Clean**, and hit **Play** immediately via the streaming engine.

### 3.4 Text Cleaning & Chapter Preparation Studio
Replaces v1's scattered dialogs and clunky 3-tab editor with a single cohesive **Prepare / Clean** flow:
- **Visual Before / After Diff Preview**:
  - Pick any sample chapter and see **inline highlights** of what will be removed (red strikethrough) or changed (green) *before* applying to the book.
  - **Toggleable Rules**: Enable/disable individual cleaning rules (page numbers, broken/hyphenated line breaks, repeated headers/footers, quote/dash normalization, whitespace) plus **Trim N lines from start / end** — so if a rule over-removes something on a specific book, you see it immediately and toggle it off.
  - Always computes from `rawText` so re-running never compounds.
- **Streamlined Chapter Editor**:
  - Clean single-screen editor with quick switches for *Edit Text*, *Compare with Raw*, and *Sentence Preview*.
- **Bug-Free "Remove Empty Chapters"**:
  - Safely removes blank chapters without index/audio desync (made trivial by UUID chapter IDs).
- **Audited Sentence Splitter**:
  - Review and harden edge cases (abbreviations, dialogue quotes, brackets, ellipses, numbers, section breaks).

### 3.5 Audiobook Player & Progress Safety
- **Synchronized Book View**:
  - Full scrollable chapter text, currently spoken sentence highlighted and auto-centered.
  - **Accidental-Tap Failsafe**:
    - **Double-tap** any sentence to jump there (single tap does nothing, preventing stray scroll taps).
    - Whenever position jumps (double-tap, slider scrub, or chapter switch), a brief floating **"Undo jump (back to sentence X)"** pill appears, backed by a short **jump history stack** so you can always step back.
- **Protected Auto-Bookmarking**:
  - Saves chapter + sentence automatically on pause/stop/complete, while storing the previous bookmark in memory/DB so an accidental jump can't silently destroy your real reading spot.
- **Transport & Controls**:
  - Play/Pause, Previous/Next sentence (with cross-chapter rewind), sentence scrubber, Previous/Next chapter, automatic advance to next chapter.
  - Background playback with Android lock-screen media notification & Bluetooth headset controls.
  - Per-book playback adjustments: Speed (relative to the `1.2×` baseline), Pitch (relative to the `0.9×` baseline), and Font Size.
  - Screen wake lock while playing on the full player screen.

### 3.6 Settings (Minimal & Focused)
Because voice and generation speed are locked in code, Settings stays ultra-clean:
- **Kokoro Server URL** (Primary LAN URL + optional Secondary/Tailscale URL) + **Test Connection**.
- **Theme** (System / Light / Dark + custom app color palette).
- **Storage Overview** (total cache size, clear temp live cache).
- **Auto-Bookmark toggle** (actually wired up this time!).

---

## 4. Phase 2 — Nice-to-Have Roadmap

Clearly parked out of Phase 1 so the core app ships clean, fast, and bug-free first:

1. **Custom Pronunciation / Find-and-Replace Dictionary** — Global and per-book substitution rules (e.g., character names, `HP → hit points`, stripping `[System]` tags) plugged directly into the Cleaning Studio's diff preview.
2. **Floating System Subtitle Overlay (Re-engineered)** — Smooth scrolling subtitle ticker over other apps with click-through Lock/Unlock, built properly without v1's brittle multi-engine quirks.
3. **Post-Import Regex Chapter Splitter** — Redesigned UI with presets (e.g., `Chapter N`, `Part I`, custom regex) and clear split preview.
4. **Smart URL Recognition for Web Books** — Visiting a newly released chapter URL in the Live Browser automatically recognizes the matching Web Book and offers to append & sync it.
5. **Export Audio (`.mp3` / `.m4b`)** — Low-priority utility to merge a chapter or book into a single exportable audio file.

### Explicitly Dropped (Not Planned)
- Desktop app & desktop browser extension
- Android Share Sheet & external-app `ACTION_PROCESS_TEXT` triggers
- Voice picker / generation speed UI
- Sleep timer

---

## 5. Tech Stack (Decided): Native Android

StoryStream v2 will be built as a **Native Android app** in **Kotlin** — moving away from Flutter to eliminate plugin/bridge friction and get first-class support for WebView DOM interaction, streaming media playback, foreground services, and (in Phase 2) a native floating subtitle overlay.

### Core Libraries & Architecture
- **Language & Async:** Kotlin + Coroutines / Flow
- **UI & Theming:** **Jetpack Compose** + custom Material 3 design system (fresh look & dark/light themes)
- **Audio & Media Controls:** **AndroidX Media3 (ExoPlayer + MediaSessionService)** for gapless dynamic streaming playlists, pitch/speed adjustment, background playback, and lock-screen / Bluetooth controls
- **Persistence:** **Room (SQLite)** for projects, chapters (UUID-keyed), site profiles, bookmarks, and settings; DataStore for lightweight preferences
- **Networking:** **OkHttp** (Kokoro-FastAPI HTTP client with LAN + Tailscale fallback & health checks)
- **Live Browser:** Native Android **`WebView`** + `@JavascriptInterface` + injected **Readability.js** & DOM element picker
- **Background Generation:** Native Android **Foreground Service** (`dataSync`) with live sentence/chapter progress notification
- **Document Parsing:** Native/JVM EPUB & PDF extraction (e.g., ZIP/XHTML parser for EPUB, PDFBox-Android for PDF)
- **Phase 2 Subtitle Overlay:** Single-process native Android `WindowManager` Compose view (no secondary engine or isolate serialization)

---

## 6. Suggested Build Milestones

We can build v2 in clean, testable slices:

1. **Milestone 1 — Foundation & Kokoro Streaming Engine:** Project scaffold, custom theme, Settings + Server Status indicator (LAN/Tailscale), Kokoro MP3 client (`af_heart`, `1.2×` gen, `0.9×` pitch), and the lookahead streaming audio player.
2. **Milestone 2 — Quick Read & Player UX:** Quick Read paste box, full Player with synchronized Book View, double-tap + Undo-jump failsafe, persistent Mini-Player, and background media controls.
3. **Milestone 3 — Library & Offline Books:** SQLite schema (UUID chapters), EPUB/PDF/TXT importers, Library home (sort/filter/archive), offline batch generation queue + foreground service + two-stage stop, and Storage Manager.
4. **Milestone 4 — In-App Live Browser & Web Books:** WebView browser, Readability.js auto-extract, tap-to-pick container mode, text selection reading, saved site profiles, and "Add as Web Book".
5. **Milestone 5 — Cleaning Studio:** Unified visual before/after diff cleaner, toggleable rules, line trimming, streamlined chapter editor, bug-free empty-chapter removal, and hardened sentence splitter.
6. **Milestone 6 — Phase 2 Nice-to-Haves:** Pronunciation dictionary, reworked subtitle overlay, regex splitter UI, URL auto-append, audio export.
