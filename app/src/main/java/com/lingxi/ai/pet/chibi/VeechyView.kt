/**
 * Veechy 立绘桌宠视图模块
 *
 * 以静态 PNG 立绘差分呈现桌宠：保留原六态行为链，用呼吸缩放、浮动、
 * 眨眼切帧与左右位移补足动态感；不依赖三维渲染，无额外第三方库。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-30
 * 版本：      1.14.1
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.pet.chibi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import com.lingxi.ai.R
import java.util.Calendar
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * 1.2 cm 高的 Veechy 立绘桌宠。
 *
 * 行为链：发呆 → 走来走去 → 跳一下 → 坐下 → 躺下 → 挥手，
 * 每态从对应差分图中随机取一张；点她会切到挥手或惊喜表情。
 * 素材为静态帧，动感由代码补呼吸、浮动、眨眼与位移实现。
 */
class VeechyView(context: Context) : View(context) {

    private enum class Act { IDLE, WALK, JUMP, WAVE, SIT, LIE }

    /** 各行为态可用的立绘资源。静态差分，不做逐帧动画。 */
    private val poseSets = mapOf(
        Act.IDLE to intArrayOf(
            R.drawable.vee_01_front_with_bichon,
            R.drawable.vee_10_calm_hug,
            R.drawable.vee_16_smiling_cuddle,
            R.drawable.vee_17_standing_with_bichon
        ),
        Act.WALK to intArrayOf(
            R.drawable.vee_02_side_with_bichon,
            R.drawable.vee_07_curious_hug,
            R.drawable.vee_03_back_view,
            R.drawable.vee_18_back_with_bichon
        ),
        Act.JUMP to intArrayOf(
            R.drawable.vee_08_happy_hug,
            R.drawable.vee_12_surprised_hug
        ),
        Act.WAVE to intArrayOf(
            R.drawable.vee_11_shy_hug,
            R.drawable.vee_16_smiling_cuddle,
            R.drawable.vee_08_happy_hug
        ),
        Act.SIT to intArrayOf(
            R.drawable.vee_04_seated_hug_bichon,
            R.drawable.vee_15_teary_hug,
            R.drawable.vee_09_annoyed_hug
        ),
        Act.LIE to intArrayOf(
            R.drawable.vee_05_sleepy_hug_bichon,
            R.drawable.vee_06_lying_with_bichon,
            R.drawable.vee_13_sleeping_with_bichon
        )
    )

    @Volatile
    private var currentPose: Bitmap? = null
    private val cache = HashMap<Int, Bitmap>()
    private val blinkPose: Bitmap by lazy { bitmap(R.drawable.vee_05_sleepy_hug_bichon) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dstRect = RectF()
    private val rnd = Random()

    /** 人物实际身高：12 mm。 */
    private val figurePx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_MM, 12f, resources.displayMetrics
    )

    private var state = Act.IDLE
    private var stateStart = 0L
    private var stateDur = 3000L

    private var rootX = 0f
    private var startX = 0f
    private var targetX = 0f
    private var yDrift = 0f

    private var blinkStart = 0L
    private var nextBlinkAt = 0L
    private var jumpHeight = 0f

    private val frame = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 33)
        }
    }

    private fun bitmap(resId: Int): Bitmap {
        cache[resId]?.let { return it }
        val opt = BitmapFactory.Options().apply {
            inSampleSize = 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeResource(resources, resId, opt)
            ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        cache[resId] = bmp
        return bmp
    }

    private fun pickPose() {
        val set = poseSets[state] ?: return
        currentPose = bitmap(set[rnd.nextInt(set.size)])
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

        val pose = if (blink(t)) blinkPose else currentPose
        if (pose == null || pose.isRecycled) return

        // 按高度归一化，底边对齐，避免横躺立绘与竖立立绘切换时忽大忽小。
        val scale = figurePx / pose.height.toFloat()
        val w = pose.width * scale
        val h = pose.height * scale
        val breathing = 1f + sin(t / 520f) * 0.012f
        // 底边对齐（略微上收 4%），跳跃时整体上移。
        val bottom = height - h * 0.04f + yDrift - jumpHeight * figurePx
        val left = width / 2f + rootX - w / 2f

        // 必须用带 dstRect 的重载真正缩放：@2x 原图约 600×800 px，
        // 直接按原尺寸画会被 19mm 高的容器裁掉下半身，只露出头部。
        val drawnH = h * breathing
        dstRect.set(left, bottom - drawnH, left + w, bottom)
        paint.alpha = if (isNight()) 205 else 255
        canvas.drawBitmap(pose, null, dstRect, paint)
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
        if (state == Act.WALK) rootX = targetX
        chooseNext(t)
    }

    private fun chooseNext(t: Long) {
        val r = rnd.nextFloat()
        val next = if (isNight()) {
            when {
                r < 0.45f -> Act.LIE
                r < 0.65f -> Act.SIT
                r < 0.90f -> Act.IDLE
                else -> Act.WALK
            }
        } else {
            when {
                r < 0.34f -> Act.WALK
                r < 0.50f -> Act.IDLE
                r < 0.62f -> Act.JUMP
                r < 0.72f -> Act.WAVE
                r < 0.86f -> Act.SIT
                else -> Act.LIE
            }
        }
        setState(next, t)
    }

    private fun setState(act: Act, t: Long) {
        state = act
        stateStart = t
        when (act) {
            Act.IDLE -> stateDur = 2600 + rnd.nextInt(2600).toLong()
            Act.WALK -> {
                startX = rootX
                targetX = -0.55f + rnd.nextFloat() * 1.1f
                if (abs(targetX - rootX) < 0.18f) {
                    targetX = if (rootX > 0) rootX - 0.45f else rootX + 0.45f
                }
                targetX = targetX.coerceIn(-0.58f, 0.58f)
                stateDur = (abs(targetX - startX) / 0.30f * 1000).toLong().coerceAtLeast(800)
            }
            Act.JUMP -> stateDur = 1050
            Act.WAVE -> stateDur = 2000
            Act.SIT -> stateDur = 5000 + rnd.nextInt(4000).toLong()
            Act.LIE -> stateDur = 7000 + rnd.nextInt(6000).toLong()
        }
        pickPose()
    }

    private fun applyPose(t: Long) {
        val u = ((t - stateStart).toFloat() / stateDur.toFloat()).coerceIn(0f, 1f)
        val local = (t - stateStart) / 1000f
        var offsetY = 0f
        jumpHeight = 0f

        when (state) {
            Act.WALK -> {
                rootX = (startX + (targetX - startX) * u) * figurePx * 0.9f
                offsetY = abs(sin(local * 7.5f)) * 0.06f
            }
            Act.JUMP -> {
                jumpHeight = if (u in 0.15f..0.85f) {
                    (sin(Math.PI * ((u - 0.15f) / 0.7f)).toFloat() * 0.26f).coerceAtLeast(0f)
                } else 0f
            }
            Act.SIT -> offsetY = -0.08f
            Act.LIE -> offsetY = -0.12f
            else -> Unit
        }
        if (state != Act.WALK) rootX *= 0.94f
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
