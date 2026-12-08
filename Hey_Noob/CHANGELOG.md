# Fix: Daily Reward streak resetting to "Day 1" after sync

Extract into your project root and overwrite -- path matches `app/src/main/...`.

## Root cause
`mergeProgress()` (runs every time the app binds a signed-in account,
merging local save data with the Firestore cloud copy) correctly merged
`lastDailyRewardClaimMs` (the claim date) using `maxOf(a, b)`, but never
listed `dailyRewardStreak` (the count) at all. Since the merge builds the
result via `newer.copy(...)` (newer = whichever side has the more recent
`lastPlayedAtMs`, an unrelated field), the streak count silently came
from whichever side "newer" happened to be -- which could easily be a
different side than the one whose claim timestamp won. That mismatch
between the two coupled fields is what showed "Day 1 of your streak"
even after multiple real days of claiming.

## Fix
`dailyRewardStreak` is now taken from the same side as whichever
`lastDailyRewardClaimMs` wins the merge, since they're a coupled pair --
the streak count is only meaningful alongside the claim timestamp it was
recorded with.

## Files Changed
- `save/SaveSystem.kt`

## Testing
- Build: NOT RUN. Please rebuild.
- Please test: claim Daily Reward on day N, force-close and reopen the
  app (to trigger a fresh bindUser/cloud-merge), open Daily Reward again
  -- it should show the countdown to day N+1, not reset to Day 1.
