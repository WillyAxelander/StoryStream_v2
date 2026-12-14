# StoryStream v2 — Feature Checklist & Architecture Overview

Use this document to decide what the new, more focused app should look like.
Next to each feature, mark your choice and add any thoughts on the **Notes** line:

- `[x] Keep` — bring this into v2 as-is (or cleaned up)
- `[x] Change` — keep the concept, but rework how it works
- `[x] Remove` — drop it completely to keep v2 lean

---

## 1. Snapshot of the Old Project & Observed Pain Points

The existing `storystream` app is a **Flutter Android app** that converts EPUB, PDF, TXT, and scraped web fiction into audiobooks using a self-hosted **Kokoro-FastAPI** server (`/v1/audio/speech`). It uses a multi-stage pipeline (`Ingest → Split Chapters → Clean Text → Split Sentences → Pre-generate WAVs → Play`) backed by SQLite + local audio files.

### Main friction points spotted in the old codebase
- **High friction before you can listen:** You must import/scrape → clean/trim → batch-generate entire chapters → wait → play. There is no instant/streaming playback.
- **Storage bloat & rigid indexing:** Every sentence is stored as a separate uncompressed `.wav` file (`ch_00_s_001.wav`). Because files are keyed by `chapter_index`, splitting or modifying earlier chapters is blocked once any later chapter has audio.
- **Fragile web scraper:** Hardcoded CSS selectors for 5 sites (`Royal Road`, `ScribbleHub`, `NovelTrust`, `NovelLive`, `The Wandering Inn`) plus a 0.01-opacity WebView hack for Cloudflare.
- **Clunky voice & settings UX:** Voice ID is a manual text field (`af_heart`) rather than a dropdown fetched from Kokoro; `Settings` isn't accessible from the home screen (only from inside a project's chapter menu); there are two separate "speed" controls (generation speed in Settings vs. playback speed in Player); and the `autoBookmark` toggle in Settings isn't actually wired to the player.
- **Home screen scaling:** Loading the project list queries *every chapter's full text* for every project from SQLite up front.

---

## 2. Big-Picture Decisions (Decide These First)

Before picking individual features, these choices shape everything else:

### 2.1 Target Platforms
- [X] Android app only (like v1)
- [ ] Android + Windows desktop app (Flutter multi-platform)
- [ ] Desktop + Browser Extension (for reading web pages on PC)
- [ ] Mobile app + Browser Extension sharing the same Kokoro server
- **Notes:** So i have no clue what the best way is to implement the live text to voice features. So if it needs some kind of extra extention then that is what it needs. The idea is however that the feature is used on a mobile phone, so not on a desktop browser or application.

### 2.2 Primary Focus of the App
- [X] **Hybrid:** Both an Audiobook Library (books/chapters) and a Live Reader (web pages/selected text)
- [ ] **Live-First:** Instant read-aloud for web pages, selections, and pasted text, with lightweight saved items
- [ ] **Library-First:** Focused audiobook reader with a quick live-read tool on the side
- **Notes:** I would like to keep the audiobook stuff, maybe a bit more streamlined. The live reader is like a tool thats inlcuded with the app.

### 2.3 Kokoro TTS Setup
- [X] Self-hosted Kokoro-FastAPI server over LAN / Tailscale (same as v1)
- [ ] Add support for on-device / local Kokoro (offline without PC server) if feasible
- [ ] Support multiple TTS profiles/servers (e.g., Home LAN vs. Remote/Tailscale URL)
- **Notes:** So i believe i hadn't setup tailscale on the v1 version. That would be cool however, if it was possible to have it working externally from home lan. 

---

## 3. Existing Features (from Old `storystream`)

### 3.1 Library & Project Management

#### Multi-Project Library Home Screen
List of imported books/projects with source icon, chapter/audio readiness counts, sorted by last updated.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:** Maybe add filter options, so we can sort on alfabetical order. 

