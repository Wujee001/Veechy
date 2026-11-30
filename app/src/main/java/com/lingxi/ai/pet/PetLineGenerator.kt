/**
 * 桌宠戳一戳回复生成模块
 *
 * 拼装人设、真实时间、课表与对话历史，走模型生成一句 20~30 字的简短回复。
 * 断网或未配置时回落本地台词；模型失败原因写入运行日志。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-24
 * 版本：      1.15.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.pet

import android.content.Context
import com.lingxi.ai.data.ChatStore
import com.lingxi.ai.data.InnerVoice
import com.lingxi.ai.data.Persona
import com.lingxi.ai.data.SettingsStore
import com.lingxi.ai.data.Timetable
import com.lingxi.ai.log.MlnLog
import com.lingxi.ai.net.ApiClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * 被戳一下时冒出的那句话。
 *
 * 走模型：注入真实时间、课表、用户提示词、隐藏人设，以及当前对话最近几轮，
 * 让 TA 顺着当前会话简短回一句（20~30 字），显示在脑袋旁边的小气泡里。
 * 断网 / 未配置 API / 生成失败时退回本地短句，保证气泡不会空。
 */
object PetLineGenerator {

    private const val RULES =
        "对方刚刚戳了你一下，你要顺着上面的对话简短回一句。\n" +
            "要求：\n" +
            "1）20~30 个字，只说一句；不要写〔〕、不要引号、不要表情、不要解释。\n" +
            "2）语气符合人设：温柔里带一点掌控感，不客套、不喊口号。\n" +
            "3）优先接住对方刚才的话；没有可接的话，再结合真实时间或课表关心一句。\n" +
            "4）不许编造现实：不要说你在做什么、不要说看到对方在做什么、不要虚构事件。\n" +
            "5）小气泡里显示，别写长句，别分点。"

    suspend fun generatePoke(context: Context): String {
        val remote = try {
            remote(context)
        } catch (t: Throwable) {
            MlnLog.w("PetPoke", "戳一下回复走模型失败，回落本地短句", t)
            null
        }
        if (!remote.isNullOrBlank()) {
            MlnLog.i("PetPoke", "戳一下回复已走模型生成，本次消耗少量 token")
            return remote
        }
        return PetMessages.tap(context)
    }

    private suspend fun remote(context: Context): String {
        val settings = SettingsStore(context)
        val providers = settings.loadProviders()
        val provider = settings.activeProviderId
            ?.let { id -> providers.firstOrNull { it.id == id } }
            ?: providers.firstOrNull { it.enabled && it.models.isNotEmpty() }
            ?: throw IllegalStateException("未配置供应商")
        if (provider.apiKey.isBlank()) throw IllegalStateException("未填写 API Key")
        val model = settings.activeModelId ?: provider.models.firstOrNull()?.id
        if (model.isNullOrBlank()) throw IllegalStateException("未选择模型")

        val courses = if (settings.timetableEnabled) {
            Timetable.decode(settings.timetableJson)
        } else {
            emptyList()
        }

        val arr = JSONArray()
        arr.put(system("【当前真实时间】" + Timetable.describe(courses)))
        if (settings.systemPrompt.isNotBlank()) arr.put(system(settings.systemPrompt))
        arr.put(system(Persona.block(settings.gender)))
        arr.put(system(RULES))

        val convo = ChatStore(context).list().firstOrNull()
        val history = convo?.messages
            ?.filter { !it.error && it.text.isNotBlank() && !it.pet }
            ?.takeLast(8)
            .orEmpty()
        for (m in history) {
            val text = InnerVoice.bodyOnly(m.text).take(500)
            if (text.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("role", if (m.role == "user") "user" else "assistant")
                    .put("content", text)
            )
        }
        arr.put(JSONObject().put("role", "user").put("content", "（对方戳了你一下，简短回一句。）"))

        val sb = StringBuilder()
        ApiClient().streamChat(
            base = provider.baseUrl,
            key = provider.apiKey,
            model = model,
            messages = arr,
            temperature = 0.9,
            onDelta = { sb.append(it) }
        )
        return clean(sb.toString())
    }

    private fun system(text: String): JSONObject =
        JSONObject().put("role", "system").put("content", text)

    private fun clean(raw: String): String {
        val noVoice = raw.replace(Regex("〔[^〕]*〕"), " ").trim()
        val line = noVoice.split('\n').firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val unquoted = line.trim('「', '」', '"', '\'', '“', '”', ' ', '…')
        if (unquoted.isBlank()) return ""
        // 只保留第一句，并压到小气泡能容纳的 30 字内
        val end = Regex("[。！？!?]").find(unquoted)
        val sentence = if (end != null) unquoted.substring(0, end.range.last + 1) else unquoted
        return sentence.take(30).trim()
    }
}
