package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.LingguangApi
import com.lingguang.toolkit.core.extract.ProfileExport
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Profile parity (v1.2.0): parse a synthetic profile response shaped
 * exactly like profile_api_reference.md, then check the export set
 * matches scripts/profile_extract.py output-for-output (field names,
 * markdown sections, CSV header, HTML cards, cover filenames).
 */
class ProfileExportTest {

    /** A profile response built with the JSON builder (no hand escaping):
     * card 1 carries templateData as a JSON *string* (the live shape),
     * card 2 carries it as an *object* (the other shape parseNestedObject
     * must also accept). */
    private fun profileJson(): String {
        val templateData1 = """{"appName":"末日生存日记","title":"末日生存日记","artifactId":"flashapp-0395f750f9b641f3","instanceId":"inst-1","version":"7","packageUrl":"https://render.lingguangcontent.com/p/lingguang/0a-6ad9eba4c426a96757e9b390/index.html","coverImage":{"imageUrl":"https://example.com/cover1.jpg"},"summary":"末日生存","status":"ONLINE","createTime":1764000000000,"interactInfo":{"praiseCount":10,"replyCount":2,"favoriteCount":5,"remixCount":1},"extInfo":{"appInstanceId":"inst-1"}}"""
        val content = buildJsonObject {
            put("nickName", "小穗时雪")
            put("userId", "2099002264394079")
            put("fansCount", 1234)
            put("followCount", 56)
            put("avatar", "https://example.com/avatar.jpg")
            put("contentCardList", kotlinx.serialization.json.buildJsonArray {
                add(buildJsonObject {
                    put("contentId", "FLASH_APP-0001010863")
                    put("contentType", "FLASH_APP")
                    put("relatedBizId", "biz-1")
                    put("templateData", templateData1)
                })
                add(buildJsonObject {
                    put("contentId", "FLASH_APP-0001010864")
                    put("contentType", "FLASH_APP")
                    put("templateData", buildJsonObject {
                        put("appName", "团播星途")
                        put("title", "团播星途")
                        put("version", "67")
                        put("packageUrl", "https://render.lingguangcontent.com/p/x/index.html")
                    })
                })
            })
        }
        val root = buildJsonObject {
            put("code", "SUCCESS")
            put("result", buildJsonObject {
                put("content", Json.encodeToString(
                    kotlinx.serialization.json.JsonObject.serializer(), content,
                ))
            })
        }
        return Json.encodeToString(JsonObject.serializer(), root)
    }

    private fun parsed() = LingguangApi.parseProfileResponse(profileJson())

