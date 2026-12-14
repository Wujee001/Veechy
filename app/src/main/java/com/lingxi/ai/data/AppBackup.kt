/**
 * 数据迁移模块
 *
 * 把设置（shared_prefs 下的 xml）与本地文件（chats / journal / kb / images）
 * 打成一个 zip 写到用户选的位置，反向也能读回覆盖本机数据。
 * 导入前会先把现有数据整份复制到 filesDir/_prev_data 兜底。
 * 用途：换安装包名（com.lingxi.ai → com.veechy.ai）后把数据搬过去。
 *
 * 注意：prefs 里有 API Key，导出的 zip 不要发给别人。
 *
 * 作者：      @Wujee001
 * 创建日期：  2026-12-14
 * 版本：      1.0.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object AppBackup {

    /** 参与备份的 filesDir 子目录；logs 不搬（体积大且无意义） */
    private val DATA_DIRS = listOf("chats", "journal", "kb", "images")

    /** 导入前自动兜底的位置，本身不参与备份 */
    private const val SAFE_DIR = "_prev_data"

    private const val MARK = "VeechyBackup/1"

    /** 单个文件超过这个体积就跳过，避免把视频塞进 zip */
    private const val MAX_FILE = 64L * 1024 * 1024

    data class Result(val files: Int, val bytes: Long)

    /** 导出：设置 + 本地文件 → zip（写入 SAF 给来的 uri）。 */
    fun export(ctx: Context, uri: Uri): Result {
        val size = longArrayOf(0)
        val count = intArrayOf(0)
        ctx.contentResolver.openOutputStream(uri)?.use { raw ->
            ZipOutputStream(raw).use { zip ->
                zip.putNextEntry(ZipEntry("MARK.txt"))
                zip.write(MARK.toByteArray())
                zip.closeEntry()

                File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".xml") }
                    ?.sortedBy { it.name }
                    ?.forEach { writeEntry(zip, "prefs/${it.name}", it, size, count) }

                DATA_DIRS.forEach { dirName ->
                    val dir = File(ctx.filesDir, dirName)
                    if (!dir.isDirectory) return@forEach
                    dir.walkTopDown()
                        .filter { it.isFile && it.length() <= MAX_FILE }
                        .sortedBy { it.path }
                        .forEach { file ->
                            val rel = file.relativeTo(dir).path.replace(File.separatorChar, '/')
                            writeEntry(zip, "files/$dirName/$rel", file, size, count)
                        }
                }
            }
        }
        return Result(count[0], size[0])
    }

    /** 导入：读 zip 覆盖本机数据；调用方需在完成后重启 App 才生效。 */
    fun import(ctx: Context, uri: Uri): Result {
        backupCurrent(ctx)

        val size = longArrayOf(0)
        val count = intArrayOf(0)
        ctx.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val target = targetOf(ctx, entry.name)
                        if (target != null) {
                            target.parentFile?.mkdirs()
                            target.outputStream().use { out -> copyStream(zip, out, size) }
                            count[0]++
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        return Result(count[0], size[0])
    }

    /** 体积文案，设置页直接用。 */
    fun readable(bytes: Long): String = when {
        bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /**
     * 重启自己。
     * SharedPreferences 在进程内是缓存的，导入完不重启读到的还是旧值；
     * 用闹钟把启动页挂到 0.5 秒后，再杀掉当前进程。
     */
    fun restartSelf(ctx: Context) {
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            ctx, 0, launch,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 500, pending)
        Process.killProcess(Process.myPid())
    }

    // -------------------------------------------------------------- 内部工具

    /** 覆盖前的兜底：现有 prefs 与文件整份复制到 filesDir/_prev_data。 */
    private fun backupCurrent(ctx: Context) {
        val safe = File(ctx.filesDir, SAFE_DIR)
        safe.deleteRecursively()
        File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()
            ?.filter { it.isFile && it.name.endsWith(".xml") }
            ?.forEach { copyTree(it, File(safe, "prefs/${it.name}")) }
        DATA_DIRS.forEach { name ->
            val dir = File(ctx.filesDir, name)
            if (dir.isDirectory) copyTree(dir, File(safe, name))
        }
    }

    /** zip 条目 → 本机路径；不认识的、越界的都返回 null。 */
    private fun targetOf(ctx: Context, name: String): File? {
        if (name.contains("..")) return null
        return when {
            name.startsWith("prefs/") && name.endsWith(".xml") ->
                File(ctx.applicationInfo.dataDir, "shared_prefs/" + name.removePrefix("prefs/"))
            name.startsWith("files/") -> {
                val rest = name.removePrefix("files/")
                val dirName = rest.substringBefore('/')
                if (dirName !in DATA_DIRS || !rest.contains('/')) null
                else File(ctx.filesDir, rest)
            }
            else -> null
        }
    }

    private fun writeEntry(
        zip: ZipOutputStream,
        name: String,
        src: File,
        size: LongArray,
        count: IntArray
    ) {
        zip.putNextEntry(ZipEntry(name))
        src.inputStream().use { input -> copyStream(input, zip, size) }
        zip.closeEntry()
        count[0]++
    }

    private fun copyStream(input: java.io.InputStream, out: java.io.OutputStream, size: LongArray) {
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
            size[0] = size[0] + n
        }
    }

    private fun copyTree(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { copyTree(it, File(dst, it.name)) }
        } else if (src.isFile) {
            dst.parentFile?.mkdirs()
            runCatching {
                src.inputStream().use { input ->
                    dst.outputStream().use { out -> copyStream(input, out, longArrayOf(0)) }
                }
            }
        }
    }
}
