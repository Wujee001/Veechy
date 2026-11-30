/**
 * 手帐数据模块
 *
 * 定义手帐条目并提供本地 JSON 存储。
 * 由 JournalStore 负责增删改查，数据落在 filesDir。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-19
 * 版本：      1.10.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.data

import android.content.Context
import com.lingxi.ai.log.MlnLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class JournalEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val body: String = "",
    val images: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("body", body)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("images", JSONArray().also { a -> images.forEach { a.put(it) } })
    }

    companion object {
        fun fromJson(o: JSONObject): JournalEntry {
            val list = ArrayList<String>()
            o.optJSONArray("images")?.let { a ->
                for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let(list::add)
            }
            return JournalEntry(
                id = o.optString("id", UUID.randomUUID().toString()),
                title = o.optString("title"),
                body = o.optString("body"),
                images = list,
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
            )
        }
    }
}

/** 手帐：一条一个 JSON 文件，图片存 filesDir/images。 */
class JournalStore(context: Context) {

    private val dir = File(context.filesDir, "journal").apply { mkdirs() }

    fun list(): List<JournalEntry> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching { JournalEntry.fromJson(JSONObject(f.readText())) }
                .getOrElse { e ->
                    MlnLog.w("存储", "手帐条目损坏：${f.name}：${e.message}", e)
                    null
                }
        }.sortedByDescending { it.updatedAt }
    }

    fun save(entry: JournalEntry): JournalEntry {
        val stamped = entry.copy(updatedAt = System.currentTimeMillis())
        val ok = runCatching { File(dir, "${stamped.id}.json").writeText(stamped.toJson().toString()) }
        if (ok.isFailure) {
            MlnLog.e("存储", "手帐保存失败：${stamped.title}：${ok.exceptionOrNull()?.message}", ok.exceptionOrNull()!!)
        } else {
            MlnLog.i("存储", "手帐保存成功：${stamped.title}")
        }
        return stamped
    }

    fun delete(id: String) {
        val ok = runCatching { File(dir, "$id.json").delete() }
        if (ok.isSuccess) MlnLog.i("存储", "手帐删除成功：$id")
        else MlnLog.w("存储", "手帐删除失败：$id")
    }
}