#### Project Rename & Delete
Rename a project or delete it along with all stored audio files and database records.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Project Archiving ("Finished Books" Record)
Marks a project as archived (dimmed, toggleable visibility), permanently deletes its audio and chapter text to free disk space, and keeps the title as a reading log.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:**

---

### 3.2 Content Import & Ingestion

#### File Import: EPUB
Import `.epub` files using EPUB spine/section boundaries as chapters.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:** 

#### File Import: PDF
Import `.pdf` files and detect chapter boundaries via regex heading heuristics.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### File Import: TXT
Import `.txt` files split into chapters on `# Title` markdown headings.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Multi-Chapter Web Fiction Scraper
Crawl a web novel chapter-by-chapter by following "Next Chapter" links into a saved project (site presets for Royal Road, ScribbleHub, NovelTrust, NovelLive, The Wandering Inn + generic fallback, max chapter cap, WebView fallback for Cloudflare).
- [ ] Keep | [X] Change | [ ] Remove
- **Notes:** *(Note: Could this be replaced or simplified by the new Live Web Page Reader in Section 4?)* Yes this could somehow be intergrated with the live variant. 

#### Incremental "Scrape More Chapters"
Remember `lastScrapedUrl` on web-scraped projects so you can append newly released chapters later without duplicating the last one.
- [ ] Keep | [X] Change | [ ] Remove
- **Notes:**  Again, maybe you could go to any new released chapters, and when you ask for the speech it recogzised the url and adds the new chapter or something. This is really not the focus however. More a nice to have.

---

### 3.3 Text Cleaning & Chapter Tools

#### Automatic Text Cleaner (Rule-Based)
9 built-in rules: strip page numbers, rejoin broken/hyphenated line breaks, strip repeated headers/footers, normalize smart quotes & dashes, collapse whitespace/blank lines.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Something like a text cleaner would be good. I did notice it sometimes removing stuff it shouldn't or the otherway around. But dont currently have great examples.

#### Batch "Process Chapters" (Trim Start/End Lines + Auto-Clean)
Dialog to strip `N` lines from the top/bottom of every chapter (e.g., recurring site headers/footers) and run the auto-cleaner from raw text without compounding.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Maybe make it easier to use. Give it better ui, and also include the other cleaning features. Making it easier to see what will be removed or changed.

#### Post-Import Regex Chapter Splitter
Dialog with live preview and editable regex to split one oversized chapter into multiple chapters.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:** I have to say, i dont really remember this feature, so i believe its a nice to have. UI was pretty bad however. So when its added it needs work.

#### Bulk "Remove Empty Chapters"
One-click cleanup to delete chapters with no text.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Important, but i believe the old version still had some bugs.

#### Chapter Text Editor (3-Tab: Raw / Cleaned / Sentences)
View read-only raw text, manually edit cleaned text (with overwrite protection), and preview how the sentence splitter breaks it up.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Was good to have, but again wasn't the best experience using it. Kind of fits with the whole cleaning ui not being great.

#### Abbreviation-Aware Sentence Splitter
Splits text into sentences while avoiding false breaks on abbreviations (`Mr.`, `Dr.`, `U.S.A.`), decimals (`3.14`), initials (`J. K.`), ellipses, and dialogue quotes.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Very small change. It worked quite well, but it might be good to still have a second look at it.

---

### 3.4 Audio Generation (Pre-Generation Pipeline)

#### Pre-Generate Audio per Chapter (Offline Caching)
Synthesize every sentence in a chapter and save audio to disk for offline playback later without needing the Kokoro server online.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Background Batch Generation Queue + Foreground Service
Queue single or multiple chapters to generate in the background while using other screens/apps, with an Android foreground notification showing sentence & chapter progress.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Two-Stage Stop (Soft Stop vs. Hard Stop)
1st tap finishes the current chapter then stops; 2nd tap aborts immediately and discards partial audio.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Delete & Regenerate Chapter Audio
Delete audio for a single chapter (keeping text) to edit text or regenerate with a different voice.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

