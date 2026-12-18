# Port VocabFlow (Syll) to Android — Kotlin + Jetpack Compose

## Context
VocabFlow is a SwiftUI iOS app (~31k lines Swift, ~5.8k lines tests, 1,088 localized keys × 11 languages) backed by `syll/backend`. We want an Android client with the same behaviour, talking to the same backend contract (`backend/docs/FRONTEND_FLOW.md`). Decisions made:
- New sibling repo **`syll/android_app`** (own git repo).
- **Plain Android** (Kotlin + Compose), no KMP. Domain lives in a pure-Kotlin module (no Android imports) so KMP stays possible later.
- **Phased release**: core learning loop first; Challenge/Ranking/Custom words/Lab next; Premium (Play Billing) + Ads last because the backend has no Google Play endpoint yet.

The iOS app is the spec. It is a port, not a redesign: same screens, rules, copy and wire format. The iOS app and `docs/DESIGN_SYSTEM.md` / `docs/ui-mockup.html` decide when something is unclear.

## Status

### Phase 0 — Foundation (done)
- [x] Repo, Gradle modules (`app`, `core/domain`, `core/network`, `core/data`), version catalog, CI workflow
- [x] Design tokens (colors, spacing, radii, borders, typography, motion), `Motion` (= `MotionCoordinator`), theme
- [x] Core components: `ActionButton` kinds, `PrimaryButton`, `SecondaryButton` (+ `LocalActionContext`), `DestructiveButton`, `SmallButton`, `cardSurface`, `CardDivider`, `StatusScreen`
- [x] `ApiClient` + `ApiError` + `ApiJson` + `MultipartForm` + `KeystoreTokenStore`; iOS `APIClientTests` ported (MockWebServer)
- [x] `AppContainer`, `AppRoot` routing skeleton (splash → loading → auth / shell placeholders), `SplashView` on Rive
- [x] Localization converter + generated `strings_ios.xml` for 11 languages, per-app language via AppCompat
- [x] Debug design gallery: buttons, card, Rive timelines/state machines, Lottie confetti, reduce motion, languages
- [x] First build + `gradle wrapper` committed (AGP 8.10.1, compileSdk 36, Rive 11 for 16 KB page alignment)
- [x] Rive: Syllie moods play timelines by name (`SyllieView`); artboards driven by a view model use `BoundRiveArtboard` (see "iOS up to `eec8c20`")
- [ ] Spike on device: on-device speech recognition (implemented in Phase 1 step 5; still to measure on real devices)
- [ ] Remaining shared services: `FeedbackProviding` (haptics), `SoundEffects`, `SpeechProviding` (TTS) (moved to Phase 1 step 4)

### Phase 1 — Core loop (done; device checks open)
- [x] 1. Auth: `VocabApi`/`LiveVocabApi` (auth endpoints), `AuthStore`, `PasswordPolicy` + `PasswordRuleList`, log in / sign up + check email / reset password (2 steps), Google via Credential Manager (`-PgoogleServerClientId=…`). Change password + account deletion UI land with Profile (step 7). Apple: Phase 3 (done).
- [x] 2. `LearnerStore` (load/profile/plan/Premium parts), `LearningPlanStore`, `TopicCatalog`, `OnboardingStore` + `OnboardingView` (welcome, level, collection, topics, routine incl. `DailySpeakingToggle`, ready), `PlacementTestStore` + `PlacementTestView`, haptics (`FeedbackProviding`). Open: reminders are saved but not scheduled yet (`NoReminders`, step 7); "Start my first lesson" opens the app until practice lands (step 4); past the free topic limit nothing offers Premium (Phase 4).
- [x] 3. Home: `MainShellView` (NavigationBar; My Words/Profile placeholders until step 7, Ranking until Phase 2), `HomeView` (Daily Lesson card + ⓘ popover, extra-review footer, Learning section, pull to refresh), `DailyLessonStatus`, `LessonMascot`/`HomeSyllieView` (timelines, no view model), `ReviewLoadChoiceSheet` + ack + new-word override, button shimmer. Open: Start/Review/Practise/Change are wired with practice (step 4) and Focus/Random practice (step 7); session follow-ups (`consumeFollowUp`) come with `PracticeSessionStore`; LP pill with Ranking.
- [x] 4. Practice session: plan/task models with strict decoding, `TaskAttempt` + events, byte-stable `CommitBody`, practice endpoints (4a); `PracticeSessionStore` (daily chain, review-only, known check, recording flow, commit retry/conflict) with the iOS tests ported (4b); `PracticeSessionView` (planning/empty/failed, review preview, review finished, flow with pinned action bar), `TaskScaffold` + feedback panel + Syllie reactions, Choice, Cloze, Typing, Reorder, Match, Surgery, Learn card with "I know this word" (4c). `OfflinePlans` walks every template in the debug gallery.
  Motion parity (after step 5): the six word-intro recipes (`IntroMotionHost`, recipe picked from the spelling like iOS), cloze word flight, reorder drag-to-place with tile travel, surgery flying letters, review-preview entrances (scattered / word train, wiggle), stage cross-fade, feedback check bounce, hint pop-in, Syllie reaction settle, symbol swaps (`SymbolReplace`), rolling numbers, chip/day toggle colour animation, Home topic list and review-load panel animations. Still open: LP pill digits roll (Ranking, Phase 2).
