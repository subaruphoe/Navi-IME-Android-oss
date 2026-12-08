package org.noadiah.navi.open.voice

import androidx.compose.ui.geometry.Rect
import org.noadiah.navi.open.core.ASRRescoredSegment
import org.noadiah.navi.open.core.ASRSegmentAlternative
import java.util.UUID

enum class VoiceTriggerMode {
    THUMB_HOLD
}

/** 鍵盤大面積按壓／工具列語音輸入之視覺與收音狀態。 */
data class VoiceBigBangState(
    val phase: Phase = Phase.IDLE,
    val triggerMode: VoiceTriggerMode = VoiceTriggerMode.THUMB_HOLD,
    val originX: Float = 0f,
    val originY: Float = 0f,
    val startUptimeMs: Long = 0L,
    val collapseStartUptimeMs: Long = 0L,
    val statusText: String = "",
    val isMicReady: Boolean = false,
    val requiresSettingsAction: Boolean = false
) {
    enum class Phase {
        IDLE,
        ACTIVE,
        RECOGNIZING,
        COLLAPSING
    }

    val isVisible: Boolean get() = phase != Phase.IDLE
    val showsTopStatusCapsule: Boolean get() = phase == Phase.ACTIVE || phase == Phase.RECOGNIZING
}

data class VoiceAudioMeter(
    val level: Float = 0f,
    val low: Float = 0f,
    val mid: Float = 0f,
    val high: Float = 0f
)

/** 頂欄藍線 Mirror 校對條中的單一分詞片段（保留完整候選池支援隨時改回原詞或換其他異寫）。 */
data class VoiceMirrorSegmentItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val rawText: String,
    val reading: String? = null,
    val isPunctuation: Boolean = false,
    val uncertain: Boolean = false,
    val autoCorrected: Boolean = false,
    val scoreGain: Int = 0,
    val candidatePool: List<ASRSegmentAlternative> = emptyList()
) {
    val alternatives: List<ASRSegmentAlternative>
        get() = candidatePool.filter { it.text != text }.take(3)

    val showsBlueUnderline: Boolean
        get() = !isPunctuation && uncertain && candidatePool.size > 1

    companion object {
        fun fromRescoredSegment(seg: ASRRescoredSegment): VoiceMirrorSegmentItem {
            val pool = ArrayList<ASRSegmentAlternative>()
            val seen = HashSet<String>()
            if (seg.text.isNotEmpty()) {
                seen.add(seg.text)
                val initialSource = if (seg.autoCorrected) "navi_context" else "asr_raw"
                pool.add(ASRSegmentAlternative(seg.text, initialSource, seg.scoreGain, seg.reading))
            }
            for (alt in seg.alternatives) {
                if (alt.text.isNotEmpty() && seen.add(alt.text)) {
                    pool.add(alt)
                }
            }
            return VoiceMirrorSegmentItem(
                text = seg.text,
                rawText = seg.rawText,
                reading = seg.reading,
                isPunctuation = seg.isPunctuation,
                uncertain = seg.uncertain,
                autoCorrected = seg.autoCorrected,
                scoreGain = seg.scoreGain,
                candidatePool = pool
            )
        }
    }
}

/** 語音重排完成後的頂欄藍線校對會話狀態。 */
data class VoiceMirrorSession(
    val segments: List<VoiceMirrorSegmentItem>,
    val activePopoverSegmentId: String? = null,
    val activePopoverAnchorRect: Rect? = null
) {
    val fullCommittedText: String
        get() = segments.joinToString("") { it.text }
}
