# Deep Cyber Mode — Integration Notes

## Build status (read this first)

`./gradlew assembleDebug` was **not run** in this session. The sandbox that produced
this zip has network access to GitHub only — `services.gradle.org`, `dl.google.com`,
`maven.google.com` and `repo.maven.apache.org` are all blocked, so Gradle itself can't
even download, let alone resolve dependencies or run KSP/Hilt annotation processing.

What **was** done instead, to still catch real mistakes before handing this to you:
- Every new/changed `.kt` file was compiled standalone with `kotlinc 2.1.21` against
  hand-written stub classes that match the real project's signatures exactly
  (`VideoItem`, `SearchRepository`, `VideoRepository`, `LibraryRepository`,
  `PreferencesManager`, plus minimal Room/Hilt/Dagger annotation stubs). All of it
  compiled with **zero errors** on the final pass.
- The scoring engine and query builder were smoke-tested with 5 sample videos
  (a Ghidra/malware deep-dive, a "hack WhatsApp in 2 minutes" clickbait video, a DEF
  CON talk, a "Top 10 programming languages" video, and a CVE write-up). Result:
  clickbait and the non-cyber "Top 10" video were correctly rejected, the three
  genuine cyber videos were ranked sensibly, a Red-Team-weighted profile correctly
  boosted the DEF CON/AD video to the top, and the query builder produced real
  multi-language output (confirmed Portuguese/Arabic/Ukrainian/French modifiers
  attached to the right terms).

**This is not the same as a real Gradle build.** Hilt's dependency graph, Room's
schema generation/migration validator, and KSP were never actually exercised — a real
`./gradlew assembleDebug` could still surface something this check couldn't catch
(e.g. a Hilt graph issue, a Room schema-validation error). If it does: paste the exact
error back and it'll get fixed from there.

