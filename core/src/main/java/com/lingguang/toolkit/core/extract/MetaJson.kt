package com.lingguang.toolkit.core.extract

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Read the _meta.json a bundle carries (written at extraction time).
 * Shared by the app module (MainActivity open-bundle, LibraryActivity)
 * and BatchService (package jobs). Returns null when the file is
 * missing or unparseable — the caller decides what to do.
 */
object MetaJson {
    fun read(bundleDir: File): ShareMeta? {
        val f = File(bundleDir, "_meta.json")
        if (!f.isFile) return null
        return runCatching {
            val obj = Json.parseToJsonElement(f.readText(Charsets.UTF_8)).jsonObject
            fun s(key: String): String? = obj[key]?.jsonPrimitive?.contentOrNull
            ShareMeta(
                shareUrl = s("share_url") ?: "",
                shareId = s("shareId") ?: "",
                shareTitle = s("share_title"),
                contentId = s("contentId"),
                contentType = s("contentType"),
                appName = s("appName"),
                packageUrl = s("packageUrl"),
                version = s("version"),
                artifactId = s("artifactId"),
                prompt = s("prompt"),
                summary = s("summary"),
                appDesc = s("appDesc"),
                mainScript = s("mainScript"),
                author = s("author"),
                instanceId = s("instanceId"),
                structure = s("structure") ?: "standard",
            )
        }.getOrNull()
    }

    /** Find a bundle whose _meta.json carries this contentId (duplicate detection). */
    fun findByContentId(bundlesDir: File, contentId: String): File? {
        if (!bundlesDir.isDirectory) return null
        return bundlesDir.listFiles { f -> f.isDirectory }.orEmpty()
            .firstOrNull { dir -> read(dir)?.contentId == contentId }
    }
}