So this whole part worked quite well, but again the ux could really use some work. The features themselves however were great.

---

### 3.5 Playback & Reading Experience

#### Synchronized Book View (Sentence Highlighting + Tap-to-Jump)
Scrollable view of the chapter text with the currently spoken sentence highlighted and auto-centered; tap any sentence to jump there immediately.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** There needs to be a failsave however to make sure accidental presses can easily be undone. 

#### Persistent Mini-Player Bar
Compact player bar pinned to the bottom of the app while browsing other screens; tap to expand full player.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** Keep the feature like its said in this sentence. It does need some work however. Since i dont believe its cleanly implemented at all.

#### Background Playback & Lock-Screen Media Controls
Keep audio playing with screen off or in other apps, with Play/Pause/Skip in the notification shade & Bluetooth headset controls.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Sentence & Chapter Transport Controls + Auto-Advance
Play/Pause, Next/Previous sentence (including rewinding across chapter boundaries), sentence scrubber slider, Next/Previous chapter, and automatic advance when a chapter finishes.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Per-Project Playback Settings (Speed, Pitch, Font Size)
Remember playback speed (`0.9x`–`3.0x`), pitch (`0.75x`–`1.1x`), and reader font size per book.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Auto-Bookmarking & Resume
Automatically save the current chapter + sentence on pause/stop/completion and resume from that exact spot next time.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** But again, make sure that accidental presses dont lose progress. 

#### Screen Wake Lock While Playing
Keep the phone screen awake while actively playing on the full player screen.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Floating System Subtitle Overlay (with Click-Through Lock)
Android system overlay (`SYSTEM_ALERT_WINDOW`) that floats a smooth, horizontally scrolling `[prev | current | next]` subtitle ticker over other apps. Includes a notification toggle (`Hide` / `Lock` / `Unlock`) where Lock removes the background box and makes touches pass through.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** I still really like the idea of it, but it just doesn't work or is not implemented well. Also a nice to have and not most important.

---

### 3.6 Settings

#### Kokoro Server URL & Connection Health Check
Configure server URL and test connectivity (`/health`).
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Light / Dark Theme (System Follow)
Material 3 light and dark themes following device setting.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** The whole theming needs work. Atleast a whole new appearance, and maybe even a new engine.

---

## 4. NEW Feature Ideas — Live TTS (Web Pages & Text Selection)

This is the major new direction: **instant, on-demand TTS** without having to create a project or wait for batch generation.

### 4.1 Core Engine: Streaming / Lookahead Live Playback
**How it would work:**
Instead of waiting for a whole chapter/page to finish generating before audio starts:
1. Text is cleaned lightly and split into sentences (or short 1–2 sentence chunks).
2. Sentence 1 is sent to Kokoro immediately → playback starts in **~0.5–1.5 seconds**.
3. While sentence 1 plays, a background **lookahead buffer** pre-fetches the next 2–3 sentences ahead so playback transitions seamlessly with zero gaps.
4. Generated audio is cached in a rolling temp cache for the session, so you can rewind, pause, or jump back without re-synthesizing.
5. **Bonus:** This exact same engine can also power *Book/Library playback* ("play immediately while caching to disk"), eliminating the mandatory wait-to-generate step for books too!

- [X] Keep | [ ] Change | [ ] Remove
- **Notes:** Sounds perfect. Ofcourse it needs to beable to be paused and continued also on the live variant, while it still continues the generation.

---

### 4.2 Live Web Page Reader ("Select a page and TTS it")

Below are the different ways selecting and listening to a webpage can work. You can pick one or combine several:

