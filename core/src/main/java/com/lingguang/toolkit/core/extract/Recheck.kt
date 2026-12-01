package com.lingguang.toolkit.core.extract

/**
 * Followed-author auto re-check decision (v1.3.0) — pure logic, no
 * Android APIs, so the WorkManager worker's decision is unit-testable.
 *
 * The worker re-fetches a followed author's profile and compares the
 * fetched apps against the ids the app saw last time. The rule that
 * matters most: the FIRST check after following must NOT notify for
 * every app the author already has — the known set is seeded at
 * follow time, but a legacy follow (or an empty known set after a
 * restore) would otherwise spam the user with one notification per
 * existing app. So an empty known set means "seed now, notify never".
 */
object Recheck {

    data class Outcome(
        /** Apps published since the last check (empty when none). */
        val newApps: List<ProfileApp>,
        /** True when the user should be notified (new apps found). */
        val shouldNotify: Boolean,
        /** The known-id set after this check (old + fetched). */
        val mergedKnownIds: Set<String>,
    )

    fun evaluate(knownIds: Set<String>, fetched: List<ProfileApp>): Outcome {
        val fetchedIds = ProfileExport.AuthorFollow.knownIds(fetched)
        if (knownIds.isEmpty()) {
            // First check with no baseline: seed the baseline silently.
            return Outcome(emptyList(), false, fetchedIds)
        }
        val newApps = ProfileExport.AuthorFollow.newApps(knownIds, fetched)
        return Outcome(newApps, newApps.isNotEmpty(), knownIds + fetchedIds)
    }
}
