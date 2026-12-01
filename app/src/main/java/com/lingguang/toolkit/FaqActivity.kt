package com.lingguang.toolkit

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import com.lingguang.toolkit.ui.FaqItem
import com.lingguang.toolkit.ui.FaqScreen
import com.lingguang.toolkit.ui.LingguangTheme

/**
 * 常见问题 (v1.2.0): what link formats work, install blocked,
 * signature mismatch on update, extraction failures, packaging failures.
 *
 * v1.14.0: thin Compose host — renders Claude's FaqScreen with the
 * ORIGINAL 7 Q&As verbatim (including the 7th, "提取的东西存在哪？",
 * which Claude's DefaultFaq lacks; per instruction §5 original text
 * wins). The trailing "还没解决？先看任务里的具体错误提示" line is
 * Claude's own and comes with FaqScreen.
 */
class FaqActivity : AppCompatActivity() {

    private val qa = listOf(
        "哪些链接能用？" to
            "整段分享文字（含中文、表情、?sharemedium= 参数）、裸分享链接、" +
                "裸 CONTENT-… 编号、作者主页链接或 USER_PROFILE-… 编号都可以。" +
                "粘贴后应用会自动清理成干净的分享链接。",
        "安装时提示“未知来源”被阻止？" to
            "这是 Android 的安装未知应用权限。点提示里的去设置，或手动到" +
                "「设置 → 应用 → 灵光打包 → 安装未知应用」打开允许，再点一次安装。",
        "更新安装提示“签名不一致”，装不上？" to
            "先卸载旧版再装新版。调试版（debug）和正式版（release）的签名不同，" +
                "互相覆盖安装会被系统拒绝，卸载重装即可，数据在应用内不受影响。",
        "提取失败：链接过期 / 网络错误？" to
            "先确认链接在灵光里还能打开（被删除或下架的内容提不出来）；" +
                "再检查网络，重试一次。批量任务里失败的单项可以单独重试。",
        "打包失败？" to
            "常见原因：bundle 不完整（提取时有文件失败）、手机存储不足、" +
                "或者选了横屏/高 target 但模板还在准备。先看任务日志里的具体" +
                "错误，重新提取一次通常能解决；专业模式的任务卡片会显示" +
                "打包后的校验结果（签名、对齐）。",
        "打包出的应用要什么系统版本？" to
            "打包出的应用 minSdk 21（Android 5.0 以上都能装），" +
                "targetSdk 默认 28（兼容性最好），专业模式可选 34 / 35 / 36。" +
                "游戏用系统 WebView 运行，WebView 太旧会打不开，先更新" +
                "Android System WebView。",
        "提取的东西存在哪？" to
            "默认在应用私有目录；专业模式可以在设置里改成 下载/灵光打包 " +
                "（需要授予“所有文件访问权限”），或选一个自己的文件夹。" +
                "素材库里能看到全部 bundle 和输出文件。",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LingguangTheme {
                FaqScreen(
                    onBack = { finish() },
                    items = qa.map { (q, a) -> FaqItem(q, a) },
                )
            }
        }
    }
}
