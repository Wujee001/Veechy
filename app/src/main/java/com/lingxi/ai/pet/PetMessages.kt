/**
 * 桌宠文案模块
 *
 * 生成桌宠被戳时的本地兜底短句。
 * 被 PetLineGenerator 在模型失败时调用，避免与上句重复。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-23
 * 版本：      1.15.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.pet

import android.content.Context
import com.lingxi.ai.data.SettingsStore

/**
 * 桌宠的一句话。全部在本地生成：不耗 token、断网也能用。
 * 只作为戳一戳模型回复失败时的兜底短句。
 */
object PetMessages {

    private fun store(c: Context) = SettingsStore(c)

    private fun lastOf(c: Context): String =
        c.getSharedPreferences("vee_pet", Context.MODE_PRIVATE).getString("last_msg", "") ?: ""

    private fun mark(c: Context, text: String) {
        c.getSharedPreferences("vee_pet", Context.MODE_PRIVATE)
            .edit().putString("last_msg", text).apply()
    }

    private fun pick(c: Context, list: List<String>): String {
        if (list.isEmpty()) return ""
        val last = lastOf(c)
        val fresh = list.filter { it != last }
        val text = (if (fresh.isNotEmpty()) fresh else list).random()
        mark(c, text)
        return text
    }

    fun tap(c: Context): String = pick(
        c,
        if (store(c).gender.contains("女")) listOf(
            "嗯？",
            "在。",
            "戳我做什么，说吧。",
            "有事就讲。",
            "再戳，我可要记账了。",
            "看够了吗？"
        ) else listOf(
            "嗯？",
            "在。",
            "戳我做什么，说吧。",
            "有事就讲。",
            "再戳，我可要记账了。",
            "看够了吗？"
        )
    )

    fun longPress(c: Context): String =
        if (store(c).gender.contains("女")) "想关掉我？去设置里说一声。" else "想关掉我？去设置里说一声。"
}
