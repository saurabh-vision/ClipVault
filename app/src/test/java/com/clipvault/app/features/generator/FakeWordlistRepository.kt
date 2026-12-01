package com.clipvault.app.features.generator

class FakeWordlistRepository(
    private val wordlist: List<String> = listOf(
        "abacus", "abdomen", "abdominal", "abide", "ability",
        "battery", "blanket", "bicycle", "border", "breeze",
        "candle", "carpet", "camera", "channel", "clover",
        "dolphin", "dragon", "dinner", "dancer", "doctor",
    ),
    private val shouldFail: Boolean = false,
) : WordlistRepository {

    override suspend fun getWordlist(): Result<List<String>> {
        if (shouldFail) {
            return Result.failure(IllegalStateException("Simulated wordlist load error"))
        }
        return Result.success(wordlist)
    }
}

