package com.lingguang.toolkit

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Followed authors (v1.2.0): authors the user extracted before, kept
 * with their last-seen app ids so a revisit can highlight NEW apps
 * (compare by contentId — ProfileExport.AuthorFollow, unit-tested).
 * Stored in SharedPreferences as one JSON object per author.
 */
object FollowedAuthorsStore {
    private const val PREFS = "lingguang_authors"
    private const val KEY = "authors"

    data class Author(
        val token: String, // USER_PROFILE-… id
        val nickName: String?,
        val userId: String?,
        val avatar: String?,
        val knownIds: Set<String>,
        val lastCheckMillis: Long,
        /** v1.3.0: per-author auto re-check interval (minutes, ≥15 — the
         * WorkManager periodic minimum). Default 60. */
        val checkIntervalMinutes: Int = 60,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<Author> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonArray
            arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                Author(
                    token = o["token"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    nickName = o["nickName"]?.jsonPrimitive?.contentOrNull,
                    userId = o["userId"]?.jsonPrimitive?.contentOrNull,
                    avatar = o["avatar"]?.jsonPrimitive?.contentOrNull,
                    knownIds = o["knownIds"]?.jsonPrimitive?.contentOrNull
                        ?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                    lastCheckMillis = o["lastCheckMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
                    // Older saves have no interval field — default 60.
                    checkIntervalMinutes = o["checkIntervalMinutes"]?.jsonPrimitive
                        ?.let { runCatching { it.content.toInt() }.getOrNull() }
                        ?.coerceIn(15, 1440) ?: 60,
                )
            }
        }.getOrElse { emptyList() }
    }

    fun follow(context: Context, author: Author) {
        val kept = load(context).filter { it.token != author.token } + author
        save(context, kept)
    }

    fun unfollow(context: Context, token: String) {
        save(context, load(context).filter { it.token != token })
    }

    fun isFollowed(context: Context, token: String): Boolean =
        load(context).any { it.token == token }

    /** v1.3.0: update one author's known ids + last-check time after a re-check. */
    fun updateKnown(context: Context, token: String, knownIds: Set<String>, nowMillis: Long) {
        save(context, load(context).map {
            if (it.token == token) it.copy(knownIds = knownIds, lastCheckMillis = nowMillis) else it
        })
    }

    /** v1.3.0: change one author's re-check interval (Pro settings). */
    fun updateInterval(context: Context, token: String, minutes: Int) {
        val m = minutes.coerceIn(15, 1440)
        save(context, load(context).map {
            if (it.token == token) it.copy(checkIntervalMinutes = m) else it
        })
    }

    /** Raw store string, for the full-set backup (v1.3.0). */
    fun raw(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun restoreRaw(context: Context, raw: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, raw).apply()
    }

    private fun save(context: Context, authors: List<Author>) {
        val arr = kotlinx.serialization.json.JsonArray(authors.map { a ->
            buildJsonObject {
                put("token", a.token)
                put("nickName", a.nickName)
                put("userId", a.userId)
                put("avatar", a.avatar)
                put("knownIds", a.knownIds.joinToString(","))
                put("lastCheckMillis", a.lastCheckMillis)
                put("checkIntervalMinutes", a.checkIntervalMinutes)
            }
        })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, json.encodeToString(
                kotlinx.serialization.json.JsonArray.serializer(), arr,
            ))
            .apply()
    }
}
