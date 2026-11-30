/**
 * Veechy 立绘桌宠视图模块
 *
 * 以静态 PNG 立绘差分呈现桌宠：按图片实际可见像素归一化，呼吸/浮动/眨眼补动感；
 * 气泡直接画在人物头部旁边，小字自动换行；不走来走去，不依赖三维渲染。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-30
 * 版本：      1.15.2
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.pet.chibi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import com.lingxi.ai.R
import java.util.Calendar
import java.util.Random
import kotlin.math.sin

/**
 * 约 1.2 cm 高的 Veechy 立绘桌宠。
 *
 * 行为链：发呆 → 跳一下 → 挥手 → 坐下 → 躺下 → 发呆，
 * 每态从对应差分图中随机取一张；点她会切到挥手或惊喜表情。
 * 立绘使用裁切修正版 1.2 资源，按「非透明像素」边界缩放对齐，
 * 避免透明留白造成边缘忽大忽小或像被裁掉。
 * 不会左右走动（静态差分没有迈腿动作，走起来很怪）。
 */
class VeechyView(context: Context) : View(context) {

    private enum class Act { IDLE, JUMP, WAVE, SIT, LIE }

    /** 各行为态可用的立绘资源。静态差分，不做逐帧动画。 */
    private val poseSets = mapOf(
        Act.IDLE to intArrayOf(
            R.drawable.vee_01_front_hug_bichon,
            R.drawable.vee_10_calm,
            R.drawable.vee_16_cuddle,
            R.drawable.vee_17_standing_hug,
            R.drawable.vee_02_side_hug_bichon,
            R.drawable.vee_07_curious,
            R.drawable.vee_11_questioning,
            R.drawable.vee_03_back_view,
            R.drawable.vee_18_back_with_bichon
        ),
        Act.JUMP to intArrayOf(
            R.drawable.vee_08_happy,
            R.drawable.vee_17_standing_hug
        ),
        Act.WAVE to intArrayOf(
            R.drawable.vee_12_shy,
            R.drawable.vee_16_cuddle,
            R.drawable.vee_08_happy
        ),
        Act.SIT to intArrayOf(
            R.drawable.vee_04_seated_hug_bichon,
            R.drawable.vee_15_teary,
            R.drawable.vee_09_jealous_annoyed
        ),
        Act.LIE to intArrayOf(
            R.drawable.vee_05_sleepy_hug_bichon,
            R.drawable.vee_06_lying_hug_bichon,
            R.drawable.vee_13_sleeping_with_bichon
        )
    )

    private val blinkRes = R.drawable.vee_05_sleepy_hug_bichon

