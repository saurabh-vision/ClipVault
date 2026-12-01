
package com.clipvault.app.di

import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DefaultDatabaseProvider
import com.clipvault.app.data.local.RoomTransactionRunner
import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.dao.DelegatingClipDao
import com.clipvault.app.data.local.dao.DelegatingFolderDao
import com.clipvault.app.data.local.dao.DelegatingTemplateDao
import com.clipvault.app.data.local.dao.DelegatingVaultDao
import com.clipvault.app.data.local.dao.FolderDao
import com.clipvault.app.data.local.dao.TemplateDao
import com.clipvault.app.data.local.dao.VaultDao
import com.clipvault.app.data.local.migration.DefaultDiskSpaceChecker
import com.clipvault.app.data.local.migration.DiskSpaceChecker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module configuring Room database instances, cryptographic storage providers, and DAOs.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseModule {

    @Binds
    @Singleton
    abstract fun bindDatabaseProvider(
        provider: DefaultDatabaseProvider,
    ): DatabaseProvider

    @Binds
    @Singleton
    abstract fun bindClipDao(
        dao: DelegatingClipDao,
    ): ClipDao

    @Binds
    @Singleton
    abstract fun bindVaultDao(
        dao: DelegatingVaultDao,
    ): VaultDao

    @Binds
    @Singleton
    abstract fun bindTemplateDao(
        dao: DelegatingTemplateDao,
    ): TemplateDao

    @Binds
    @Singleton
    abstract fun bindFolderDao(
        dao: DelegatingFolderDao,
    ): FolderDao

    @Binds
    @Singleton
    abstract fun bindTransactionRunner(
        runner: RoomTransactionRunner,
    ): TransactionRunner

    @Binds
    @Singleton
    abstract fun bindDiskSpaceChecker(
        checker: DefaultDiskSpaceChecker,
    ): DiskSpaceChecker
}
