/**
 * 日志系统模块
 *
 * 提供 Veechy 运行日志的写入、分级过滤、文件轮转与最近片段读取。
 * 控制台走 Logcat，文件落 context.filesDir/logs/Mln_veechy.log，不上传。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-29
 * 版本：      1.13.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */
package com.lingxi.ai.log

import android.content.Context
import android.util.Log
import com.lingxi.ai.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOG_DIR = "logs"
private const val LOG_FILE = "Mln_veechy.log"
private const val MAX_FILE_BYTES = 256 * 1024
private const val MAX_LINE_CHARS = 200

/** 日志级别，按严重度递增。 */
enum class MlnLogLevel { DEBUG, INFO, WARN, ERROR }

/**
 * 日志单例。init 后可通过 d/i/w/e 写入；设置页通过 readRecent 读取尾部。
 * 所有落盘内容先脱敏；写入失败只降级到控制台，不影响业务。
 */
object MlnLog {

    private val writeLock = Any()
    private val stampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
    private val secretPair = Regex("(?i)(api[_-]?key|token|secret|password|authorization|bearer)\\s*[:=]\\s*[^\\s,;]+")
    private val skToken = Regex("sk-[A-Za-z0-9_-]{6,}")

    @Volatile
    private var minLevel: MlnLogLevel = MlnLogLevel.DEBUG

    @Volatile
    private var consoleEnabled: Boolean = BuildConfig.DEBUG

    @Volatile
    private var fileEnabled: Boolean = true

    @Volatile
    private var appContext: Context? = null

    /**
     * 建立唯一实例并配置输出。可重复调用，后一次覆盖前一次配置。
     *
     * @param context 任意 Context，内部只保留 applicationContext
     * @param level 最低写入级别，低于此级别的调用直接丢弃
     * @param console 是否同时输出到 Logcat，默认仅调试版开启
     * @param file 是否写入私有目录日志文件
     */
    fun init(
        context: Context,
        level: MlnLogLevel = MlnLogLevel.DEBUG,
        console: Boolean = BuildConfig.DEBUG,
        file: Boolean = true
    ) {
        val ctx = context.applicationContext
        minLevel = level
        consoleEnabled = console
        fileEnabled = file
        appContext = ctx
        if (file) ensureDir(ctx)
    }

    /** 写 DEBUG 日志。 */
    fun d(tag: String, msg: String) = log(MlnLogLevel.DEBUG, tag, msg, null)

    /** 写 INFO 日志。 */
    fun i(tag: String, msg: String) = log(MlnLogLevel.INFO, tag, msg, null)

    /** 写 WARN 日志。 */
    fun w(tag: String, msg: String) = log(MlnLogLevel.WARN, tag, msg, null)

    /** 写 WARN 日志并附异常堆栈。 */
    fun w(tag: String, msg: String, throwable: Throwable) = log(MlnLogLevel.WARN, tag, msg, throwable)

    /** 写 ERROR 日志（不带异常）。 */
    fun e(tag: String, msg: String) = log(MlnLogLevel.ERROR, tag, msg, null)

    /** 写 ERROR 日志并附异常堆栈。 */
    fun e(tag: String, msg: String, throwable: Throwable) = log(MlnLogLevel.ERROR, tag, msg, throwable)

    /**
     * 读取最近日志片段。
     *
     * 用处: 输入 Context 与最大字节数，返回日志文件末尾的若干行，供日志小窗显示。
     * 数据形态: maxBytes 必须为正；从末尾回读，首行若为半行则丢弃；单行超 200 字符截断。
     * 副作用: 只读文件；顺带记录 applicationContext 供后续写入使用；自身不打日志（防递归）。
     * @return 按时间正序排列的行；文件不存在、读失败或 maxBytes <= 0 时返回空列表
     */
    fun readRecent(context: Context, maxBytes: Int = 65536): List<String> {
        if (maxBytes <= 0) return emptyList()
        val ctx = context.applicationContext
        ensureContext(ctx)
        val file = File(File(ctx.filesDir, LOG_DIR), LOG_FILE)
        if (!file.exists() || file.length() == 0L) return emptyList()
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val total = raf.length()
                val start = maxOf(0L, total - maxBytes.toLong())
                raf.seek(start)
                val bytes = ByteArray((total - start).toInt())
                raf.readFully(bytes)
                val raw = String(bytes, Charsets.UTF_8).split('\n')
                val lines = if (start > 0L && raw.size > 1) raw.drop(1) else raw
                lines.map { it.trimEnd('\r') }
                    .filter { it.isNotBlank() }
                    .map { if (it.length > MAX_LINE_CHARS) it.take(MAX_LINE_CHARS) + "…" else it }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun log(level: MlnLogLevel, tag: String, msg: String, throwable: Throwable?) {
        if (level.ordinal < minLevel.ordinal) return
        synchronized(writeLock) {
            val line = buildString {
                append(stampFormat.format(Date()))
                append(" [").append(level.name).append("] [").append(tag).append("] ")
                append(sanitize(msg))
                if (throwable != null) append('\n').append(sanitize(throwable.stackTraceToString()))
            }
            if (consoleEnabled) {
                when (level) {
                    MlnLogLevel.DEBUG -> Log.d(tag, line)
                    MlnLogLevel.INFO -> Log.i(tag, line)
                    MlnLogLevel.WARN -> if (throwable != null) Log.w(tag, line, throwable) else Log.w(tag, line)
                    MlnLogLevel.ERROR -> if (throwable != null) Log.e(tag, line, throwable) else Log.e(tag, line)
                }
            }
            val ctx = appContext
            if (fileEnabled && ctx != null) appendFile(ctx, line)
        }
    }

    private fun appendFile(ctx: Context, line: String) {
        try {
            val dir = File(ctx.filesDir, LOG_DIR)
            if (!dir.exists() && !dir.mkdirs()) return
            val file = File(dir, LOG_FILE)
            if (file.exists() && file.length() >= MAX_FILE_BYTES) {
                val backup = File(dir, "$LOG_FILE.1")
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
            FileOutputStream(file, true).use { out ->
                out.write(line.toByteArray(Charsets.UTF_8))
                out.write('\n'.code)
            }
        } catch (_: Exception) {
            // 日志落盘失败不得影响业务；此处不递归打日志。
        }
    }

    /** 确保 Context 可用，供尚未 init 时从 UI 侧懒启动。 */
    private fun ensureContext(ctx: Context) {
        if (appContext == null) {
            synchronized(writeLock) {
                if (appContext == null) {
                    appContext = ctx
                    if (fileEnabled) ensureDir(ctx)
                }
            }
        }
    }

    private fun ensureDir(ctx: Context) {
        try {
            val dir = File(ctx.filesDir, LOG_DIR)
            if (!dir.exists()) dir.mkdirs()
        } catch (_: Exception) {
            // 内部存储不可写时静默降级，仅保留 Logcat 输出。
        }
    }

    /** 脱敏：键值对形式的凭据打码，sk- 开头的令牌整体打码。 */
    private fun sanitize(text: String): String =
        skToken.replace(secretPair.replace(text) { match -> "${match.groupValues[1]}=***" }, "sk-***")
}
