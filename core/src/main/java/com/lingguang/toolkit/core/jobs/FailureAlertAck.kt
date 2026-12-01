package com.lingguang.toolkit.core.jobs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Failure-alert acknowledgement + snooze (v1.9.0) — pure state, no
 * Android APIs, so the rules are unit-testable. It sits next to the
 * v1.8.0 one-alert-per-streak rule
 * ([AuthorFailureHistory.newlyAtThreshold]) and answers the two
 * questions that rule alone cannot:
 *
 * - "知道了" (acknowledge): the user dismissed THIS streak's alert.
 *   The streak must never alert again, even if the worker
 *   recomputes the threshold crossing (e.g. after the user lowers
 *   the alert threshold in settings). The ack records the
 *   consecutive-failure count it was given at; a LATER streak (a
 *   success reset the counter, then failures climbed past the
 *   threshold again) is a new streak and alerts again.
 * - "稍后提醒" (snooze): the user wants to be reminded again. The
 *   next scheduled run re-alerts for this author IF it is still
 *   failing (consecutive failures still >= threshold); if the
 *   author recovered, the snooze silently lapses (nothing to
 *   re-alert about). The snooze flag is consumed when it fires, so
 *   one snooze buys exactly one re-alert, never a weekly nag.
 *
 * The app module persists the state as one JSON file
 * (<files>/failure-alert-state.json, FailureAlertStore) and the
 * notification's action buttons drive it through
 * FailureAlertReceiver. A success resets the consecutive counter in
 * AuthorFailureHistory, so an acknowledged streak can never come
 * back — only a genuinely new streak can alert again.
 */
object FailureAlertAck {

    data class State(
        /** author → consecutive-failure count acknowledged at. */
        val acknowledged: Map<String, Int> = emptyMap(),
        /** Authors the user snoozed ("稍后提醒"). */
        val snoozed: Set<String> = emptySet(),
    )

    fun empty(): State = State()

    /**
     * Should this author alert on this run? [newlyCrossed] is the
     * v1.8.0 answer (this run JUST crossed the threshold);
     * [consecutive] is the author's current streak; [threshold] is
     * the configured alert threshold (default 3, adjustable in Pro
     * settings — global, not per-author, by design: one number for
     * every author is simpler to explain and to change).
     *
     * - An ack at-or-above the current streak silences everything
     *   (the user already dismissed this streak).
     * - Otherwise a fresh crossing alerts, and a snoozed author
     *   that is still failing alerts again.
     */
    fun shouldAlert(
        author: String,
        consecutive: Int,
        threshold: Int,
        newlyCrossed: Boolean,
        state: State,
    ): Boolean {
        if ((state.acknowledged[author] ?: 0) >= consecutive) return false
        if (newlyCrossed) return true
        if (author in state.snoozed && consecutive >= threshold) return true
        return false
    }

    /** "知道了": dismiss this streak's alert (records the streak's count). */
    fun acknowledge(state: State, author: String, consecutive: Int): State =
        State(
            acknowledged = state.acknowledged + (author to maxOf(consecutive, state.acknowledged[author] ?: 0)),
            snoozed = state.snoozed - author,
        )

    /** "稍后提醒": re-alert on the next scheduled run if still failing. */
    fun snooze(state: State, author: String): State =
        state.copy(snoozed = state.snoozed + author)

    /** A snooze that fired its re-alert is consumed (one snooze = one re-alert). */
    fun consumeSnooze(state: State, author: String): State =
        state.copy(snoozed = state.snoozed - author)

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun encode(state: State): String {
        val obj = buildJsonObject {
            put("acknowledged", JsonArray(state.acknowledged.entries.sortedBy { it.key }.map { (name, count) ->
                buildJsonObject {
                    put("name", name)
                    put("consecutiveFailures", count)
                }
            }))
            put("snoozed", JsonArray(state.snoozed.sorted().map { name ->
                buildJsonObject { put("name", name) }
            }))
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun decode(text: String): State? = runCatching {
        val obj = json.parseToJsonElement(text).jsonObject
        val acknowledged = obj["acknowledged"]?.jsonArray?.mapNotNull { el ->
            val o = el.jsonObject
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val count = o["consecutiveFailures"]?.jsonPrimitive?.intOrNull ?: 0
            name to count
        }?.toMap() ?: emptyMap()
        val snoozed = obj["snoozed"]?.jsonArray?.mapNotNull { el ->
            el.jsonObject["name"]?.jsonPrimitive?.contentOrNull
        }?.toSet() ?: emptySet()
        State(acknowledged, snoozed)
    }.getOrNull()
}
