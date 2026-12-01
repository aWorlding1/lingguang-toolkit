package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PhoneAndroid
import com.lingguang.toolkit.ui.LingguangTheme
import com.lingguang.toolkit.ui.TutorialScreen
import com.lingguang.toolkit.ui.TutorialStep

/**
 * First-run tutorial (v1.2.0, Simple mode's onboarding): 4 swipeable
 * pages — paste a link → extract ZIP → package APK → install. Each page
 * has a short Chinese caption and an illustration built from the app's
 * own brand (the launcher icon + Material icons via text glyphs, no
 * generated images). A permanent 入门教程 entry re-opens it from the
 * main screen; 常见问题 lives in FaqActivity.
 *
 * v1.14.0: thin Compose host — renders Claude's TutorialScreen with
 * the ORIGINAL 4 steps (titles/descriptions verbatim from PAGES;
 * per wiring-map §4.1 original text wins over Claude's
 * DefaultTutorialSteps), icons are Claude's
 * (ContentPaste/Download/Inventory2/PhoneAndroid).
 * NOTE: TutorialScreen takes no initial-page parameter, so the
 * "page" intent extra is no longer consumed — the pager always
 * starts at page 0 (the default). First-run auto-open in
 * MainActivity is unchanged.
 */
class TutorialActivity : AppCompatActivity() {

    data class Page(val glyph: String, val title: String, val caption: String)

    companion object {
        val PAGES = listOf(
            Page(
                "①",
                "粘贴分享链接",
                "在灵光里点分享，复制整段分享文字（带中文和表情也没关系），" +
                    "粘贴到这里。链接、CONTENT- 编号、作者主页链接都能认。",
            ),
            Page(
                "②",
                "提取成 ZIP 源码",
                "点「提取并打包」，应用先把闪应用下载成本地 bundle，" +
                    "再导出一份 ZIP 源码——可以自己留着、分享给别人，或以后重新打包。",
            ),
            Page(
                "③",
                "打包成 APK",
                "提取完成后自动打包：在本机把 bundle 装进竖屏 WebView 模板，" +
                    "换上自己的包名和封面图标，签名、对齐一次完成。",
            ),
            Page(
                "④",
                "安装到手机上玩",
                "点「安装 APK」，第一次要先在设置里允许本应用「安装未知应用」。" +
                    "装好就能离线玩。想批量做很多个，去专业模式。",
            ),
        )

        /** The same 4 steps as TutorialStep for the Compose screen:
         * original titles/descriptions verbatim, Claude's icons. */
        val STEPS = listOf(
            TutorialStep(
                Icons.Rounded.ContentPaste,
                "粘贴分享链接",
                "在灵光里点分享，复制整段分享文字（带中文和表情也没关系），" +
                    "粘贴到这里。链接、CONTENT- 编号、作者主页链接都能认。",
            ),
            TutorialStep(
                Icons.Rounded.Download,
                "提取成 ZIP 源码",
                "点「提取并打包」，应用先把闪应用下载成本地 bundle，" +
                    "再导出一份 ZIP 源码——可以自己留着、分享给别人，或以后重新打包。",
            ),
            TutorialStep(
                Icons.Rounded.Inventory2,
                "打包成 APK",
                "提取完成后自动打包：在本机把 bundle 装进竖屏 WebView 模板，" +
                    "换上自己的包名和封面图标，签名、对齐一次完成。",
            ),
            TutorialStep(
                Icons.Rounded.PhoneAndroid,
                "安装到手机上玩",
                "点「安装 APK」，第一次要先在设置里允许本应用「安装未知应用」。" +
                    "装好就能离线玩。想批量做很多个，去专业模式。",
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LingguangTheme {
                TutorialScreen(
                    onBack = { finish() },
                    onOpenFaq = { startActivity(Intent(this, FaqActivity::class.java)) },
                    onFinish = { finishTutorial() },
                    steps = STEPS,
                )
            }
        }
    }

    private fun finishTutorial() {
        AppSettings.setTutorialSeen(this)
        finish()
    }
}
