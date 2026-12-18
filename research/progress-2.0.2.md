# Progress 2.0.2 (resume file — keep updated)
Branch fix-2.0.2. WIP commit e224a66 = crashed worker's work (SheetSession state machine, CacheScreens.dialogs, isQuestion, overlay changes, onboarding, fixtures, Fixes202Test).
## Status (2026-12-19 ~01:55 +0330, worker 2)
- Reviewed: SheetSession.kt (good design), CacheScreens/CacheSafety/NodeDump diffs (good).
- Engine compiles. Unit tests 129, 3 failing: Fixes131Test.nodeDumpIsCompactAndMasksNumbers (NodeDump prefix change), Fixes131Test.persianSpellingsNormaliseToTheSameLabel, Fixes202Test.persianRtlCacheDialogIsConfirmedByIdOrWord.
## Next
1 fix tests; 2 review service/overlay/onboarding diff; 3 research doc; 4 overlay touch-proof; 5 CI debug signing; 6 a11y not-running hint; 7 CI + release.