To build: enable `services.gradle.org`, `dl.google.com`, `maven.google.com`,
`repo.maven.apache.org`, `plugins.gradle.org` in network settings (or just run this on
your own machine/Android Studio, where those are already reachable), then:
```
cd PlayTube
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

---

## What changed

### New files
- `domain/recommendation/DeepCyberRecommender.kt` — the engine: 17 sub-topics (13
  original + `DARK_WEB_RESEARCH`, `BLACK_HAT_OFFENSIVE_RESEARCH`,
  `CRYPTO_WEB3_HACKS`, `NEW_EXPLOITS_RESEARCH`), the extended lexicon, obscure-tool
  bank, 16-language modifier bank, `DeepCyberScorer`, `CyberQueryBuilder`,
  `CyberDiscovery` (epsilon 0.20 → 0.03), `CyberLearner`.
- `domain/repository/CyberInterestRepository.kt` — persistence port for learned
  sub-topic weights (fixes the "in-memory map, lost on restart" bug in the original
  artifact).
- `data/local/CyberInterestEntity.kt` + `CyberInterestDao.kt` — a new Room table
  `cyber_interests`, isolated from the general `user_interests` table the exact same
  way `shorts_interests` already is in this codebase, so Deep Cyber learning never
  pollutes (or gets polluted by) the normal Learned Topic Profile shown in Settings.
- `data/repository/CyberInterestRepositoryImpl.kt` — Room-backed implementation.
- `domain/usecase/UpdateCyberInterestsUseCase.kt` — called from `PlayerViewModel`
  alongside the existing `UpdateUserInterestsUseCase` call, so real watch time feeds
  back into the cyber sub-topic weights. No-op for non-cyber videos.

### Modified files
- `domain/usecase/GetRecommendationsUseCase.kt` — full rewrite. See "How the feed
  works now" below.
- `data/local/PlayTubeDatabase.kt` — added `CyberInterestEntity`, bumped version 17→18.
- `di/DatabaseModule.kt` — added the `cyber_interests` CREATE TABLE statement (both in
  the legacy-migration helper and the fresh migration 17→18), and a
  `provideCyberInterestDao()`.
- `di/RepositoryModule.kt` — bound `CyberInterestRepositoryImpl` to
  `CyberInterestRepository`.
- `ui/screens/player/PlayerViewModel.kt` — injected `UpdateCyberInterestsUseCase`,
  called it in `saveWatchProgress()` right next to the existing interest-learning call.

The 4 bugs from the original `DeepCyberRecommender.kt` artifact (wrong package, never
wired in, thin lexicon, in-memory-only learning) are all fixed above.

## How the feed works now

Every call to `GetRecommendationsUseCase`:
1. Loads your learned sub-topic weights from `CyberInterestRepository`.
2. Builds 7 long-tail queries via `CyberQueryBuilder` — sub-topic + term/obscure-tool +
   a modifier word, in a randomly chosen language each time (never a bare
   `"Cybersecurity"` search).
3. Gathers candidates from: those 7 searches, a 2-hop related-video graph off your 2
   most recent history videos, and up to 3 of your subscriptions' channel pages.
4. Filters out watched/blacklisted/AI-flagged/Shorts/live videos (same as before).
5. Scores everything with `DeepCyberScorer`: `0.45×Topic + 0.30×Depth + 0.25×Obscurity`,
   a small freshness term (near-flat, weight 0.05 — old DEF CON talks aren't
   penalized), then a tanh-bounded personalization boost from your learned weights.
   Hard-rejects: non-cyber, "hack any account"/"free fire"/prank-style clickbait,
   anything over the view/subscriber ceiling. Soft penalty (×0.7, not reject):
   "Top 10", "roadmap", "full course"-style framing.
6. Runs that scoring **strict first** (max 300k views / 500k subs, topic ≥0.55, depth
   ≥0.30). Only if that yields fewer than 15 results does it re-run the same
   candidate pool through the **relaxed** config (max 2M views / 5M subs, topic
   ≥0.35, depth ≥0.15). **There is no Trending fallback in this file anymore** — if
   both passes come up short, it returns however many (possibly zero) cyber
   candidates it found, honestly.
7. Interleaves the result to roughly 60% research/exploit content, 25%
   documentary/case-study content, 15% foundational/basics content.

## Known limitations — please read before assuming anything works

1. **Not actually build-tested** (see top of this file) — only standalone-compiled
   against stubs and logic-smoke-tested.
2. **`subscriberCount` is frequently `-1`/unknown at search stage** (this was already
   true in the original repo, not something Deep Cyber Mode introduced) — the
   obscurity score treats an unknown subscriber count as neutral-favorable (0.6)
   rather than penalizing it, since penalizing missing data would unfairly bury
   search-result candidates that happen to come from small channels.
3. **Language modifier translations are best-effort**, not reviewed by a native
   speaker of each of the 16 languages. The intent should be right (deep dive /
   write-up / research / documentary / conference talk / walkthrough) but phrasing in
   Urdu, Korean, Japanese, Chinese, Russian, Ukrainian, Turkish, Indonesian, and
   Nigerian Pidgin in particular should be treated as a first draft.
4. **`HomeViewModel.fetchTrending` (the only caller of this use case) still
   separately fetches generic YouTube Trending and appends it after recommendations**
   whenever recommendations are non-empty, and `loadNextTrendingPage`'s "load more" on
   the "All" tab still paginates through generic Trending pages, not more cyber
   content. Since this use case will now almost always return a non-empty list, your
   Home feed will lead with cyber content but can still show non-cyber Trending videos
   further down, and "load more" won't stay cyber-only. **This wasn't in the two files
   the master prompt named as the deliverable** (`DeepCyberRecommender.kt` and
   `GetRecommendationsUseCase.kt`), so I deliberately left `HomeViewModel.kt` alone
   rather than silently changing a third file. If you want the whole Home tab
   (including "load more") to be cyber-only end to end, say so — it's a small,
   contained follow-up in that one file.
5. Subscriptions and related-video-graph candidates aren't pre-classified as "cyber
   channel" — they go through the exact same hard gate as search results, so a
   non-cyber subscription simply contributes nothing rather than being special-cased
   out. This is simpler and, I think, equivalent in practice, but flagging the design
   choice in case you expected a separate allow-list.
6. The new `cyber_interests` table isn't wired into any existing backup/export
   feature (checked: no test or code currently hardcodes the Room table list, so
   nothing breaks, but if this app has a "backup my data" feature somewhere this table
   won't be included in it yet).
7. This replaces the general recommendation feed outright — it's not a toggle. If you
   want a way to switch back to the old general (non-cyber) feed on demand, that's a
   small follow-up (a preference flag + an `if` in `GetRecommendationsUseCase`).

## If the build fails

Paste the exact `./gradlew assembleDebug` error output and which file/line it points
to — nothing here was declared "verified" beyond what's described above, so a real
compile error is expected to be entirely plausible, not a sign something was hidden.
