package com.clipvault.app.data.local.migration

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Interface abstracting usable disk space checks for deterministic unit testing.
 */
interface DiskSpaceChecker {
    fun getUsableSpaceBytes(directory: File): Long
}

@Singleton
class DefaultDiskSpaceChecker @Inject constructor() : DiskSpaceChecker {
    override fun getUsableSpaceBytes(directory: File): Long {
        return directory.usableSpace
    }
}

