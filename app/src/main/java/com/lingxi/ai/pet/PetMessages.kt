/**
 * 桌宠文案模块
 *
 * 仅保留长按提示；戳一戳回复完全走模型，失败时静默。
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

/** 长按桌宠时显示的本地提示，不耗 token。 */
object PetMessages {

    fun longPress(c: Context): String =
        if (SettingsStore(c).gender.contains("女")) "想关掉我？去设置里说一声。" else "想关掉我？去设置里说一声。"
}