#### Option A: In-App Reader Browser (Built-in WebView)
**How it would look:**
- A dedicated **Browse / Live** tab with an address bar, bookmarks, and history.
- Browse to any webpage (articles, documentation, blogs, Reddit, web novels). Because it's a real WebView, logins, cookies, and Cloudflare work naturally without scraping hacks.
- A floating **"Read Page"** button extracts the main article content using **Readability.js** (automatically stripping navbars, sidebars, ads, and footers).
- Two display options while reading:
  - **In-Page Highlighting:** Injects JS to highlight the currently spoken sentence/paragraph directly on the webpage and auto-scrolls with it. Tap any paragraph on the page to start reading from there.
  - **Reader View:** Switches to a clean, distraction-free text view (identical to the audiobook player view, with font size controls and sentence tapping).
- **Optional:** Auto-detect a "Next Chapter / Next Page" link so if you're reading a web novel live, it can seamlessly load and keep reading the next page.

- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** I think this might be the best option actually. Putting it in the app itself. So you start out with just showing the page. And then maybe you have diffrent tools to select the actual text you want to be spoken. Either by getting a specific div automatically or just selecting a paragraph you want to be read outloud. Maybe we you can save profiles for specific websites, so its really easy to do the same on the following page.

#### Option B: Android Share Sheet ("Share URL → StoryStream")
**How it would look:**
- While reading in Chrome, Firefox, or any app on your phone, tap **Share → StoryStream**.
- StoryStream catches the URL, extracts the readable page content (via HTTP + Readability, falling back to WebView if blocked/JS-rendered), and starts streaming TTS right away.
- Zero copy-pasting URLs.

- [ ] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Option C: Desktop Browser Extension (Chrome / Edge / Firefox)
**How it would look (if you also want this on PC):**
- Click the StoryStream toolbar icon on any webpage → extracts article text with Readability.js → highlights sentences right in your normal browser tab and streams audio directly from your local Kokoro server (with a floating mini-bar for Play/Pause, Skip, Speed, Voice).
- Could also include a "Send to Phone" button if paired with the mobile app.

- [ ] Keep | [ ] Change | [ ] Remove
- **Notes:**

---

### 4.3 Live Text Selection Reader ("Select a text and TTS that part")

Below are the ways selecting specific text and speaking just that part can work:

#### Option A: Android System Text-Selection Menu (`ACTION_PROCESS_TEXT`)
**How it would look:**
- In **any Android app** (Chrome, PDFs, Reddit, Discord, Notes, Kindle, email), long-press and highlight any text.
- Right next to *Copy / Share / Select All*, Android's floating toolbar shows **"Read with StoryStream"**.
- Tapping it opens a lightweight **compact floating sheet / mini-player** (no need to leave your app completely or create a project) and immediately streams TTS for just that selected text, with Play/Pause, sentence skip, and speed controls.
- Dismissing it returns you straight to the app you were reading.

- [ ] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Option B: Selection Inside the In-App Browser
**How it would look:**
- Inside StoryStream's built-in browser (Section 4.2 Option A), highlight any text on the page → a **"Read Selection"** action appears right in the selection bar.
- Speaks only the highlighted passage (or offers **"Read from here"** to start reading the rest of the page starting at your selection).

- [ ] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Option C: Quick Speak / Clipboard Scratchpad
**How it would look:**
- A fast "Quick Read" box on the Live tab: paste any text (or tap a one-click **"Read Clipboard"** button) and hit Play immediately.
- Great fallback for apps that restrict text-selection menus.

- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** So besides the select option in the inapp browser, you also have like you said a box where you can put in whatever text and it can be read out. Maybe add an optional clean button. 

#### Option D: Desktop Selection Trigger (Browser Right-Click + Global Hotkey)
**How it would look (if targeting Windows/PC):**
- **In browser:** Highlight text → right-click → **"Read selection with Kokoro"**.
- **System-wide on Windows:** Highlight text in *any* app (PDF, Word, VS Code, browser) → press a global hotkey (e.g., `Ctrl+Shift+R`) → copies selection and speaks it immediately via Kokoro.

- [ ] Keep | [ ] Change | [ ] Remove
- **Notes:**

