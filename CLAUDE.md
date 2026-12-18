# CLAUDE.md

Guidance for Claude Code in this repository.

## Project

Syll (VocabFlow) for Android: Kotlin + Jetpack Compose port of the SwiftUI app in the sibling repo `ios_app`. Same backend (`backend`, contract in `backend/docs/FRONTEND_FLOW.md`), same screens, rules, copy and wire format. **The iOS app is the spec**; when unsure, read the Swift file of the same name. Port plan and phases: `docs/PORT_PLAN.md`.

## Commands

```sh
./gradlew test                            # JVM unit tests: core/domain, core/network, app
./gradlew :app:assembleDebug              # debug APK (backend: http://10.0.2.2:3000/ on the emulator)
./gradlew :app:assembleDebug -PvocabflowApiUrl=https://…/   # other backend (iOS VOCABFLOW_API_URL)
./gradlew :app:assembleDebug -PgoogleServerClientId=….apps.googleusercontent.com   # Google sign-in (backend Web client ID)
./gradlew :app:assembleDebug -PappleServiceId=…               # Sign in with Apple (Services ID; web flow via backend auth/apple/callback)
./gradlew :app:assembleRelease -PadmobAppId=… -PadmobInterstitialUnitId=… -PtermsUrl=… -PprivacyPolicyUrl=…   # Premium/ads (docs/PREMIUM_SETUP.md)
python3 tools/xcstrings2android/convert.py [--strict]        # regenerate strings from the iOS catalog
```

## Modules

- `core/domain`: pure Kotlin (JVM, no Android imports) so it stays testable and KMP-ready. Models and pure rules (`AppLanguage`, `practice/` tasks and results, `challenge/` Match Madness engine, `ranking/` LP and Tier, `customwords/`, `dailychallenge/` Puzzle Challenge rules, wire types and jigsaw cuts).
- `core/network`: pure Kotlin. `VocabApi` (= iOS `VocabAPI`, stores depend on it; `LiveVocabApi`), `ApiClient` (OkHttp + coroutines: bearer auth, one shared refresh on 401, refresh 60 s before expiry, backoff `500 ms << attempt` for retryable errors), `ApiError`, `ApiJson` (kotlinx.serialization: unknown keys ignored, missing optionals default), `MultipartForm`, `TokenStoring`.
- `core/data`: Android storage. `KeystoreTokenStore` (AES-GCM, Keystore key, excluded from backup) and `KeyValueStore` (SharedPreferences, the `UserDefaults` counterpart, with `InMemoryKeyValueStore` for tests/previews).
- `app`: Compose UI, stores, platform services.

## Architecture (mirrors iOS)

