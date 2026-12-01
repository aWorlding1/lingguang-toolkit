package com.lingguang.toolkit.core.extract

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.FileOutputStream

/**
 * Package-name segment derivation (desktop batch_extract.py equivalent).
 *
 * The desktop flow uses pypinyin when installed, else a minimal character
 * table, with fixed short names for the first verified apps (网恋模拟器 →
 * wanglian, 指令动作游戏 → zhiling). On Android there is no pypinyin, so
 * this ships a compact built-in pinyin table for the characters that
 * actually occur in flash-app names; anything unmapped is dropped, and
 * the UI always lets the user edit the segment before packaging.
 * Segment rules (same as desktop): [a-z][a-z0-9_]*, else fallback.
 */
object PackageNaming {
    /** Minimal pinyin table: common chars in Lingguang flash-app titles. */
    private val PINYIN = mapOf(
        '美' to "mei", '妆' to "zhuang", '店' to "dian", '模' to "mo", '拟' to "ni",
        '器' to "qi", '娱' to "yu", '圈' to "quan", '主' to "zhu", '理' to "li",
        '人' to "ren", '现' to "xian", '代' to "dai", '豪' to "hao", '门' to "men",
        '千' to "qian", '金' to "jin", '公' to "gong", '寓' to "yu", '经' to "jing",
        '营' to "ying", '偶' to "ou", '像' to "xiang", '生' to "sheng", '活' to "huo",
        '晋' to "jin", '江' to "jiang", '小' to "xiao", '说' to "shuo", '作' to "zuo",
        '家' to "jia", '单' to "dan", '亲' to "qin", '妈' to "ma", '族' to "zu",
        '养' to "yang", '成' to "cheng", '杂' to "za", '志' to "zhi", '编' to "bian",
        '红' to "hong", '线' to "xian", '奇' to "qi", '缘' to "yuan", '少' to "shao",
        '女' to "nv", '心' to "xin", '游' to "you", '戏' to "xi", '团' to "tuan",
        '播' to "bo", '星' to "xing", '途' to "tu", '网' to "wang", '恋' to "lian",
        '指' to "zhi", '令' to "ling", '动' to "dong", '今' to "jin", '天' to "tian",
        '更' to "geng", '新' to "xin", '视' to "shi", '频' to "pin", '平' to "ping",
        '台' to "tai", '末' to "mo", '日' to "ri", '丧' to "sang", '尸' to "shi",
        '存' to "cun", '指' to "zhi", '南' to "nan", '重' to "chong", '回' to "hui",
        '高' to "gao", '一' to "yi", '的' to "de", '我' to "wo", '开' to "kai",
        '铺' to "pu", '客' to "ke", '户' to "hu", '服' to "fu", '务' to "wu",
        '爱' to "ai", '情' to "qing", '校' to "xiao", '园' to "yuan", '总' to "zong",
        '裁' to "cai", '夫' to "fu", '妻' to "qi", '宝' to "bao", '贝' to "bei",
        '猫' to "mao", '狗' to "gou", '花' to "hua", '店' to "dian", '咖' to "ka",
        '啡' to "fei", '奶' to "nai", '茶' to "cha", '餐' to "can", '厅' to "ting",
        '酒' to "jiu", '吧' to "ba", '书' to "shu", '画' to "hua", '歌' to "ge",
        '舞' to "wu", '演' to "yan", '员' to "yuan", '导' to "dao", '编' to "bian",
        '剧' to "ju", '影' to "ying", '视' to "shi", '娱' to "yu", '乐' to "le",
        '体' to "ti", '育' to "yu", '足' to "zu", '球' to "qiu", '篮' to "lan",
        '王' to "wang", '者' to "zhe", '荣' to "rong", '耀' to "yao", '战' to "zhan",
        '斗' to "dou", '仙' to "xian", '侠' to "xia", '魔' to "mo", '法' to "fa",
        '幻' to "huan", '想' to "xiang", '梦' to "meng", '城' to "cheng", '市' to "shi",
        '农' to "nong", '村' to "cun", '田' to "tian", '园' to "yuan", '海' to "hai",
        '岛' to "dao", '山' to "shan", '水' to "shui", '天' to "tian", '空' to "kong",
        '月' to "yue", '阳' to "yang", '光' to "guang", '雨' to "yu", '雪' to "xue",
        '风' to "feng", '云' to "yun", '雷' to "lei", '电' to "dian", '火' to "huo",
        '冰' to "bing", '春' to "chun", '夏' to "xia", '秋' to "qiu", '冬' to "dong",
    )

