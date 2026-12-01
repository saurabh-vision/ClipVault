package com.clipvault.app.features.tools

import com.clipvault.app.data.local.entity.Clip

/**
 * Pure Kotlin utility for merging multiple selected clips safely without modifying originals.
 */
object MergeUtils {

    /**
     * Merges [clips] according to [config].
     *
     * Rules:
     * - Sensitive clips are skipped and counted in [MergeResult.skippedSensitiveCount].
     * - Trashed clips are excluded.
     * - At most [ToolsConstants.MAX_MERGE_CLIPS] non-sensitive clips are processed.
     * - Output stops gracefully before exceeding [ToolsConstants.MAX_MERGE_CHARS] characters.
     */
    fun mergeClips(
        clips: List<Clip>,
        config: MergeConfig = MergeConfig(),
    ): MergeResult {
        val ordered = orderClips(clips.filterNot { it.isTrashed }, config.order)
        val separator = resolveSeparator(config)

        val skippedSensitive = ordered.count { it.isSensitive }
        val nonSensitive = ordered.filterNot { it.isSensitive }
        val truncatedByCount = nonSensitive.size > ToolsConstants.MAX_MERGE_CLIPS
        val cappedClips = nonSensitive.take(ToolsConstants.MAX_MERGE_CLIPS)

        var droppedDuplicates = 0
        var truncatedByChars = false

        val seen = HashSet<String>()
        val selectedContents = ArrayList<String>(cappedClips.size)
        for (clip in cappedClips) {
            val piece = if (config.trimEach) clip.content.trim() else clip.content
            if (!config.removeDuplicates || seen.add(piece)) {
                selectedContents.add(piece)
            } else {
                droppedDuplicates++
            }
        }

        val builder = StringBuilder()
        var mergedCount = 0
        for (piece in selectedContents) {
            val neededSep = if (mergedCount > 0) separator else ""
            val nextLen = builder.length + neededSep.length + piece.length
            if (nextLen > ToolsConstants.MAX_MERGE_CHARS) {
                truncatedByChars = true
                break
            }
            builder.append(neededSep)
            builder.append(piece)
            mergedCount++
        }

        return MergeResult(
            text = builder.toString(),
            mergedCount = mergedCount,
            skippedSensitiveCount = skippedSensitive,
            droppedDuplicateCount = droppedDuplicates,
            truncatedByCountLimit = truncatedByCount,
            truncatedByCharLimit = truncatedByChars,
        )
    }

    private fun orderClips(clips: List<Clip>, order: MergeOrder): List<Clip> = when (order) {
        MergeOrder.SELECTION_ORDER -> clips
        MergeOrder.CHRONOLOGICAL_NEWEST_FIRST -> clips.sortedByDescending { it.createdAt }
        MergeOrder.CHRONOLOGICAL_OLDEST_FIRST -> clips.sortedBy { it.createdAt }
    }

    private fun resolveSeparator(config: MergeConfig): String = when (config.separator) {
        MergeSeparator.CUSTOM -> config.customSeparator.take(ToolsConstants.MAX_CUSTOM_SEPARATOR_LENGTH)
        else -> config.separator.literal
    }
}
