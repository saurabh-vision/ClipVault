package com.clipvault.app.features.templates

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Portable, unencrypted JSON import/export handler for templates.
 *
 * Invariants:
 * 1. File size limit: 2 MiB (2,097,152 bytes) to protect against memory exhaustion.
 * 2. Record limit: Maximum 500 templates per import file.
 * 3. Validation: Format tag "clipvault-templates", schema version 1.
 * 4. Conflict handling: Overwrite existing, Rename with suffix "(1)", or Skip duplicate.
 */
object TemplateTransfer {

    const val FORMAT_IDENTIFIER: String = "clipvault-templates"
    const val FORMAT_VERSION: Int = 1
    const val MAX_FILE_SIZE_BYTES: Long = 2 * 1024 * 1024 // 2 MiB
    const val MAX_ITEMS: Int = 500

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    data class TemplateTransferFile(
        @SerialName("format") val format: String = FORMAT_IDENTIFIER,
        @SerialName("version") val version: Int = FORMAT_VERSION,
        @SerialName("exportedAt") val exportedAt: Long,
        @SerialName("templates") val templates: List<TemplateTransferItem>,
    )

    @Serializable
    data class TemplateTransferItem(
        @SerialName("title") val title: String,
        @SerialName("body") val body: String,
        @SerialName("isFavorite") val isFavorite: Boolean = false,
    )

    enum class ConflictResolution {
        OVERWRITE,
        RENAME,
        SKIP,
    }

    data class TemplateImportPreview(
        val totalInFile: Int,
        val validCount: Int,
        val duplicatesCount: Int,
        val candidates: List<TemplateImportCandidate>,
    )

    data class TemplateImportCandidate(
        val item: TemplateTransferItem,
        val isDuplicate: Boolean,
        val existingTemplateId: Long? = null,
    )

    data class TemplateImportResult(
        val importedCount: Int = 0,
        val overwrittenCount: Int = 0,
        val renamedCount: Int = 0,
        val skippedCount: Int = 0,
    )

    /**
     * Serializes a list of templates into standardized JSON.
     */
    fun exportToJson(templates: List<Template>, exportedAt: Long): String {
        val transferFile = TemplateTransferFile(
            exportedAt = exportedAt,
            templates = templates.map {
                TemplateTransferItem(
                    title = it.title,
                    body = it.body,
                    isFavorite = it.isFavorite,
                )
            },
        )
        return json.encodeToString(TemplateTransferFile.serializer(), transferFile)
    }

    /**
     * Parses and strictly validates a JSON template export string.
     */
    fun parseImport(jsonString: String): Result<TemplateTransferFile> {
        val byteSize = jsonString.toByteArray(Charsets.UTF_8).size
        if (byteSize > MAX_FILE_SIZE_BYTES) {
            return Result.failure(
                IllegalArgumentException("File size ($byteSize bytes) exceeds maximum of $MAX_FILE_SIZE_BYTES bytes"),
            )
        }

        return try {
            val file = json.decodeFromString(TemplateTransferFile.serializer(), jsonString)
            if (file.format != FORMAT_IDENTIFIER) {
                return Result.failure(IllegalArgumentException("Unsupported format '${file.format}'"))
            }
            if (file.version != FORMAT_VERSION) {
                return Result.failure(IllegalArgumentException("Unsupported format version ${file.version}"))
            }
            if (file.templates.size > MAX_ITEMS) {
                return Result.failure(
                    IllegalArgumentException("File contains ${file.templates.size} templates (maximum is $MAX_ITEMS)"),
                )
            }
            Result.success(file)
        } catch (e: SerializationException) {
            Result.failure(IllegalArgumentException("Malformed template JSON: ${e.message}", e))
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        }
    }

    /**
     * Previews candidates against currently stored templates to detect duplicates and conflicts.
     */
    fun previewImport(
        file: TemplateTransferFile,
        existing: List<Template>,
    ): TemplateImportPreview {
        val existingByTitle = existing.associateBy { it.title.trim().lowercase() }
        val candidates = mutableListOf<TemplateImportCandidate>()
        var duplicatesCount = 0

        for (item in file.templates) {
            val key = item.title.trim().lowercase()
            val match = existingByTitle[key]
            if (match != null) {
                duplicatesCount++
                candidates.add(
                    TemplateImportCandidate(
                        item = item,
                        isDuplicate = true,
                        existingTemplateId = match.id,
                    ),
                )
            } else {
                candidates.add(
                    TemplateImportCandidate(
                        item = item,
                        isDuplicate = false,
                        existingTemplateId = null,
                    ),
                )
            }
        }

        return TemplateImportPreview(
            totalInFile = file.templates.size,
            validCount = candidates.size,
            duplicatesCount = duplicatesCount,
            candidates = candidates,
        )
    }

    /**
     * Applies imported candidates to the repository using the specified [resolution] policy.
     */
    @Suppress("NestedBlockDepth")
    suspend fun applyImport(
        candidates: List<TemplateImportCandidate>,
        resolution: ConflictResolution,
        repository: TemplateRepository,
    ): Result<TemplateImportResult> {
        var imported = 0
        var overwritten = 0
        var renamed = 0
        var skipped = 0

        for (candidate in candidates) {
            val item = candidate.item
            if (candidate.isDuplicate) {
                when (resolution) {
                    ConflictResolution.SKIP -> {
                        skipped++
                    }
                    ConflictResolution.OVERWRITE -> {
                        val existingId = candidate.existingTemplateId
                        if (existingId != null) {
                            val updateRes = repository.updateTemplate(
                                id = existingId,
                                title = item.title,
                                body = item.body,
                                isFavorite = item.isFavorite,
                            )
                            if (updateRes.isSuccess) {
                                overwritten++
                            } else {
                                skipped++
                            }
                        } else {
                            skipped++
                        }
                    }
                    ConflictResolution.RENAME -> {
                        val newTitle = generateRenamedTitle(item.title)
                        val createRes = repository.createTemplate(
                            title = newTitle,
                            body = item.body,
                            isFavorite = item.isFavorite,
                        )
                        if (createRes.isSuccess) {
                            renamed++
                        } else {
                            skipped++
                        }
                    }
                }
            } else {
                val createRes = repository.createTemplate(
                    title = item.title,
                    body = item.body,
                    isFavorite = item.isFavorite,
                )
                if (createRes.isSuccess) {
                    imported++
                } else {
                    skipped++
                }
            }
        }

        return Result.success(
            TemplateImportResult(
                importedCount = imported,
                overwrittenCount = overwritten,
                renamedCount = renamed,
                skippedCount = skipped,
            ),
        )
    }

    private fun generateRenamedTitle(title: String): String {
        val suffix = " (1)"
        return if (title.length + suffix.length > TemplateEngine.MAX_TITLE_LENGTH) {
            title.take(TemplateEngine.MAX_TITLE_LENGTH - suffix.length) + suffix
        } else {
            "$title$suffix"
        }
    }
}