---

### 4.4 Bridging Live Mode & Library Mode

#### Lightweight Live History & "Save to Library"
**How it would look:**
- Live reads (web pages & selected snippets) don't clutter your main book library.
- Keep a small rolling **Recent Live Reads** list (e.g., last 20 URLs/snippets with their resume position) so if you close the app mid-article, you can pick it back up.
- One-tap **"Save to Library / Download Offline"** button on any live webpage if you decide you want to keep it permanently or pre-generate it for offline listening.

- [ ] Keep | [X] Change | [ ] Remove
- **Notes:** This can maybe be merged together with the profile idea i mentioned earlier. So instead of it being a profile, it becomes an book added to the library. 

---

## 5. Suggested Improvements & Quality-of-Life Features

Ideas that directly fix pain points from the old app or nicely complement the new one:

#### Dynamic Voice Picker & Voice Preview (from Kokoro API)
Fetch available voices directly from Kokoro's `/v1/audio/voices` endpoint into a searchable picker, with a "Play sample" button — and optionally support Kokoro's **voice blending** (e.g., `af_heart+af_bella`).
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Although a lot of voices is cool i notices i always used the same one in the end. af_heart pitched down to 0.9. So i am kind of thinking of just locking that one in as the the standard voice and removing the ability to change that. 

#### Compressed Audio Storage (MP3 / Opus instead of WAV)
Request `mp3` or `opus` from Kokoro-FastAPI instead of uncompressed `wav`. Cuts storage usage by **~80–90%** (e.g., a 1 GB book drops to ~100 MB) and speeds up transfers over Wi-Fi/Tailscale.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** That sounds amazing, that was a big problem in the old app that the books took quite some room.

#### Unified Speed Control
Merge the confusing two speed settings into one clear speed model (either always generate at `1.0x` and adjust playback speed smoothly in the player, or clearly separate default voice speed vs. player tempo).
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** Agreed. I would like to change the default generation speed to something like 1.2x. This is done in the background, but i want this because 1.0x is just to slow. So the default 1.0 for the user is actually 1.2 that its generated at. 

#### Stable Chapter IDs (UUIDs instead of Index Paths)
Store chapter audio under a unique `chapterId` instead of `ch_00`, `ch_01`. Fixes the old restriction where you couldn't split, delete, or reorder chapters once later chapters had audio.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:**

#### Sleep Timer
Auto-pause after X minutes (e.g., 15 / 30 / 45 / 60 min) or at the end of the current chapter, with a gentle fade-out.
- [ ] Keep | [x] Change | [ ] Remove
- **Notes:** Not sure if i want this. Since for audiobooks you kind of dont want to miss the story, so falling asleep somewhere in the middle just makes it confusing where i was.

#### Custom Pronunciation / Find-and-Replace Dictionary
Global or per-book text substitution rules applied right before TTS (e.g., fix fantasy character names, acronyms like `HP → hit points`, or strip recurring watermarks/symbols like `[System]`).
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** Falls under nice to have though. But does fit in the rework for the ui.

#### Export Audio (Chapter or Full Book)
Merge generated chapter/book audio into a single `.mp3` / `.m4b` file to export or play in other audiobook apps.
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** Very low on the nice to have list

#### Storage Usage Manager & Cleanup
Show how much disk space each book's cached audio is using, with easy one-tap "Clear audio for finished chapters" (e.g., automatically or manually delete audio for chapters you've already listened past).
- [x] Keep | [ ] Change | [ ] Remove
- **Notes:** Yep, thats handy.

#### Accessible Settings & Server Status Indicator
Put Settings directly on the main app bar / navigation bar, with a subtle live indicator showing whether your Kokoro server is currently reachable.
- [X] Keep | [ ] Change | [ ] Remove
- **Notes:** Definitly important for the live feature to have.

---

## 6. Freeform Notes / Other Ideas

Add anything else you know you want to change, remove, or build:

- 
