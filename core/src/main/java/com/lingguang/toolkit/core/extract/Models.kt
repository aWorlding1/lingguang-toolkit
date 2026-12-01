package com.lingguang.toolkit.core.extract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Metadata for one extracted flash app. Mirrors the _meta.json the
 * desktop extract_curl.py writes (same field names, so bundles and the
 * packager stay interchangeable).
 */
data class ShareMeta(
    val shareUrl: String,
    val shareId: String,
    val shareTitle: String?,
    val contentId: String?,
    val contentType: String?,
    val appName: String?,
    val packageUrl: String?,
    val version: String?,
    val artifactId: String?,
    val prompt: String?,
    val summary: String?,
    val appDesc: String?,
    val mainScript: String?,
    val author: String?,
    val instanceId: String?,
    val structure: String = "standard", // "standard" (Vite) | "gameagent"
) {
    fun toJsonObject(): JsonObject {
        val map = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
        fun put(k: String, v: String?) {
            if (v != null) map[k] = kotlinx.serialization.json.JsonPrimitive(v)
        }
        put("share_url", shareUrl)
        put("shareId", shareId)
        put("share_title", shareTitle)
        put("contentId", contentId)
        put("contentType", contentType)
        put("appName", appName)
        put("packageUrl", packageUrl)
        put("version", version)
        put("artifactId", artifactId)
        put("prompt", prompt)
        put("summary", summary)
        put("appDesc", appDesc)
        put("mainScript", mainScript)
        put("author", author)
        put("instanceId", instanceId)
        map["structure"] = kotlinx.serialization.json.JsonPrimitive(structure)
        return JsonObject(map)
    }
}

/** One card from a profile homepage (contentCardList entry). Mirrors
 * profile_extract.py parse_card(): same fields, same names, plus the
 * raw card kept verbatim for fields not yet modelled (the skill's
 * apps.json keeps rawCard for every app). */
data class ProfileApp(
    val index: Int,
    val contentId: String?,
    val contentType: String?,
    val relatedBizId: String?,
    val appName: String?,
    val title: String?,
    val artifactId: String?,
    val instanceId: String?,
    val version: String?,
    val packageUrl: String?,
    val coverImage: String?,
    /** Local cover file relative to the profile export dir (covers/…), set by ProfileExport. */
    val coverLocal: String?,
    val summary: String?,
    val status: String?,
    /** Raw createTime millis from templateData (null when absent). */
    val createTimeMillis: Long?,
    val createTimeText: String?,
    val praiseCount: Int?,
    val favoriteCount: Int?,
    val replyCount: Int?,
    val remixCount: Int?,
    /** The unmodified card object from contentCardList. */
    val rawCard: JsonObject?,
)

data class ProfileData(
    val nickName: String?,
    val userId: String?,
    val fansCount: Long?,
    val followCount: Long?,
    val avatar: String?,
    val apps: List<ProfileApp>,
)

/**
 * Parsing for the queryShareInfo.json responses. Pure functions over the
 * raw JSON text, so they are unit-testable against the recorded fixture.
 *
 * Response shape (verified): {"code":"SUCCESS","result":{"content":
 * "<JSON string>","title":"...","shareId":"..."}} where content parses
 * to {"contentId","contentType","templateData":"<JSON string>"} and
 * templateData parses to {appName, packageUrl, version, artifactId,
 * prompt, summary, appDesc, mainScript, originAuthor:{nickName}, ...}.
 * For a profile, content instead holds contentCardList: [{contentId,
 * contentType, templateData:"<JSON string>" | {...}}].
 */
object LingguangApi {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    class ApiException(message: String) : Exception(message)

    fun parseShareResponse(body: String, shareUrl: String, shareId: String): ShareMeta {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.contentOrNull
        if (code != "SUCCESS") throw ApiException("API not SUCCESS: $body")
        val result = root["result"]?.jsonObject ?: throw ApiException("no result: $body")
        val content = parseNestedObject(result["content"] ?: throw ApiException("no content"))
        val td = parseNestedObject(content["templateData"] ?: throw ApiException("no templateData"))
        val author = td["originAuthor"]?.jsonObject?.get("nickName")?.jsonPrimitive?.contentOrNull
        return ShareMeta(
            shareUrl = shareUrl,
            shareId = shareId,
            shareTitle = result["title"]?.jsonPrimitive?.contentOrNull,
            contentId = content["contentId"]?.jsonPrimitive?.contentOrNull,
            contentType = content["contentType"]?.jsonPrimitive?.contentOrNull,
            appName = td["appName"]?.jsonPrimitive?.contentOrNull,
            packageUrl = td["packageUrl"]?.jsonPrimitive?.contentOrNull,
            version = td["version"]?.jsonPrimitive?.contentOrNull,
            artifactId = td["artifactId"]?.jsonPrimitive?.contentOrNull,
            prompt = td["prompt"]?.jsonPrimitive?.contentOrNull,
            summary = td["summary"]?.jsonPrimitive?.contentOrNull,
            appDesc = td["appDesc"]?.jsonPrimitive?.contentOrNull,
            mainScript = td["mainScript"]?.jsonPrimitive?.contentOrNull,
            author = author,
            instanceId = td["instanceId"]?.jsonPrimitive?.contentOrNull,
        )
    }

