package io.legado.app.ui.rss.read

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import io.legado.app.utils.toastOnUi

/**
 * 把选中的文字交给 DictTango 查词。
 *
 * DictTango 支持 Android 的「划词/文本处理」（ACTION_PROCESS_TEXT）入口，
 * 这里优先找到它注册的处理页面并把选中文字直接传过去；
 * 找不到时退回到「复制文字并打开 DictTango 主界面」，由 DictTango 的剪贴板查词功能接手。
 */
object DictTangoLauncher {

    /** DictTango 的包名。 */
    const val PACKAGE_NAME = "cn.jimex.dict"

    fun open(context: Context, selectedText: String) {
        if (selectedText.isBlank()) {
            context.toastOnUi("未获取到选中文本，请重试")
            return
        }
        if (!isInstalled(context)) {
            context.toastOnUi("未安装 DictTango")
            return
        }
        if (openViaProcessText(context, selectedText)) return
        openViaClipboard(context, selectedText)
    }

    private fun isInstalled(context: Context): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(PACKAGE_NAME, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun openViaProcessText(context: Context, text: String): Boolean {
        val processIntent = Intent(Intent.ACTION_PROCESS_TEXT)
            .setType("text/plain")
            .setPackage(PACKAGE_NAME)
            .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        val activities = resolveProcessTextActivities(context, processIntent)
        for (resolveInfo in activities) {
            val intent = Intent(processIntent).setClassName(
                resolveInfo.activityInfo.packageName,
                resolveInfo.activityInfo.name,
            )
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // 继续尝试下一个候选
            } catch (_: SecurityException) {
                // 继续尝试下一个候选
            }
        }
        return false
    }

    private fun resolveProcessTextActivities(
        context: Context,
        processIntent: Intent,
    ): List<ResolveInfo> = try {
        context.packageManager.queryIntentActivities(processIntent, 0)
    } catch (_: Exception) {
        emptyList()
    }

    private fun openViaClipboard(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("legado", text))
        val launchIntent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME)
        if (launchIntent == null) {
            context.toastOnUi("无法打开 DictTango")
            return
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(launchIntent)
            context.toastOnUi("已复制，DictTango 会从剪贴板查词")
        } catch (_: ActivityNotFoundException) {
            context.toastOnUi("无法打开 DictTango")
        }
    }
}
