/**
 * ISBN 查询模块
 *
 * 按 ISBN 查询公开书目元数据并生成知识库文本。
 * 依次请求 Google Books 与 Open Library，失败时抛出 IOException。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-15
 * 版本：      1.2.1
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.kb

import com.lingxi.ai.log.MlnLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * ISBN → 书目元数据（标题、作者、出版社、年份、页数、分类、简介、链接）。
 *
 * 只取公开的书目接口（Google Books / Open Library），不抓取书籍正文。
 */
object IsbnLookup {

    data class BookInfo(
        val isbn: String,
        val title: String,
        val authors: String,
        val publisher: String,
        val year: String,
        val pages: String,
        val subjects: String,
        val description: String,
        val link: String,
        val origin: String = "online"
    ) {
        fun toKbText(): String = buildString {
            appendLine("书名：$title")
            if (authors.isNotBlank()) appendLine("作者：$authors")
            if (publisher.isNotBlank()) appendLine("出版社：$publisher")
            if (year.isNotBlank()) appendLine("出版年：$year")
            if (pages.isNotBlank()) appendLine("页数：$pages")
            if (subjects.isNotBlank()) appendLine("分类：$subjects")
            appendLine("ISBN：$isbn")
            if (link.isNotBlank()) appendLine("书目页：$link")
            if (description.isNotBlank()) {
                appendLine()
                appendLine("简介：")
                append(description)
            }
        }
    }

    // 国内 googleapis 基本不可达，快速失败即可，不拖住整体查询
    private val googleClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    // openlibrary 一般能通但慢，给足时间
    private val openClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    private fun normalize(raw: String): String =
        raw.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()

    /**
     * 两个公开源并发查询，谁先返回可用结果用谁；都失败时给出可读原因。
     */
    suspend fun lookup(raw: String): BookInfo = withContext(Dispatchers.IO) {
        val isbn = normalize(raw)
        if (isbn.length != 10 && isbn.length != 13) {
            throw IOException("ISBN 应为 10 位或 13 位，你输入的是 ${isbn.length} 位")
        }

        val googleDeferred = async { runCatching { google(isbn) } }
        val openDeferred = async { runCatching { openLibrary(isbn) } }
        val g = googleDeferred.await().getOrElse { e ->
            MlnLog.d("书目", "Google Books 查询失败：${e.message}")
            null
        }
        val o = openDeferred.await().getOrElse { e ->
            MlnLog.d("书目", "Open Library 查询失败：${e.message}")
            null
        }

        val found = g ?: o
        if (found == null) {
            MlnLog.w("书目", "ISBN 查询无结果：$isbn")
            throw IOException(
                "没查到这本书。可能是网络无法访问 Google Books / Open Library，" +
                    "或该 ISBN 未收录。可稍后重试，或直接上传电子版。"
            )
        }
        MlnLog.i("书目", "ISBN 查询成功：$isbn《${found.title}》来源 ${found.origin}")
        return@withContext found
    }

    // ---------------------------------------------------------------- Google Books

    private fun google(isbn: String): BookInfo? {
        val req = Request.Builder()
            .url("https://www.googleapis.com/books/v1/volumes?q=isbn:$isbn")
            .get()
            .build()
        googleClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val json = JSONObject(body)
            val items = json.optJSONArray("items") ?: return null
            if (items.length() == 0) return null
            val v = items.getJSONObject(0).optJSONObject("volumeInfo") ?: return null

            val authors = v.optJSONArray("authors")?.let { a ->
                (0 until a.length()).joinToString("、") { a.optString(it) }
            }.orEmpty()
            val cats = v.optJSONArray("categories")?.let { a ->
                (0 until a.length()).joinToString("、") { a.optString(it) }
            }.orEmpty()

            return BookInfo(
                isbn = isbn,
                title = v.optString("title"),
                authors = authors,
                publisher = v.optString("publisher"),
                year = v.optString("publishedDate"),
                pages = v.optInt("pageCount", 0).takeIf { it > 0 }?.toString().orEmpty(),
                subjects = cats,
                description = v.optString("description"),
                link = v.optString("infoLink")
            )
        }
    }

    // ---------------------------------------------------------------- Open Library

    private fun openLibrary(isbn: String): BookInfo? {
        val req = Request.Builder()
            .url("https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=data")
            .get()
            .build()
        openClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val root = JSONObject(body)
            val v = root.optJSONObject("ISBN:$isbn") ?: return null

            fun names(key: String): String {
                val arr = v.optJSONArray(key) ?: return ""
                return (0 until arr.length()).joinToString("、") {
                    arr.getJSONObject(it).optString("name")
                }
            }

            return BookInfo(
                isbn = isbn,
                title = v.optString("title"),
                authors = names("authors"),
                publisher = names("publishers"),
                year = v.optString("publish_date"),
                pages = v.optString("number_of_pages").let { if (it == "0") "" else it },
                subjects = names("subjects"),
                description = v.optString("notes"),
                link = v.optString("url")
            )
        }
    }
}
