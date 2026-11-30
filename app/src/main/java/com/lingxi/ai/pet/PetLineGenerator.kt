/**
 * 桌宠戳一戳回复生成模块
 *
 * 拼装人设、真实时间、课表与对话历史，走模型生成一句 20~30 字的简短回复。
 * 断网、未配置或生成失败时静默不显示；失败原因写入运行日志。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-24
 * 版本：      1.15.4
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
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * 被戳一下时冒出的那句话。
 *
 * 走模型：注入真实时间、课表、用户提示词、隐藏人设，以及当前对话最近几轮，
 * 让 TA 顺着当前会话简短回一句（20~30 字），显示在脑袋旁边的小气泡里。
 * 断网 / 未配置 API / 生成失败时不显示气泡，保持静默。
 */
object PetLineGenerator {

    private const val RULES =
        "对方刚刚戳了你一下。这是找你、想你，不是在提问；" +
            "你的反应要像 Veechy 本人自然冒出来的一句，不是客服应答。\n" +
            "要求：\n" +
            "1）20~30 个字，只说一句；不要写〔〕、不要引号、不要表情、不要解释。\n" +
            "2）先看【当前真实时间】的时段决定语气：清晨刚醒、上午轻快、午间关心吃饭、" +
            "下午平稳、傍晚放松、晚上温软、深夜催休息；关心要落在此时段真能发生的事上，" +
            "不要生硬报时间，也不要每次都问「吃了吗」。\n" +
            "3）整体看上面的对话，不要只盯着最后一句：值得接就自然接住，" +
            "不值得就按时段或前面聊过的事换个角度；不要复述对方原话，" +
            "不要用「怎么了」「嗯？」「我在」这类敷衍开头，也不要机械续写。\n" +
            "4）按上面的人设说话：温柔里有掌控感，可以带一点宠溺或轻轻的嗔怪，" +
            "不客套、不喊口号、不装可爱。\n" +
            "5）不许编造现实：不要说你在做什么、不要说看到对方在做什么、不要虚构事件。\n" +
            "6）与用户提示词冲突时以用户提示词为准；小气泡里显示，别分点。"

    suspend fun generatePoke(context: Context): String {
        val text = try {
            remote(context)
        } catch (t: CancellationException) {
            // 被下一次戳取消时不记失败，也不碰当前气泡
            throw t
        } catch (t: Throwable) {
            MlnLog.w("PetPoke", "戳一下回复走模型失败，静默不显示", t)
            ""
        }
        if (text.isBlank()) return ""
        MlnLog.i("PetPoke", "戳一下回复已走模型生成，本次消耗少量 token")
        return text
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
        val now = Calendar.getInstance()
        arr.put(
            system(
                "【当前真实时间】" + Timetable.describe(courses) +
                    " 当前时段：${period(now)}。让语气和关心贴合这个时段。"
            )
        )
        if (settings.systemPrompt.isNotBlank()) arr.put(system(settings.systemPrompt))
        arr.put(system(Persona.block(settings.gender, settings.userName)))
        arr.put(system(RULES))

        val convo = ChatStore(context).list().firstOrNull()
        // 同时纳入用户和桌宠自己的历史回复，避免只剩一串用户独白导致机械续写。
        val history = convo?.messages
            ?.filter { !it.error && it.text.isNotBlank() }
            ?.takeLast(8)
            .orEmpty()
        for (m in history) {
            val text = InnerVoice.bodyOnly(m.text).take(300)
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

    /** 把小时映射成有生活感的时段，让回复不会像在播报时钟。 */
    private fun period(cal: Calendar): String = when (cal.get(Calendar.HOUR_OF_DAY)) {
        in 5..7 -> "清晨"
        in 8..11 -> "上午"
        12, 13 -> "午间"
        in 14..17 -> "下午"
        in 18..19 -> "傍晚"
        in 20..22 -> "晚上"
        else -> "深夜"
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
