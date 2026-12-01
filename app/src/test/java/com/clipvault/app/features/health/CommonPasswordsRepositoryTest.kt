package com.clipvault.app.features.health

import android.content.ContextWrapper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CommonPasswordsRepositoryTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyContext = ContextWrapper(null)

    @Test
    fun getCommonPasswords_loads10kPasswordsFromAssetFile() {
        runTest(testDispatcher) {
        val assetFile = listOf(
            File("app/src/main/assets/common_passwords.txt"),
            File("src/main/assets/common_passwords.txt"),
        ).firstOrNull { it.exists() } ?: error("Asset file not found")

        val repository = AssetCommonPasswordsRepository(
            context = dummyContext,
            ioDispatcher = testDispatcher,
        ).apply {
            assetOpener = { FileInputStream(assetFile) }
        }

        val result = repository.getCommonPasswords()
        assertTrue(result.isSuccess)
        val set = result.getOrThrow()
        assertTrue(set.size >= 10000)
        assertTrue(set.contains("password"))
        assertTrue(set.contains("123456"))
        assertTrue(set.contains("qwerty"))

        // Test caching: returns same reference
        val cachedResult = repository.getCommonPasswords()
        assertTrue(set === cachedResult.getOrThrow())
    }
    }

    @Test
    fun getCommonPasswords_whenAssetMissing_returnsFailure() {
        runTest(testDispatcher) {
        val repository = AssetCommonPasswordsRepository(
            context = dummyContext,
            ioDispatcher = testDispatcher,
        ).apply {
            assetOpener = { throw FileNotFoundException("File missing") }
        }

        val result = repository.getCommonPasswords()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }
    }
}