    @Test
    fun `parse keeps avatar relatedBizId createTime and rawCard`() {
        val profile = parsed()
        assertEquals("小穗时雪", profile.nickName)
        assertEquals("2099002264394079", profile.userId)
        assertEquals("https://example.com/avatar.jpg", profile.avatar)
        assertEquals(1234L, profile.fansCount)
        assertEquals(56L, profile.followCount)
        assertEquals(2, profile.apps.size)
        val first = profile.apps[0]
        assertEquals("FLASH_APP-0001010863", first.contentId)
        assertEquals("biz-1", first.relatedBizId)
        assertEquals(1764000000000L, first.createTimeMillis)
        // createTimeText is formatted in the device default timezone —
        // assert the shape + the exact value under that same formatter.
        assertEquals(
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(1764000000000L)),
            first.createTimeText,
        )
        assertEquals(10, first.praiseCount)
        assertTrue(first.rawCard != null)
        assertEquals("biz-1", first.rawCard!!["relatedBizId"]?.jsonPrimitive?.content)
        // Second card: templateData as an object (not a string) still parses.
        assertEquals("团播星途", profile.apps[1].appName)
        assertEquals("67", profile.apps[1].version)
    }

    @Test
    fun `apps json mirrors the skill field set including rawCard`() {
        val json = ProfileExport.appsJson(parsed())
        val obj = Json.parseToJsonElement(json).jsonObject
        assertEquals("小穗时雪", obj["nickName"]?.jsonPrimitive?.content)
        assertEquals(2, obj["appCount"]?.jsonPrimitive?.content?.toInt())
        val apps = obj["apps"]!!.jsonArray
        val first = apps[0].jsonObject
        assertEquals("FLASH_APP-0001010863", first["contentId"]?.jsonPrimitive?.content)
        assertEquals("flashapp-0395f750f9b641f3", first["artifactId"]?.jsonPrimitive?.content)
        assertTrue(first.containsKey("rawCard"))
        assertEquals("biz-1", first["rawCard"]!!.jsonObject["relatedBizId"]?.jsonPrimitive?.content)
        assertEquals(1764000000000L, first["createTime"]?.jsonPrimitive?.content?.toLong())
    }

    @Test
    fun `markdown has the skill sections and cover file naming matches`() {
        val md = ProfileExport.markdown(parsed())
        assertTrue(md.startsWith("# 灵光主页内容链接清单"))
        assertTrue(md.contains("## 链接总表"))
        assertTrue(md.contains("## 纯链接列表"))
        assertTrue(md.contains("## 逐条明细"))
        assertTrue(md.contains("末日生存日记"))
        assertEquals("01-flashapp-0395f750f9b641f3.jpg",
            ProfileExport.coverFileName(parsed().apps[0]))
        // No cover -> no file name.
        assertEquals(null, ProfileExport.coverFileName(parsed().apps[1]))
    }

    @Test
    fun `csv header matches the skill CSV_FIELDS order`() {
        val csv = ProfileExport.csv(parsed())
        val lines = csv.lines()
        assertEquals(ProfileExport.CSV_FIELDS.joinToString(","), lines[0])
        assertEquals(3, lines.size) // header + 2 apps
        assertTrue(lines[1].contains("末日生存日记"))
        assertTrue(lines[1].contains("flashapp-0395f750f9b641f3"))
    }

    @Test
    fun `html index contains both apps and the author header`() {
        val html = ProfileExport.html(parsed())
        assertTrue(html.contains("小穗时雪 · 灵光内容索引"))
        assertTrue(html.contains("末日生存日记"))
        assertTrue(html.contains("团播星途"))
    }

    @Test
    fun `exportAll writes the full set and covers land with coverLocal`() {
        val dir = File("build/profile-export-test").apply { deleteRecursively(); mkdirs() }
        val exported = ProfileExport.exportAll(parsed(), dir) { url ->
            if (url.contains("cover1.jpg")) "FAKECOVER".toByteArray() else null
        }
        assertTrue(File(dir, "apps.json").isFile)
        assertTrue(File(dir, "灵光闪应用链接清单.md").isFile)
        assertTrue(File(dir, "apps.csv").isFile)
        assertTrue(File(dir, "index.html").isFile)
        assertTrue(File(dir, "covers/01-flashapp-0395f750f9b641f3.jpg").isFile)
        assertEquals("covers/01-flashapp-0395f750f9b641f3.jpg", exported.apps[0].coverLocal)
        assertEquals(null, exported.apps[1].coverLocal)
        // apps.json references the local cover path.
        assertTrue(File(dir, "apps.json").readText().contains("covers/01-flashapp-0395f750f9b641f3.jpg"))
    }

    @Test
    fun `follow diff finds only the new app`() {
        val profile = parsed()
        val known = ProfileExport.AuthorFollow.knownIds(listOf(profile.apps[0]))
        val fresh = ProfileExport.AuthorFollow.newApps(known, profile.apps)
        assertEquals(1, fresh.size)
        assertEquals("FLASH_APP-0001010864", fresh[0].contentId)
        assertTrue(ProfileExport.AuthorFollow.newApps(known, listOf(profile.apps[0])).isEmpty())
    }
}
