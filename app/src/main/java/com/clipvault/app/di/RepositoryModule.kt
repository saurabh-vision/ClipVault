package com.clipvault.app.di

import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.DefaultClipboardHelper
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.CapturePreferencesDataStore
import com.clipvault.app.data.local.KeyboardPreferences
import com.clipvault.app.data.local.KeyboardPreferencesDataStore
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.data.local.OnboardingPreferencesDataStore
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.data.local.RetentionPreferencesDataStore
import com.clipvault.app.data.local.SearchPreferences
import com.clipvault.app.data.local.SearchPreferencesDataStore
import com.clipvault.app.data.local.TemplatePreferences
import com.clipvault.app.data.local.TemplatePreferencesDataStore
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.keyboard.ClipboardSource
import com.clipvault.app.features.keyboard.DefaultClipboardSource
import com.clipvault.app.features.keyboard.DefaultKeyboardStatusChecker
import com.clipvault.app.features.keyboard.KeyboardStatusChecker
import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Named
import javax.inject.Singleton

/**
 * Hilt module binding repository, time provider, and clipboard helper implementations.
 */
@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions")
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindClipRepository(
        impl: DefaultClipRepository,
    ): ClipRepository

    @Binds
    @Singleton
    abstract fun bindClipClassifier(
        impl: com.clipvault.app.features.clips.DefaultClipClassifier,
    ): com.clipvault.app.features.clips.ClipClassifier

    @Binds
    @Singleton
    abstract fun bindTimeProvider(
        impl: SystemTimeProvider,
    ): TimeProvider

    @Binds
    @Singleton
    abstract fun bindClipboardHelper(
        impl: DefaultClipboardHelper,
    ): ClipboardHelper

    @Binds
    @Singleton
    abstract fun bindSearchPreferences(
        impl: SearchPreferencesDataStore,
    ): SearchPreferences

    @Binds
    @Singleton
    abstract fun bindTemplatePreferences(
        impl: TemplatePreferencesDataStore,
    ): TemplatePreferences

    @Binds
    @Singleton
    abstract fun bindRetentionPreferences(
        impl: RetentionPreferencesDataStore,
    ): RetentionPreferences

    @Binds
    @Singleton
    abstract fun bindKeyboardPreferences(
        impl: KeyboardPreferencesDataStore,
    ): KeyboardPreferences

    @Binds
    @Singleton
    abstract fun bindKeyboardStatusChecker(
        impl: DefaultKeyboardStatusChecker,
    ): KeyboardStatusChecker

    @Binds
    @Singleton
    abstract fun bindCapturePreferences(
        impl: CapturePreferencesDataStore,
    ): CapturePreferences

    @Binds
    @Singleton
    abstract fun bindClipboardSource(
        impl: DefaultClipboardSource,
    ): ClipboardSource

    @Binds
    @Singleton
    abstract fun bindOnboardingPreferences(
        impl: OnboardingPreferencesDataStore,
    ): OnboardingPreferences

    @Binds
    @Singleton
    abstract fun bindSecurityPreferences(
        impl: com.clipvault.app.data.local.SecurityPreferencesDataStore,
    ): com.clipvault.app.data.local.SecurityPreferences

    @Binds
    @Singleton
    abstract fun bindVaultRepository(
        impl: com.clipvault.app.features.vault.DefaultVaultRepository,
    ): com.clipvault.app.features.vault.VaultRepository

    @Binds
    @Singleton
    abstract fun bindSecureClipboardClearer(
        impl: com.clipvault.app.features.clips.DefaultSecureClipboardClearer,
    ): com.clipvault.app.features.clips.SecureClipboardClearer

    @Binds
    @Singleton
    abstract fun bindWordlistRepository(
        impl: com.clipvault.app.features.generator.AssetWordlistRepository,
    ): com.clipvault.app.features.generator.WordlistRepository

    @Binds
    @Singleton
    abstract fun bindGeneratorPreferences(
        impl: com.clipvault.app.data.local.GeneratorPreferencesDataStore,
    ): com.clipvault.app.data.local.GeneratorPreferences

    @Binds
    @Singleton
    abstract fun bindRandomSource(
        impl: com.clipvault.app.features.generator.SecureRandomSource,
    ): com.clipvault.app.features.generator.RandomSource

    @Binds
    @Singleton
    abstract fun bindHealthPreferences(
        impl: com.clipvault.app.data.local.HealthPreferencesDataStore,
    ): com.clipvault.app.data.local.HealthPreferences

    @Binds
    @Singleton
    abstract fun bindCommonPasswordsRepository(
        impl: com.clipvault.app.features.health.AssetCommonPasswordsRepository,
    ): com.clipvault.app.features.health.CommonPasswordsRepository

    @Binds
    @Singleton
    abstract fun bindHealthScanner(
        impl: com.clipvault.app.features.health.DefaultHealthScanner,
    ): com.clipvault.app.features.health.HealthScanner

    @Binds
    @Singleton
    abstract fun bindBackupPreferences(
        impl: com.clipvault.app.data.local.BackupPreferencesDataStore,
    ): com.clipvault.app.data.local.BackupPreferences

    @Binds
    @Singleton
    abstract fun bindBackupService(
        impl: com.clipvault.app.features.backup.DefaultBackupService,
    ): com.clipvault.app.features.backup.BackupService

    @Binds
    @Singleton
    abstract fun bindTemplateRepository(
        impl: com.clipvault.app.features.templates.DefaultTemplateRepository,
    ): com.clipvault.app.features.templates.TemplateRepository

    @Binds
    @Singleton
    abstract fun bindFolderRepository(
        impl: com.clipvault.app.features.folders.DefaultFolderRepository,
    ): com.clipvault.app.features.folders.FolderRepository

    @Binds
    @Singleton
    abstract fun bindPackageSource(
        impl: com.clipvault.app.features.rules.DefaultPackageSource,
    ): com.clipvault.app.features.rules.PackageSource

    @Binds
    @Singleton
    abstract fun bindToolsPreferences(
        impl: com.clipvault.app.data.local.ToolsPreferencesDataStore,
    ): com.clipvault.app.data.local.ToolsPreferences

    @Binds
    @Singleton
    abstract fun bindSmartActionLauncher(
        impl: com.clipvault.app.features.tools.DefaultSmartActionLauncher,
    ): com.clipvault.app.features.tools.SmartActionLauncher

    @Binds
    @Singleton
    abstract fun bindAutoTimeChecker(
        impl: com.clipvault.app.features.totp.DefaultAutoTimeChecker,
    ): com.clipvault.app.features.totp.AutoTimeChecker

    @Binds
    @Singleton
    abstract fun bindImportPreferences(
        impl: com.clipvault.app.data.local.ImportPreferencesDataStore,
    ): com.clipvault.app.data.local.ImportPreferences

    @Binds
    @Singleton
    abstract fun bindImportDocumentClient(
        impl: com.clipvault.app.features.importer.AndroidImportDocumentClient,
    ): com.clipvault.app.features.importer.ImportDocumentClient

    @Binds
    @Singleton
    abstract fun bindAutofillPreferences(
        impl: com.clipvault.app.data.local.AutofillPreferencesDataStore,
    ): com.clipvault.app.data.local.AutofillPreferences

    @Binds
    @Singleton
    abstract fun bindPackageInspector(
        impl: com.clipvault.app.features.privacy.DefaultPackageInspector,
    ): com.clipvault.app.features.privacy.PackageInspector

    @Binds
    @Singleton
    abstract fun bindStatsCounters(
        impl: com.clipvault.app.features.stats.DefaultStatsCounters,
    ): com.clipvault.app.features.stats.StatsCounters

    @Binds
    @Singleton
    abstract fun bindScanPreferences(
        impl: com.clipvault.app.data.local.ScanPreferencesDataStore,
    ): com.clipvault.app.data.local.ScanPreferences

    @Binds
    @Singleton
    abstract fun bindOcrEngine(
        impl: com.clipvault.app.features.scan.TesseractOcrEngine,
    ): com.clipvault.app.features.scan.OcrEngine

    @Binds
    @Singleton
    abstract fun bindClearAllWipeGateway(
        impl: com.clipvault.app.features.settings.DefaultClearAllWipeGateway,
    ): com.clipvault.app.features.settings.ClearAllWipeGateway

    companion object {
        @Provides
        @Named("preRestoreDir")
        fun providePreRestoreDir(@ApplicationContext context: Context): File =
            File(context.filesDir, "pre_restore")
    }
}