- `app/AppContainer` = iOS `VocabFlowApp.init`: builds every store once (held by `VocabFlowApplication`, so stores survive activity recreation) and wires callbacks. Views read stores via `Local…Store` composition locals (= `@Environment(StoreType.self)`), provided by `ProvideStores`.
- A coroutine started from `rememberCoroutineScope()` dies with its composable. When the work changes state that swaps that screen out (submitting the last answer, finishing a step), launch it from a scope that outlives the swap (the host's, or a store's app scope), or it is cancelled mid-request (iOS `Task {}` isn't).
- `OfflineVocabApi` (= iOS `OfflineVocabAPI`) answers every call without a backend; the debug Design gallery's "Flows (offline API)" runs screens on it with in-memory stores.
- Stores hold user-facing text as `UserMessage` (string resource or `ApiError`), resolved in the view with `.text()`; they have no Context.
- Stores are plain classes with Compose snapshot state (`mutableStateOf`), mutated on the main thread only (= `@Observable @MainActor`). Keep iOS names (`AuthStore`, `LearnerStore`, `PracticeSessionStore`…) and method names so the two apps can be compared by name.
- Saving a session is silent (iOS "The save is silent"): `PracticeSessionStore` commits as soon as the last task is answered (`startSaving`) and "Continue" (`leaveLastStep`) opens the results at once (`Stage.Celebrating` until the commit answers: title "Nice work", a skeleton for the tiles, the actions wait; a late milestone restarts the screen with its scene). `Stage.Committing` is left only for a review that may go on to new words and for a retried save.
- Welcome (`features/onboarding/WelcomeScreen.kt`, iOS `WelcomeScreen`): the `Welcome` artboard through `BoundRiveArtboard` (view model `still` = reduced motion, `ready` once the greeting is about to end; the three meanings are bitmaps set into its image properties so they are translated), on `SkyGradient`; the greeting's letters rise once the stage has loaded. No consent note; "Log in" is always there. `AppRoot` fades into onboarding and log-in (their sky reaches the top edge).
- Log-in (`features/auth`): `LogInPage` (the sky with Syllie, `LogInSky`, and the ways in) → `LogInEmailPage` → `ResetPasswordView`; the onboarding account step opens `LogInEmailPage` directly. `SocialSignInButtons` (logo only, its error right below) is shared by both.
- No navigation stack at the root: `app/AppRoot` derives a `RouteID` from store state and swaps whole screens with `AnimatedContent` (= `.id(route)` + transition). Changing a screen means changing store state.
- Contract invariants that cause 422s if broken must be ported exactly and tested: plan decode strictness (unknown template/variant fails the plan), skipped/known tasks left out of the commit, commit body encoded once (`ByteArray`) so retries are byte-identical, Match Madness rules (both board refills: `together`, `staggered`; issue sends `boardRefills`) + `ChallengeBoardOrdering`, Puzzle Challenge grading (`DailyChallengeRun` = backend `replayEvents`; fixture `puzzle_replay.json`). Parity fixtures are copied from the backend (`match_madness_parity.json`, `puzzle_replay.json`): copy again when its rules change. Port the iOS XCTest suite for each piece of pure logic in the same change (JUnit, fixtures as JSON under `src/test/resources`).

## Scope and level

- Spec: `ios_app/docs/scope-and-level-proposal.md`; contract: backend FRONTEND_FLOW §3.2, §13.2. Each collection is divided one way (`VocabCollection.organization`, backend `organizedBy`; without it Everyday counts as by level). Onboarding: Welcome → Collection (loads the public catalog) → Level (by level, optional test) or Topics (by topic, word counts, distinct total from `publicWordCount`) → Routine → Ready → Account; a topic collection sends no level (`PendingOnboarding.level` null). A level collection is learned whole (`topicIds` = every topic) with optional `priorityTopicIds`; a topic collection can learn one by one (`sequentialTopics`, `topicOrder`). `LearningScope.of(plan)` builds `PUT /me/scope` and `toJson()` leaves nulls and `organizedBy` out. No free topic limit. `EditFocusSheet` has two pages inside its dialog (Level, Learning order with a handle-drag list and TalkBack Move up/down); Home's level card is `LevelLearningSection`; word detail shows `LevelPill` after the status pill.

## Puzzle Challenge (code name Daily Challenge)

- Rules: `ios_app/docs/daily-challenge.md`; contract: backend FRONTEND_FLOW §19. One `DailyChallengeStore` drives every screen, fed by a `PuzzleSource`: `LivePuzzleSource` (`LocalDailyChallengeStore`) or `LabPuzzleSource` (the Practice Lab's on-device trial, `LocalLabPuzzle`, bundled `assets/daily_challenge.json` + `puzzle_set.json`, demo painting `drawable-nodpi/puzzle_demo.jpg`). The commit body is encoded once and kept until the server answers; unsent placements are kept and laid over every refreshed snapshot. A replay after running out of hearts needs a rewarded ad for free learners (`AdMobRewardedAds`, `-PadmobRewardedUnitId`). Sounds: `res/raw/challenge_*.wav`, copies of iOS (generated by iOS `tools/daily_challenge_sounds.py`).

## Year in Review

- Content, rules and editions: `ios_app/docs/year-in-review.md`; screens: flow 11 of `ios_app/docs/ui-mockup.html`; contract: backend FRONTEND_FLOW §20. History only. Domain in `core/domain/yearreview` (`YearReview.pages` is the one rule "no data, no page"; `YearPile` drives the review pile and its count). `features/yearreview`: `YearReviewStore` (`LocalYearReviewStore`), `YearReviewView` (pager in `YearReviewDialog`), the pages, `YearStampSetCard` (share image; `rememberYearStampSetExport` shares or saves it), `YearReviewHomeCard`, the stamp album (`YearStampAlbum.kt`: `YearAlbumShelf` on Profile under the puzzle shelf, `YearAlbumView` = `ShellPage.YEAR_ALBUM`, `YearAlbumYearView` full-screen dialog; years load with `loadMissing`, skeleton while loading, `YearReview.stampOf(entry)` if one failed), `YearEditionStyle` (the issue's look and the sample years). Home card art: copies of the iOS `home-<issue>@3x.jpg` (made by iOS `tools/year_review_backgrounds.py`).

## Design system

- `designsystem/tokens` ports iOS `DesignSystem/Tokens` 1:1 (`SyllColors`, `Spacing`, `Radii`, `Borders`, `Typography`); iOS pt = dp, text in sp. Use tokens, never literals. Light mode only.
- `designsystem/motion`: `MotionTokens` (iOS springs converted by `MotionSpec.Spring`: stiffness = (2π/response)², dampingRatio = dampingFraction) and `Motion` (= `MotionCoordinator`, via `LocalMotion`): honours the system "Remove animations" and the in-app setting. Animate with `motion.animation(…)`/`motion.travel(…)`, screen swaps with `motion.routeTransition`/`stepTransition`.
- Brand components follow iOS: `PrimaryButton` (Ink, depth edge), `SecondaryButton` (kind from `LocalActionContext`: outline 3D in practice, flat elsewhere), `ActionButtonKind`, `cardSurface()`, `CardDivider`, `StatusScreen`.
- Platform chrome is Android's, never a copy of iOS's (`designsystem/components/PlatformChrome.kt`): iOS `.large` sheets/editors → `FullScreenDialog` (title in the app bar, ✕ at the top right, the confirming button pinned at the bottom); ✕ always sits at the top right, flow headers included; short pickers → M3 `ModalBottomSheet` with its drag handle and no ✕; pushed pages → `PageScaffold` (large app bar + back arrow); confirmations → `AlertDialog` (`ConfirmSheet`); toasts → `Snackbar`; popovers → rich tooltip; plus Switch, NavigationBar, pull-to-refresh, time picker.
- Grid and spacing (iOS `DESIGN_SYSTEM.md` 4.3): 4 columns, 24 dp margin on every screen and sheet (`Spacing.screenGutter`), except 16 dp on screens under a practice progress header and their bottom bar (`Spacing.practiceGutter`, `PinnedActionBar(gutter = …)`; sheets, celebration and results stay 24), 16 dp gutter (`Spacing.gridGutter`: button pairs, two-column cards; the task panel is Syllie 1 + action 3). Gaps and padding only use 4 · 8 · 12 · 16 · 24 · 32, with no arithmetic on tokens except for optical alignment and touch targets. A secondary action is always below the primary; help for the current task (hints, "Show answer") is above it.
- Loading (iOS `DESIGN_SYSTEM.md` 5.7): content whose shape is known shows a skeleton (`designsystem/components/Skeleton.kt`: `SkeletonLine`, `SkeletonBlock`, `Modifier.skeletonSweep()` right after `cardSurface()`, `Modifier.skeletonAccessibility()`), never `CircularProgressIndicator`; that one is only for an action in progress (sign in, save, purchase).
- Sounds: `res/raw/*.wav` are copies of iOS `Resources/Sounds` (how they are made: `ios_app/design/sounds/README.md`). A celebration has one soundtrack per variant, scored to the animation's frames (file names in lower case, unlike iOS: `celebrate_dropsoft`). `SoundPool` cuts a sample off at 1 MB decoded (about 5.9 s of 44.1 kHz stereo). Play them through `SoundEffectsPlaying` (`settings.sounds`, wrapped by `SettingsAwareSoundEffects` for the Settings switch "Sound effects"); word audio is separate and always plays.
- Session parts: `SessionPart.split` (`core/domain`) cuts a plan into review, new words and new meanings; before each the store is in `Stage.Opening`, drawn by `PartOpeningView` inside the same flow as the steps (iOS `DESIGN_SYSTEM.md` 6.1). After another part it first counts that part's words (`FinishedPart`, `FinishedPartCountView`; not with reduced motion or TalkBack).
- End of a session (`SessionCelebrationView`): a random short variant (`CelebrationVariant.short`), or a milestone's own scene (`CelebrationMilestone`: collection, then Tier, then words from the commit's `wordMilestone`; the others get a card); rules and timing in `ios_app/docs/celebration-milestones.md`. Settings → End of session plays any of them.
- Launch: `SplashView` plays `Launch`; `AppRoot` builds the first screen only once Syllie has flown off.
- Illustrations: vector drawables generated from the iOS SVGs by `python3 tools/svg2vector/convert.py` (add the name to its `ART`; never edit the XML). The part openings use them, and Home's Daily card through `SpotTile(Illustration.…)` (`designsystem/components/Illustration.kt`). Tier badges (`tier_0…7_spot`, their own palette) are shown bare through `Illustration.tierBadge(level, key)`: 40 dp on `ProfileTierCard`, 24 dp after the name on a leaderboard row (`TierBadgeIcon`, nothing at level 0).
- Avatars (`AvatarView`): the name's first letter on an `avatar_*` pattern (`AvatarStyle.byKey`), generated by the same `convert.py` from the iOS `Avatars` assets (source: `ios_app/design/avatars/gen.py`).
- Design source: `ios_app/docs/DESIGN_SYSTEM.md` and `ios_app/docs/ui-mockup.html`. Design changes need approval first, as on iOS.
- Rive: `res/raw/syllie.riv` is a copy of iOS `Resources/Animations/syllie.riv`; artboard/timeline/state machine names must match iOS. Re-copy it whenever iOS re-exports. `RiveArtboard` wraps `RiveAnimationView` and plays a timeline or state machine by name (`SyllieView(mood)` plays the mood's timeline). An artboard whose state machine reads a view model goes through `BoundRiveArtboard` (data binding; values are set before it starts): the `Celebrate…` scenes of a session's end and `Launch`, whose timelines have no names in the exported file. Lottie: `res/raw/confetti.lottie`.
- Debug builds have a design gallery (Auth placeholder → "Design gallery") for checking tokens, buttons, Rive, Lottie, reduce motion and languages on a device.

## Localization

- Shared strings come from iOS: `tools/xcstrings2android/convert.py` reads `ios_app/Syll/Resources/Localizable.xcstrings` (stale keys skipped) and writes `res/values*/strings_ios.xml` (generated, never edit) with names kept stable in `tools/xcstrings2android/string_names.json` (commit it). `%@`→`%s`, `%lld`→`%d`, always positional; plural keys → `<plurals>` (categories a locale needs but iOS lacks, e.g. Arabic `few`, reuse `other` so lint's MissingQuantity passes; real translations belong in the iOS catalog).
- A full converter run drops keys iOS has removed, even ones a screen not yet ported still uses. Until it is ported, run the converter into a copy (`--res`) and take only the keys being ported, `string_names.json` included.
- Android-only strings go in `res/values*/strings.xml`; every one needs all 12 languages (`AppLanguage.entries`: vi, en, hi, es, ja, pt-BR, ko, zh-Hans, zh-Hant, th, ar, id), like iOS. Debug-only text may be `translatable="false"`.
- Display language = Android per-app language (`AppSettingsStore.setLanguage` → `AppCompatDelegate.setApplicationLocales`; the activity is recreated and Arabic flips to RTL). Use start/end, never left/right. English built from separate views (letters, tiles, keys, words) goes inside `EnglishReadingOrder`, or Arabic mirrors it. Learning content follows the app's language: `uiLocale` and `explanationLocale` are always sent equal. Resource folders: `values-pt-rBR`, `values-b+zh+Hans`, `values-b+zh+Hant`, `values-in` (Indonesian).

## Backend

Debug: `http://10.0.2.2:3000/` (emulator → host; cleartext allowed in debug only). Release: `https://api.syll.me/`. Override with `-PvocabflowApiUrl`.