    fun parseProfileResponse(body: String): ProfileData {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.contentOrNull
        if (code !in setOf("SUCCESS", "0")) throw ApiException("API not SUCCESS: $body")
        val result = root["result"]?.jsonObject ?: throw ApiException("no result: $body")
        val content = parseNestedObject(result["content"] ?: throw ApiException("no content"))
        val cards = content["contentCardList"] as? kotlinx.serialization.json.JsonArray
            ?: kotlinx.serialization.json.JsonArray(emptyList())
        val apps = cards.mapIndexed { i, cardEl ->
            val card = cardEl.jsonObject
            val td = parseNestedObject(card["templateData"] ?: JsonObject(emptyMap()))
            val ext = td["extInfo"]?.jsonObject ?: JsonObject(emptyMap())
            val inter = td["interactInfo"]?.jsonObject ?: JsonObject(emptyMap())
            val ts = td["createTime"]?.jsonPrimitive?.longOrNull
                ?: td["createTime"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            ProfileApp(
                index = i + 1,
                contentId = card["contentId"]?.jsonPrimitive?.contentOrNull,
                contentType = card["contentType"]?.jsonPrimitive?.contentOrNull,
                relatedBizId = card["relatedBizId"]?.jsonPrimitive?.contentOrNull,
                appName = td["appName"]?.jsonPrimitive?.contentOrNull
                    ?: td["title"]?.jsonPrimitive?.contentOrNull,
                title = td["title"]?.jsonPrimitive?.contentOrNull,
                artifactId = td["artifactId"]?.jsonPrimitive?.contentOrNull,
                instanceId = td["instanceId"]?.jsonPrimitive?.contentOrNull
                    ?: ext["appInstanceId"]?.jsonPrimitive?.contentOrNull,
                version = td["version"]?.jsonPrimitive?.contentOrNull,
                packageUrl = td["packageUrl"]?.jsonPrimitive?.contentOrNull,
                coverImage = td["coverImage"]?.jsonObject?.get("imageUrl")?.jsonPrimitive?.contentOrNull,
                coverLocal = null,
                summary = td["summary"]?.jsonPrimitive?.contentOrNull,
                status = td["status"]?.jsonPrimitive?.contentOrNull,
                createTimeMillis = ts,
                createTimeText = ts?.let {
                    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                        .format(java.util.Date(it))
                },
                praiseCount = inter["praiseCount"]?.jsonPrimitive?.intOrNull,
                favoriteCount = inter["favoriteCount"]?.jsonPrimitive?.intOrNull,
                replyCount = inter["replyCount"]?.jsonPrimitive?.intOrNull,
                remixCount = inter["remixCount"]?.jsonPrimitive?.intOrNull,
                rawCard = card,
            )
        }
        return ProfileData(
            nickName = content["nickName"]?.jsonPrimitive?.contentOrNull,
            userId = content["userId"]?.jsonPrimitive?.contentOrNull,
            fansCount = content["fansCount"]?.jsonPrimitive?.longOrNull,
            followCount = content["followCount"]?.jsonPrimitive?.longOrNull,
            avatar = content["avatar"]?.jsonPrimitive?.contentOrNull,
            apps = apps,
        )
    }

    /** A value that is either an object or a JSON-encoded string of one. */
    fun parseNestedObject(el: kotlinx.serialization.json.JsonElement): JsonObject {
        if (el is JsonObject) return el
        val prim = (el as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: return JsonObject(emptyMap())
        return runCatching { json.parseToJsonElement(prim).jsonObject }
            .getOrElse { JsonObject(emptyMap()) }
    }

    /** Extract the share id from a link: part after /share/, before '?'. */
    fun shareIdFromUrl(shareUrl: String): String {
        val after = shareUrl.substringAfter("/share/", "")
        require(after.isNotEmpty()) { "not a Lingguang share link: $shareUrl" }
        return after.substringBefore('?').substringBefore('#')
    }

    /** True when the link/token is a profile homepage (USER_PROFILE-...). */
    fun isProfileToken(shareUrl: String): Boolean =
        shareIdFromUrl(shareUrl).startsWith("USER_PROFILE-")
}
