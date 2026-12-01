package com.clipvault.app.features.health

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
 * Access contract for retrieving the bundled offline common passwords list.
 */
interface CommonPasswordsRepository {
    suspend fun getCommonPasswords(): Result<Set<String>>
}

/**
 * Production implementation reading the SecLists 10,000 common passwords from assets.
 * Caches in memory as a HashSet for fast O(1) membership lookups.
 */
@Singleton
class AssetCommonPasswordsRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : CommonPasswordsRepository {

    private var cachedPasswords: Set<String>? = null
    internal var assetOpener: (String) -> java.io.InputStream = { assetPath ->
        context.assets.open(assetPath)
    }

    companion object {
        const val COMMON_PASSWORDS_ASSET_FILE = "common_passwords.txt"
        const val MINIMUM_EXPECTED_COUNT = 5000
    }

    override suspend fun getCommonPasswords(): Result<Set<String>> = withContext(ioDispatcher) {
        cachedPasswords?.let { return@withContext Result.success(it) }

        try {
            val set = HashSet<String>(12000)
            assetOpener(COMMON_PASSWORDS_ASSET_FILE).use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim().lowercase().removePrefix("\uFEFF")
                        if (trimmed.isNotEmpty()) {
                            set.add(trimmed)
                        }
                        line = reader.readLine()
                    }
                }
            }

            if (set.size < MINIMUM_EXPECTED_COUNT) {
                return@withContext Result.failure(
                    IllegalStateException("Common passwords list too small: found ${set.size}"),
                )
            }

            cachedPasswords = set
            Result.success(set)
        } catch (e: java.io.IOException) {
            Result.failure(e)
        } catch (e: IllegalStateException) {
            Result.failure(e)
        }
    }
}