    /** Fixed short names the desktop flow verified (kept for parity). */
    private val FIXED = mapOf(
        "网恋模拟器" to "wanglian",
        "指令动作游戏" to "zhiling",
        // The 10 delivered 2026-11-28 APKs (profile-xiaosuishixue-apks/):
        // short segments, not full pinyin — e.g. 美妆店模拟器 is
        // meizhuangdian, not meizhuangdianmoniqi.
        "美妆店模拟器" to "meizhuangdian",
        "娱圈主理人" to "yuquan",
        "现代豪门千金模拟器" to "haomenqianjin",
        "公寓经营模拟" to "gongyu",
        "偶像人生模拟器" to "ouxiang",
        "晋江小说作家模拟器" to "jinjiang",
        "单亲妈妈家族养成模拟器" to "danqinmama",
        "杂志主编模拟器" to "zazhi",
        "红线奇缘·少女心小游戏" to "hongxian",
        "团播星途" to "tuanbo",
    )

    /** Derive "com.flashapp.<segment>" from an app name. */
    fun packageFor(appName: String?, fallbackIndex: Int): String {
        val segment = deriveSegment(appName) ?: "app$fallbackIndex"
        return "com.flashapp.$segment"
    }

    /** Derive the segment only (null when nothing can be derived). */
    fun deriveSegment(appName: String?): String? {
        if (appName.isNullOrBlank()) return null
        FIXED[appName.trim()]?.let { return it }
        val sb = StringBuilder()
        for (ch in appName) {
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> sb.append(ch)
                ch in 'A'..'Z' -> sb.append(ch.lowercaseChar())
                ch == '_' || ch == '-' -> sb.append('_')
                PINYIN.containsKey(ch) -> sb.append(PINYIN[ch])
                ch.isWhitespace() -> Unit // skip
                else -> Unit // drop anything else (punctuation, unmapped CJK)
            }
        }
        val seg = sb.toString().trim('_')
            .replace(Regex("_+"), "_")
            .take(40)
        if (seg.isEmpty()) return null
        if (!seg[0].isLetter()) return "_$seg".take(40).let { if (it[0] == '_') "a$it" else it }
        return seg
    }

    /** version "33" -> (33, "1.0.33"); non-numeric -> (1, "1.0"). */
    fun versionFromMeta(version: String?): Pair<Int, String> {
        val code = version?.toIntOrNull() ?: 1
        val name = if (code > 0) "1.0.$code" else "1.0"
        return code to name
    }
}

/** Export an extracted bundle dir as a ZIP ("ZIP源码"). */
object ZipExport {
    fun exportBundle(bundleDir: File, outZip: File, progress: (String) -> Unit = {}): File {
        require(bundleDir.isDirectory) { "bundle dir missing: $bundleDir" }
        outZip.parentFile?.mkdirs()
        val files = bundleDir.walkTopDown().filter { it.isFile }.sorted().toList()
        ZipOutputStream(FileOutputStream(outZip)).use { zos ->
            for (f in files) {
                val rel = f.relativeTo(bundleDir).invariantSeparatorsPath
                zos.putNextEntry(ZipEntry(rel).apply { time = f.lastModified() })
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        progress("zip: ${files.size} files -> $outZip (${outZip.length()} bytes)")
        return outZip
    }
}