- [x] 5. Speaking: `AudioClipPlayer` (download + cache, `MediaPlayer`, audio focus), `SoundEffects` (`SoundPool`), `VoiceRecorder` (`AudioRecord` → 16 kHz mono WAV via `WavFile`, 20 s limit, smoothed level), `MicrophonePermission` (denied = system stops asking), `OnDeviceSpeechTranscriber` (API 33+ on-device recognizer fed the take; else unavailable), `RecordingTaskView` (pulse button with voice halo/ripples, listening bars, all states and actions), `PronunciationScoreRing`, per-syllable colour reveal, scoring sweep, `PronunciationDetail`, `SpeakerWaveIcon`/`AudioPlayButton`; `PronunciationColoring` + `TranscriptMatcher`/`PronunciationScore` tests ported. The offline flow has a read-aloud task. Open: Speaking Practice from My Words comes with My Words (step 7); the Premium link under a free take is hidden until phase 4.
- [x] 6. Results: `PracticeResult`/`ResultTiles`/`ResultSheetModel`/`ResultDateText`/`CelebrationCounts`/`CelebrationVariant` in `core/domain` with `ResultTileTests` ported; `SessionFinishView` (two beats), `SessionCelebrationView` on `CelebrateV2` (no view model: the variant's flight + `fx_*` timelines from the start, crown or trophy at landing then `crown_sway`/`rays_spin`; matched by playing each timeline alone in the debug gallery's CelebrateV2 page), sound cues, copy pop-in, reduced-motion badge; `PracticeResultsView` (tiles counting up, legacy grid for an older backend, scope card, "Practice again"); `SessionResultDetailSheet` (bars, swatches, groups, next-review dates in the learner's zone). LP card/pill wait for Ranking (Phase 2); A word in the sheet opens its word page.
- [x] 7. My Words (`LearnerStore` paging/search with `LearnerWordsTests` ported, stats, Weak/Speaking/Random practice, word page with memory and speaking, device speech fallback via `SpeechPlayer`), Random Practice (word source + topics), Learn card "Other meanings"; Profile (level, focus, routine with speaking/auto-balance switches and the override, review pauses) with the Level/Focus/Routine editors and toasts; Settings (haptics, reduce motion, language, change password, log out, delete account); reminders scheduled with `AlarmManager` (`POST_NOTIFICATIONS` on 13+, rescheduled after reboot). Custom words (Add word, Manage added, "Words you added" has nothing yet) and the leaderboard switch are Phase 2.

### Phase 2 — Engagement features (done; device checks open)
- [x] a. Challenge domain: `ChallengeMap`/`ChallengeRunPlan`/commit/status models (unknown states lenient), `ChallengeHomeSummary`, `MatchMadnessEngine` (immutable state, same replay rules), `ChallengeBoardOrdering` (SHA-256 column order), `ChallengeBoardSlots`, byte-stable `ChallengeCommitBody` (keys sorted like iOS), sandbox plan + preview maps; challenge endpoints. Ported `MatchMadnessEngineTests`, `ChallengeBoardOrderingTests` (backend shared vectors), `ChallengeBoardSlotsTests`, `MatchMadnessBackendParityTests` (fixture `core/domain/src/test/resources/match_madness_parity.json`).
- [x] b. `ChallengeRunStore` (issue → start → play → commit, `PendingRun` in `KeyValueStore` settled on the next launch, run-active / conflict / expired / not-started recovery, sandbox) + `ChallengeMapStore`; `ChallengeRunStoreTests` and `ChallengeMapTests` ported.
- [x] c. Challenge UI: `ChallengeMapView` (pushed from Home, winding path, chapter banners, level nodes with the bobbing Start callout and unlock pop, next-chapter preview), `ChallengeLevelSheet` (bottom sheet; "Practise untimed" with TalkBack), `MatchMadnessGameView` (ready, board with stable slots, shake, combo/score, timer, TalkBack announcements, all failure screens, the clock re-read on resume), `ChallengeResultsView` (+ sandbox results) with `SyllieCelebrationView` (`Celebrate` artboard) and confetti. The iOS redesign removed the Home Challenge card, so Home has no entry point either; the debug gallery's "Challenge map" opens it (offline API answers commits there).
- [x] d. Ranking: models in `core/domain/ranking` (LP, Tier, `SessionEffort`), `RankingStore`, `RankingView` (Ranking tab: week, rank/percentile, LP info, join card, All / Around me as Material segmented buttons, report sheet kept hidden as on iOS), `RankingIntroSheet` and `EditPublicProfileSheet` (full-screen dialogs), LP across a daily chain in `PracticeSessionStore`, `ResultEffortCard` on results, "+N LP" on the celebration, lifetime LP pill on Home, avatar + name + Tier card on Profile, leaderboard switch in Settings. `RankingTests` ported.
- [x] e. Custom words: `CustomWord` models, input rules and `CustomWordEditDraft` in `core/domain/customwords`, `CustomWordStore`, `AddWordView` (one full-screen dialog with its steps: entry, lookup, not-a-word, meanings to pick/expand/edit, another meaning, confirmation), `CustomWordsView` ("Words you added": ⋯ menus, meanings sheet, remove confirmation), `CustomWordEditView`; "Add word" / "Manage added" on My Words. `CustomWordTests` ported.
- [x] f. Practice Lab: `LabLibrary` / `ResultLabFixture` decoding the bundled `practice_lab.json` / `results_lab.json`, `TemplateSandboxStore` + `PracticeSessionStore.startSandbox` (own store on the offline API), `PracticeLabView` (templates, Match Madness timed/untimed, results screens), `LabTaskView`; opened from Settings like iOS. `LabLibraryTests` ported.

Deviations in Phase 2:
- iOS relocates an edited example's highlight with `NLTagger` lemmas. Android has no on-device lemmatizer, so `EnglishInflection` matches regular inflections plus a table of irregular verbs, comparatives and plurals; a miss only means the learner keeps the word in its base form.
- The Practice Lab entry is in Settings in every build, as on iOS (the plan above said debug builds).
- Open: check Challenge, Ranking and Custom words against a live backend on a device (offline API returns errors for ranking and "not a word" for every lookup).

### Phase 3 — Sign in with Apple (done; device check open)
- [x] Web flow in a Custom Tab (`AppleWebAuth` builds the request and reads the callback, `AppleWebAuthTest`): Services ID as client ID (`-PappleServiceId=…`), `code id_token` + `form_post` + `email` scope like iOS, random `state`, SHA-256 nonce to Apple and the raw one to `POST /v1/auth/apple`. Apple posts to the backend's new `POST /v1/auth/apple/callback` (return URL, `-PappleRedirectUri=…`, production by default since it must be https), which 303s to `intent://callback?…;scheme=syll-apple` → `AppleSignInCallbackActivity` → `AppleSignIn`; closing the tab cancels silently (`MainActivity` resumes without a callback). Apple's black "Continue with Apple" button above Google's on the log-in screen. Setup: `ios_app/docs/AUTH_SETUP.md` §2.3 (Services ID, Supabase client IDs, `APPLE_ANDROID_PACKAGE`).
- Open: register the Services ID and return URL, deploy the backend, then sign in on a device (Chrome and one other browser as the Custom Tab provider).

### Phase 4 — Premium + Ads (done; Play Console and device checks open)
- [x] Backend (`syll/backend`): `POST /v1/me/subscriptions/playstore {purchaseToken, productId}` verified with `purchases.subscriptionsv2` (service account), `POST /v1/playstore/notifications` (Pub/Sub push, OIDC-checked, deduped by `messageId`), `source: playstore`, migration `0026_playstore`, `PLAYSTORE_*` env vars, `FRONTEND_FLOW.md` §16.4.
- [x] `PremiumPlan` with `premiumUntil`/`source` (lenient), `syncPlayStorePurchase` + `redeem` endpoints; `PremiumOffer`/`PremiumProduct`/`yearlySavingPercent` in `core/domain/premium` (`PremiumOfferTest`).
- [x] `PlayBillingClient` (`LivePlayBilling` on Billing 8, `NoPlayBilling`), `PurchaseStore` (listens from launch, syncs held purchases once the profile loads, `obfuscatedAccountId` = user id, acknowledges only after the server's 200 or `PLAYSTORE_PURCHASE_OWNED`); `LearnerStore.offersPremium`/`canRedeem`/`adoptPlan`/`redeem`. `PurchaseStoreTest` ports iOS `PremiumTests` (purchases).
- [x] `PaywallView` (full-screen dialog, two steps, key visual, Free vs Premium table, plan cards with saving pill and trial), Premium identity (`PremiumGradient`, `PremiumWash`, `PremiumWord`, `PremiumBadge`), `ProfileUpgradeCard`/`ProfilePremiumCard`, `PremiumPlanSheet` (bottom sheet; "Manage subscription" opens Play's subscription centre; App Store plans say so), `RedeemCodeSheet`. Entry points: Home (free words used up), Focus editor and onboarding (topic limit, locked collection), the free-limit session screen, the free read-aloud link, Profile.
- [x] Ads: `AdStore` (same rules, counter in `KeyValueStore`, `AdStoreTest`) and `AdMobInterstitials` (UMP consent, then Mobile Ads); after a session, when the shell reappears. Setup: `docs/PREMIUM_SETUP.md`.
- Deviations: Play has no "Sync" like `AppStore.sync()`, so restore re-reads Play's purchases; a purchase the backend calls invalid is left unacknowledged so Play refunds it (iOS finishes it). The legal copy names Google Play and drops Apple's 24-hour rule. Terms link comes from `-PtermsUrl` (iOS uses Apple's standard EULA).
- Open: Play Console products, RTDN topic and service account; replace the AdMob test IDs; buy, renew, cancel and refund with a license tester on a device; consent form in an EEA region.

### Learning journey and content reports (done; device checks open)
- [x] Contract: backend `FRONTEND_FLOW.md` §17–18; iOS commits on `feat/learning-journey-report`. `LearningJourney`/`JourneyPeriod` (`core/domain/journey`) and `ContentReportTarget`/`ContentReportRequest`, `TaskAttempt.reportExcerpt`/`canAppealAnswer` (`core/domain/report`); `learningJourney`/`submitContentReport` on `VocabApi`; `WordDetail.Meaning.edited`.
- [x] `LearningJourneyStore` (week summary, periods, paged `learningJourneyWords`; stale after 5 min or a new day, force-refreshed when the shell appears). Home's `LearningJourneyCard` after Learning: "See details" in the title, this week's new words with `recentWords` by name, and study days as a `StampCard` (slots = goal, one stamp per day learned; the goal counts days, never sessions; postmark when reached). The pushed `LearningJourneyView` (`ShellPage.LEARNING_JOURNEY`, redesign 7.1/7.3): the Material segmented row (Week/Month/All, default Month) under the title scopes the whole page; Canvas growth chart; "New words this …" from `period.newWordsByTopic` (optional: card hidden when missing): a 12 dp stacked bar and topic rows as its legend, each topic in its backend `color` (Ink 300 for own words, none or a bad value), 4 rows then "Show N more topics" (collapses on a period change); a row opens `TopicWordsSheet` (bottom sheet, glossary rows, pages of 30 from `learningJourneyWords(period, topicId | "none")` kept per `TopicWordsKey`, next page near the end, error row keeps loaded rows) → word detail; three activity tiles tinted by their art (stamps, done cards, review loop). Catalog topics decode an optional `color` (`Topic.markHex`, `HexColor`).
- [x] `ContentReportStore` (same key on resend) and `ContentReportSheet` (Material bottom sheet, no ✕; a snackbar confirms): the flag sits in `FlowHeader`'s slot opposite the ✕ (left on Android) in a real session; "Report a problem" at the foot of each open meaning in word detail and other meanings, hidden on edited meanings.
- Tests: `ContentReportTest`, `LearningJourneyDecodingTest`, `LearningJourneyStoreTest`, `ContentReportStoreTest` port iOS `LearningJourneyTests`/`ContentReportTests`.
- Open: check on a device (TalkBack on the day strip and chart, large font, RTL), and the sheet over a recording task.

### Year in Review (done; device checks open)
- [x] iOS `e0a5fed`; content and rules `ios_app/docs/year-in-review.md`, screens flow 11 of `ios_app/docs/ui-mockup.html`, contract backend `FRONTEND_FLOW.md` §20. `YearReviewResponse`/`YearReviewWire`, `YearReview.from` (pages: "no data, no page"), `YearEdition`, `YearPile` in `core/domain/yearreview`; `yearReview(year)` on `VocabApi`.
- [x] `YearReviewStore` (season, album years, one review per year; refreshed when the shell appears, reset on sign-out). Home's `YearReviewHomeCard` under the Daily card in season (art `drawable-nodpi/year_review_home_<issue>.jpg`, copies of the iOS @3x images); `YearReviewView` in a full-screen dialog: pages play on by themselves, hold pauses, start third back, the rest on, no autoplay with TalkBack, in the background or on the share page; the twelve pages; `YearStampSetCard` exported at 3× from an off-screen copy (`rememberGraphicsLayer`), shared through the FileProvider or saved to Pictures/Syll. Settings → Year in Review: from the server, or the four sample years.
- Tests: `YearReviewTest` ports iOS `YearReviewTests`, plus the route.
- [x] Stamp album in Profile (iOS 11.A1–11.A3): shelf of the newest three big stamps then "+N", the album page (one row per year, "New" on the season's year), one year in a full-screen dialog with "Look back at …", Share and Save image.
- Open: check on a device (TalkBack, large font, RTL, small screens).

### iOS up to `eec8c20` (2026-12-14; done)
- [x] Placement test graded on the device, stopping at the first failed level (`PlacementTest.minCorrectRatio`, `correctOptionId`); the result is saved with `PUT /me/levels`, never in onboarding. Simplified Chinese. `explanationLocale` = `uiLocale` = the app's language, on the public placement test too.
- [x] Finished part counted on the next opening (`FinishedPartCountView`), five short celebrations and three milestone scenes instead of `CelebrateV2`, word milestones, Settings → End of session, the `Launch` splash.
- [x] Puzzle: the main screen after the last piece, the sound button moving with its word, gallery labels that grow with the title. Crowded year labels on the journey's bars. `EnglishReadingOrder` for tasks in Arabic. An example's translation that repeats the sentence is hidden. Chunk Merge for words with syllables.
- Not ported: iOS's simulator now calls the live server by default; the Android emulator keeps `10.0.2.2:3000`. `tools/product_film` is iOS only.

### Log-in redesign and silent save (iOS `2c2d91c`, `3790ea0`)
- [x] Log-in choice page, email page, logo-only Apple and Google, the shorter consent note; the account step opens the email form directly. Silent save with the early celebration; the iOS store tests ported.

### New Welcome and journey card (iOS `d7f97b4`, Welcome part of `2c2d91c`, `5f80af9`)
- [x] `WelcomeScreen`: the `Welcome` artboard (view model `still`, `ready`, meanings drawn into `bounceMeaning`/`hideMeaning`/`sleepMeaning`), the greeting rising letter by letter once the stage has loaded, no consent note, "Log in" always there (signs out an account without a plan). `syllie.riv` re-copied; onboarding fades in like log-in.
- [x] Home's journey card: study days first ("This week · dates", "2/3 study days", one row of stamps, smaller postmark at the top), then "+N new words". Android keeps its own stamp drawing.

Deviation from the table below: settings use SharedPreferences behind `KeyValueStore` (synchronous like `UserDefaults`, which the ported stores assume) instead of DataStore.

## Stack
| iOS | Android |
|---|---|
| SwiftUI, `@Observable @MainActor` stores, `.environment` | Compose; store classes holding `StateFlow`/`mutableStateOf`, app-scoped, built once in `AppContainer` (manual DI, mirrors `VocabFlowApp.swift`), given to the UI through `CompositionLocal`s |
| `AppRootView` derives `RouteID`, swaps screens via `.id(route)` | `AppRoot` composable derives the same `RouteID` from store state, `AnimatedContent(targetState = route)`. No Navigation for root routing. Shell tabs = `Scaffold` + `NavigationBar`; pushed pages (`ShellPage`) = a small back stack in a `ShellStore` + `BackHandler` |
| `Codable` | kotlinx.serialization with custom serializers for: unknown template/variant fails the plan, unknown enum → `UNKNOWN`, optional new fields, `steps` decoded twice (`SessionPlan`) |
| `APIClient` actor (bearer, one refresh+retry on 401, backoff) | OkHttp + coroutines: `Authenticator` for the single refresh, `Mutex` around refresh, the same backoff; commit body encoded once to `ByteArray` so retries are byte-identical |
| Keychain | Android Keystore-backed AES key + DataStore (`TokenStore`) |
| `UserDefaults` | DataStore (Preferences) behind the same interfaces (`PreferencesStoring`, settings, `PendingRun`, ad counter) with in-memory fakes |
| `MotionCoordinator` | `Motion` object in a CompositionLocal: respects system "remove animations" (`Settings.Global.ANIMATOR_DURATION_SCALE` / `AccessibilityManager`) + in-app setting; `motion.perform/travel/stepTransition` equivalents |
| RiveRuntime (`syllie.riv`) | `app.rive:rive-android` — same `.riv`, same artboard / state machine / timeline names (Syllie, Loading, CelebrateV2, HomeSyllie). Moods are timelines; `Celebrate…` (session end) and `Launch` use their view models (data binding) |
| Lottie | `lottie-compose` (same `Confetti.lottie`) |
| AVAudioRecorder 16 kHz mono PCM | `AudioRecord` → WAV 16 kHz/16-bit mono (same upload, multipart) + level metering |
| SFSpeechRecognizer on-device (free plan) | `SpeechRecognizer.createOnDeviceSpeechRecognizer` (API 31+) fed the recorded file via `EXTRA_AUDIO_SOURCE` (API 33+); otherwise result `unavailable` (same path as `onDeviceRecognitionUnavailable`) |
| AVSpeechSynthesizer (`SpeechProviding`) | `TextToSpeech` en-US |
| CoreHaptics (`FeedbackProviding`) | `Vibrator`/`HapticFeedback` behind the same interface, wrapped by the settings-aware decorator |
| UserNotifications (`ReminderScheduling`) | WorkManager / AlarmManager + `POST_NOTIFICATIONS` permission |
| Sign in with Apple / Google (PKCE web) | Google: Credential Manager (`GetGoogleIdOption` with nonce) → `POST /v1/auth/google` (idToken + raw nonce). Apple: web OAuth in a Custom Tab, returned through the backend's `auth/apple/callback` (phase 3) |
| StoreKit 2 | Play Billing Library (phase 4, needs backend) |
| GoogleMobileAds + UMP + ATT | Google Mobile Ads SDK + UMP (no ATT on Android) |
| `Localizable.xcstrings` | `res/values-*/strings.xml` generated by a script (see Localization) |

minSdk 26 (recognizer features gated at 31/33), targetSdk latest, Kotlin 2.x, Compose BOM, Gradle version catalog.

## Repo layout (`syll/android_app`)
```
app/                      Android app: AppContainer, AppRoot, features/*, designsystem/*, platform/* (audio, speech, haptics, tokens, billing, ads)
core/domain/              pure Kotlin (JVM): models, PracticeTask/TaskAttempt, MatchMadnessEngine, ChallengeBoardOrdering, ResultTiles,
                          DailyLessonStatus, PronunciationBand/Coloring, PasswordPolicy, TranscriptMatcher, AnswerEvaluator…
core/network/             pure Kotlin: ApiClient, VocabApi (+ OfflineVocabApi fake), DTOs/serializers
core/data/                Android: DataStore/Keystore implementations
tools/xcstrings2android/  localization converter (Kotlin script or Python)
CLAUDE.md, docs/
```
Shared assets copied from `ios_app/VocabFlow/Resources/`: `Animations/syllie.riv`, `Confetti.lottie`, `Sounds/*.wav` → `res/raw`, `practice_lab.json`, `results_lab.json`, image assets (export from `Assets.xcassets` to vector/WebP).

## Porting rules
- Port file by file from the iOS source, keeping type and function names (`PracticeSessionStore`, `TaskScaffold`, `DailyLessonStatus`…) so the two apps can be diffed by name.
- Pure logic goes to `core/domain` first, with its XCTest suite ported to JUnit in the same step (`VocabFlowTests/*`: TaskAttempt, PlanDecoding, PracticeSessionStore, ResultTile, ScopeReviewLoad, TodayStatus, PronunciationScore, TranscriptMatcher, MatchMadnessEngine, ChallengeBoardSlots, ChallengeRunStore, Premium, Ranking, CustomWord, AppLanguage…). Fixtures (`PracticeFixtures.swift`, parity fixture of `MatchMadnessBackendParityTests`) become JSON files under `core/domain/src/test/resources`.
- Behavioural invariants to keep exactly (commit 422s otherwise): plan decode strictness, skipped/known tasks left out of commit, `knownLearnSteps`, daily auto-continue only when `withheldReason == null`, Match Madness refill/elapsedMs/goal rules + SHA256 column ordering, frozen commit body, `PendingRun` settle on next launch.
- Design tokens: port `DesignSystem/Tokens/*` (colors ramps ink/blue/green/coral/sun/grape, spacing, radii, typography, motion durations) 1:1 into Kotlin objects; build custom components (`PrimaryButton`, `SecondaryButton` with `actionContext`, `CardSurface` with `Borders.card`, `CardDivider`, `SelectChip`, `StatusPill`, `IconButton`, `ConfirmSheet`, `FeedbackActionPanel`…) on Compose foundation — do not use Material defaults visually. Forced light theme. Platform controls stay platform: Material3 `Switch`, `NavigationBar`, top-app-bar back arrow, `ModalBottomSheet` for sheets.
- RTL (Arabic): Compose handles start/end; never use `left/right` / absolute padding.

## Localization
- Script `tools/xcstrings2android` reads `ios_app/VocabFlow/Resources/Localizable.xcstrings` and writes `values-<locale>/strings.xml`: key → snake_case resource name (keep a stable mapping file), `%@`→`%s`, `%lld`→`%d`, positional kept, plural variations → `<plurals>` with CLDR categories, escape `'`/`@`/`?`. Locales: `vi`, `en`, `hi`, `es`, `ja`, `pt-rBR`, `ko`, `b+zh+Hant`, `th`, `ar`, `in` (Indonesian). Same rule as iOS: every key in every language; a lint/unit test fails on a missing one.
- iOS remains the source of truth for strings in phase 1–2; Android-only strings go in a separate `strings_android.xml` per locale.
- In-app language picker → `AppCompatDelegate.setApplicationLocales` (per-app language, `locales_config.xml`); default = device language like `AppLanguage.device`.
- `InfoPlist.xcstrings` permission texts → Android rationale strings.

## Phases

### Phase 0 — Foundation (~2 wk)
Gradle project + modules, CI (build + unit tests + lint), `AppContainer`, `AppRoot` routing skeleton, design tokens + core components, `Motion`, localization converter, `ApiClient` + `TokenStore` + `APIConfiguration` (emulator → `http://10.0.2.2:<port>`, device → production URL, override via BuildConfig), Rive/Lottie smoke screen (Syllie artboards play), Splash.

### Phase 1 — Core loop, first release (~6–8 wk)
1. Auth: email login/sign-up/password reset (2 steps), `PasswordPolicy` + `PasswordRuleList`, Google via Credential Manager, change password, account deletion. (Backend/Supabase: add the Android OAuth client ID as allowed audience — `docs/AUTH_SETUP.md`.)
2. `LearnerStore` (`GET /me`), onboarding incl. Placement test, Routine step with `DailySpeakingToggle`.
3. Home: `DailyLessonStatus`, Daily Lesson card + ⓘ popover, `LessonMascot`/HomeSyllie, `ReviewLoadChoiceSheet` + ack, follow-ups (`close(followUp:)` / `consumeFollowUp()`).
4. Practice session: `PracticeSessionStore` (plan → steps → commit, daily chain, review-only, known check / "I know this word"), `TaskScaffold` + all 7 task views (select, clozeSelect, typing, flyReorder, match, surgery, recording), `ReviewPreviewView`, `ReviewFinishedView`, Syllie reactions.
5. Speaking: recorder, upload, scored read-aloud (score ring, `PronunciationColoring`, `PronunciationDetail`), on-device fallback, Speaking Practice from My Words.
6. Results: `SessionFinishView` (CelebrateV2 + sounds), `PracticeResultsView`, `ResultTiles`, `SessionResultDetailSheet`, "Practice again".
7. My Words, word page, Profile (routine card, review pauses, auto-balance, override), Settings (language, haptics, motion, reminders), topic progress / Focus editor.
Free-plan limits are read and enforced from `plan.limits` already in phase 1 (topic limit, `free_limit` words, on-device-only speech), but the paywall shows "Premium coming soon" / is hidden until phase 4 (`offersPremium` false on Android).

Release: internal testing → closed testing on Play Console.

### Phase 2 — Engagement features (~4 wk)
Challenge (Match Madness: map, level sheet, run store, board slots, results with `SyllieCelebrationView`), Ranking/LP/Tier, Custom words (lookup, add, edit, delete), Practice Lab + results lab (debug builds).

### Phase 3 — Sign in with Apple on Android (~1 wk)
Web flow: Apple "Services ID" + redirect via Custom Tab, returning an ID token sent to `POST /v1/auth/apple` with the raw nonce. Until then, Apple-only users are told to use "Forgot password" to create a password (already supported by backend).

### Phase 4 — Premium + Ads (~3 wk app + backend work)
- **Backend (separate change in `syll/backend`)**: `POST /v1/me/subscriptions/playstore` `{purchaseToken, productId}` verified via Google Play Developer API, Real-time Developer Notifications (Pub/Sub push) endpoint, `source: playstore`, product ids config, `obfuscatedAccountId` = user id; update `FRONTEND_FLOW.md` §16.
- App: `PurchaseStore` on Play Billing (listen to purchase updates from launch, sync entitlements after profile loads, send to backend, acknowledge only after the server answers / on owned-invalid), `PaywallView` (2 steps), `ProfileUpgradeCard`/`ProfilePremiumCard`/`PremiumPlanSheet` (manage → Play subscription center), `RedeemCodeSheet`, Grape identity.
- Ads: `AdStore` + interstitial via Google Mobile Ads + UMP consent, same rules (`features.adEverySessions`, only for limited learners, never at launch).

## Risks / open items
- On-device speech recognition on Android varies by device; without API 33 file input or an offline en-US model, free takes show `unavailable`. Acceptable per the iOS design, but measure on target devices early (Phase 0 spike).
- Rive: timelines lose their names in some exports (`CelebrateShort`, `Launch`), so those artboards can only be driven by their view models. Keep the property names (`variant`, `perfect`, `accent`, `ready`) when re-exporting.
- Play Store policy: subscriptions must be bought via Play Billing; redeem codes are allowed only if not sold outside Play — check before phase 4.
- Keeping two clients in sync: add a "parity checklist" to both CLAUDE.md files; any contract change in `FRONTEND_FLOW.md` lists iOS + Android tasks.

## Verification
- `./gradlew test` — ported domain/network suites green, including the Match Madness backend parity fixture and plan decoding fixtures; localization completeness test.
- `./gradlew connectedAndroidTest` — Compose UI tests for routing (onboarding → Home → session → results) against `OfflineVocabApi`/MockWebServer.
- Manual end-to-end on emulator + one low-end and one Pixel device against the local backend: sign up, onboarding + placement test, daily session with known check and recording, results sheet, Arabic (RTL) and Vietnamese UI, reduced motion, killed-app challenge run settle.
- Side-by-side screenshot review vs iOS for each phase's screens before release.