    @Volatile
    private var currentPose: Bitmap? = null
    private var currentRes = 0
    private val cache = HashMap<Int, Bitmap>()
    private val boundsCache = HashMap<Int, Rect>()
    private val blinkPose: Bitmap by lazy { bitmap(blinkRes) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dstRect = RectF()
    private val rnd = Random()

    /** 人物实际身高：12 mm。按可见像素而非整张 PNG 计算。 */
    private val figurePx = mm(12f)

    private var state = Act.IDLE
    private var stateStart = 0L
    private var stateDur = 3000L

    private var yDrift = 0f
    private var blinkStart = 0L
    private var nextBlinkAt = 0L
    private var jumpHeight = 0f

    // 脑袋旁边的小气泡：直接画在画布上，跟着桌宠一起被拖动。
    private var bubbleText: String? = null
    private var bubbleStart = 0L
    private var bubbleHoldMs = 6000L
    private val bubbleRect = RectF()
    private val bubbleTail = Path()
    private val bubbleBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE07C5CFF.toInt()
    }
    private val bubbleTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = sp(8f)
    }

    private val frame = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 33)
        }
    }

    private fun mm(v: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_MM, v, resources.displayMetrics
    )

    private fun sp(v: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics
    )

    private fun bitmap(resId: Int): Bitmap {
        cache[resId]?.let { return it }
        val opt = BitmapFactory.Options().apply {
            // @2x 素材保留原始分辨率，由 dstRect + FILTER_BITMAP_FLAG 平滑缩放，
            // 避免 inSampleSize 降采样带来的边缘锯齿/毛边。
            inSampleSize = 1
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeResource(resources, resId, opt)
            ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        cache[resId] = bmp
        return bmp
    }

    /** 取真正有内容的区域（alpha > 12），消除各差分图透明留白不一致。 */
    private fun visibleBounds(resId: Int, bmp: Bitmap): Rect {
        boundsCache[resId]?.let { return it }
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var l = w
        var t = h
        var r = -1
        var b = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((pixels[row + x] ushr 24) > 12) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
            }
        }
        val rect = if (r < 0) Rect(0, 0, w, h) else Rect(l, t, r + 1, b + 1)
        boundsCache[resId] = rect
        return rect
    }

    private fun pickPose() {
        val set = poseSets[state] ?: return
        currentRes = set[rnd.nextInt(set.size)]
        currentPose = bitmap(currentRes)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        stateStart = now()
        pickPose()
        removeCallbacks(frame)
        post(frame)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = now()
        advance(t)
        applyPose(t)

        val blinking = blink(t)
        val res = if (blinking) blinkRes else currentRes
        val pose = if (blinking) blinkPose else currentPose
        if (res == 0 || pose == null || pose.isRecycled) return

        // 按可见像素归一化：底边对齐，躺姿/站姿切换时不会忽大忽小。
        val bounds = visibleBounds(res, pose)
        val scale = figurePx / bounds.height().coerceAtLeast(1).toFloat()
        val w = bounds.width().coerceAtLeast(1) * scale
        val h = figurePx
        val breathing = 1f + sin(t / 520f) * 0.012f
        val bottom = height - h * 0.04f + yDrift - jumpHeight * figurePx
        val left = width / 2f - w / 2f
        val drawnH = h * breathing

        dstRect.set(left, bottom - drawnH, left + w, bottom)
        paint.alpha = if (isNight()) 205 else 255
        canvas.drawBitmap(pose, bounds, dstRect, paint)

        drawBubble(canvas, t, dstRect)
    }

    /**
     * 触摸命中检测：只有落在当前立绘的非透明像素上才响应。
     * x/y 为本 View 的局部坐标；透明区域不占用点击。
     */
    /** 当前立绘实际绘制宽度，供悬浮窗按人物本身贴边，而不是按整块透明窗口。 */
    fun figureWidth(): Float = dstRect.width()

    fun hitTest(x: Float, y: Float): Boolean {
        if (dstRect.width() <= 0f || dstRect.height() <= 0f) return false
        if (x < dstRect.left || x > dstRect.right || y < dstRect.top || y > dstRect.bottom) return false

        val t = now()
        val blinking = blink(t)
        val res = if (blinking) blinkRes else currentRes
        val pose = if (blinking) blinkPose else currentPose
        if (res == 0 || pose == null || pose.isRecycled) return false

        val bounds = visibleBounds(res, pose)
        val sx = (bounds.left + (x - dstRect.left) / dstRect.width() * bounds.width()).toInt()
            .coerceIn(bounds.left, bounds.right - 1)
        val sy = (bounds.top + (y - dstRect.top) / dstRect.height() * bounds.height()).toInt()
            .coerceIn(bounds.top, bounds.bottom - 1)
        return (pose.getPixel(sx, sy) ushr 24) > 40
    }

    // ------------------------------------------------------------ 小气泡

    /**
     * 显示气泡。holdMs = 0 表示常驻，直到被 [clearBubble] 或下一次 [showBubble] 覆盖。
     * 模型生成期间用常驻的“打字中……”提示，避免等待时被误认为没反应。
     */
    fun showBubble(text: String, holdMs: Long = 6000) {
        if (text.isBlank()) return
        bubbleText = text
        bubbleStart = now()
        bubbleHoldMs = holdMs.coerceAtLeast(0L)
        invalidate()
    }

    fun showTyping() = showBubble("打字中……", 0L)

    fun clearBubble() {
        if (bubbleText == null) return
        bubbleText = null
        invalidate()
    }

    private fun drawBubble(canvas: Canvas, t: Long, figure: RectF) {
        val msg = bubbleText
        if (msg.isNullOrBlank()) {
            bubbleText = null
            return
        }
        val elapsed = t - bubbleStart
        val persistent = bubbleHoldMs == 0L
        if (!persistent && elapsed >= bubbleHoldMs) {
            bubbleText = null
            return
        }
        val alpha = when {
            elapsed < 160 -> ((elapsed.toFloat() / 160f) * 255).toInt().coerceIn(0, 255)
            !persistent && elapsed > bubbleHoldMs - 220 ->
                (((bubbleHoldMs - elapsed).toFloat() / 220f) * 255).toInt().coerceIn(0, 255)
            else -> 255
        }

        val maxW = mm(13f).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(msg, 0, msg.length, bubbleTextPaint, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.05f)
            .setIncludePad(false)
            .build()

        val pad = mm(1.6f)
        val bw = (layout.width + pad * 2f).coerceAtMost(width - mm(2f))
        val bh = layout.height + pad * 2f
        val headX = figure.centerX()
        val headY = figure.top + figure.height() * 0.16f

        var bx = headX + figure.width() * 0.34f
        var by = headY - bh * 0.55f
        if (bx + bw > width - mm(1f)) bx = headX - figure.width() * 0.34f - bw
        bx = bx.coerceIn(mm(1f), (width - bw - mm(1f)).coerceAtLeast(mm(1f)))
        by = by.coerceIn(mm(1f), (height - bh - mm(1f)).coerceAtLeast(mm(1f)))

        bubbleRect.set(bx, by, bx + bw, by + bh)
        bubbleBg.alpha = alpha
        bubbleTextPaint.alpha = alpha
        canvas.drawRoundRect(bubbleRect, mm(2.4f), mm(2.4f), bubbleBg)

        // 小尖角指向脑袋
        val anchorX = if (bx > headX) bx else bx + bw
        val tipX = if (bx > headX) anchorX + mm(2f) else anchorX - mm(2f)
        val tipY = by + bh * 0.62f
        bubbleTail.reset()
        bubbleTail.moveTo(anchorX, tipY - mm(1.2f))
        bubbleTail.lineTo(tipX, tipY)
        bubbleTail.lineTo(anchorX, tipY + mm(1.2f))
        bubbleTail.close()
        canvas.drawPath(bubbleTail, bubbleBg)

        canvas.save()
        canvas.translate(bx + pad, by + pad)
        layout.draw(canvas)
        canvas.restore()
    }

    // ------------------------------------------------------------ 对外动作

    fun poke() {
        setState(if (rnd.nextBoolean()) Act.WAVE else Act.JUMP, now())
    }

    fun wave() {
        setState(Act.WAVE, now())
    }

    // ------------------------------------------------------------ 行为链

    private fun now(): Long = android.os.SystemClock.uptimeMillis()

    private fun isNight(): Boolean {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return h >= 23 || h <= 5
    }

    private fun advance(t: Long) {
        if (t - stateStart < stateDur) return
        chooseNext(t)
    }

    private fun chooseNext(t: Long) {
        val r = rnd.nextFloat()
        val next = if (isNight()) {
            when {
                r < 0.50f -> Act.LIE
                r < 0.72f -> Act.SIT
                else -> Act.IDLE
            }
        } else {
            when {
                r < 0.34f -> Act.IDLE
                r < 0.50f -> Act.JUMP
                r < 0.62f -> Act.WAVE
                r < 0.78f -> Act.SIT
                else -> Act.LIE
            }
        }
        setState(next, t)
    }

    private fun setState(act: Act, t: Long) {
        state = act
        stateStart = t
        stateDur = when (act) {
            Act.IDLE -> 2600 + rnd.nextInt(2600).toLong()
            Act.JUMP -> 1050
            Act.WAVE -> 2000
            Act.SIT -> 5000 + rnd.nextInt(4000).toLong()
            Act.LIE -> 7000 + rnd.nextInt(6000).toLong()
        }
        pickPose()
    }

    private fun applyPose(t: Long) {
        val u = ((t - stateStart).toFloat() / stateDur.toFloat()).coerceIn(0f, 1f)
        var offsetY = 0f
        jumpHeight = 0f

        when (state) {
            Act.JUMP -> {
                jumpHeight = if (u in 0.15f..0.85f) {
                    (sin(Math.PI * ((u - 0.15f) / 0.7f)).toFloat() * 0.26f).coerceAtLeast(0f)
                } else 0f
            }
            Act.SIT -> offsetY = -0.08f
            Act.LIE -> offsetY = -0.12f
            else -> Unit
        }
        // offsetY 以 figurePx 为单位，叠加到底部对齐位置。
        yDrift = offsetY * figurePx
    }

    private fun blink(t: Long): Boolean {
        if (state == Act.LIE && t - stateStart > 1600) return true
        if (t > nextBlinkAt) {
            blinkStart = t
            nextBlinkAt = t + 2600 + rnd.nextInt(2800)
        }
        val d = t - blinkStart
        return d in 0L..170L
    }
}
