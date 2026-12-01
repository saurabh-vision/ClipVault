package com.clipvault.app.features.generator

import android.content.Context
import com.clipvault.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Access contract for retrieving the bundled offline wordlist.
 */
interface WordlistRepository {
    suspend fun getWordlist(): Result<List<String>>
}

/**
 * Production implementation reading the EFF Large Wordlist from application assets.
 * Caches the parsed wordlist in-memory to prevent repeated disk I/O.
 */
@Singleton
class AssetWordlistRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : WordlistRepository {

    private var cachedWordlist: List<String>? = null

    companion object {
        const val WORDLIST_ASSET_FILE = "eff_large_wordlist.txt"
        const val EXPECTED_WORDLIST_SIZE = 7776
    }

    override suspend fun getWordlist(): Result<List<String>> = withContext(ioDispatcher) {
        cachedWordlist?.let { return@withContext Result.success(it) }

        try {
            val words = ArrayList<String>(EXPECTED_WORDLIST_SIZE)
            context.assets.open(WORDLIST_ASSET_FILE).use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty()) {
                            val parts = trimmed.split(Regex("\\s+"))
                            val word = if (parts.size >= 2) parts[1].trim() else parts[0].trim()
                            if (word.isNotEmpty()) {
                                words.add(word)
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            if (words.size != EXPECTED_WORDLIST_SIZE) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Wordlist size mismatch: expected $EXPECTED_WORDLIST_SIZE, found ${words.size}",
                    ),
                )
            }

            cachedWordlist = words
            Result.success(words)
        } catch (e: java.io.IOException) {
            Result.failure(e)
        } catch (e: IllegalStateException) {
            Result.failure(e)
        }
    }
}

