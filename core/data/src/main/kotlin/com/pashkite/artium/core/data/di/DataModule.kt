package com.pashkite.artium.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.pashkite.artium.core.data.backup.AndroidDiskSpaceProvider
import com.pashkite.artium.core.data.backup.BackupRepositoryImpl
import com.pashkite.artium.core.data.backup.DiskSpaceProvider
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.ArtiumMigrations.applyArtiumMigrations
import com.pashkite.artium.core.data.local.ArtiumStoragePaths
import com.pashkite.artium.core.data.local.dao.AssetDao
import com.pashkite.artium.core.data.local.dao.CurriculumDao
import com.pashkite.artium.core.data.local.dao.FeedbackDao
import com.pashkite.artium.core.data.local.dao.PracticeDao
import com.pashkite.artium.core.data.local.dao.ProjectDao
import com.pashkite.artium.core.data.local.dao.ReferenceBoardDao
import com.pashkite.artium.core.data.preferences.SettingsRepositoryImpl
import com.pashkite.artium.core.data.repository.AssetRepositoryImpl
import com.pashkite.artium.core.data.repository.CurriculumRepositoryImpl
import com.pashkite.artium.core.data.repository.FeedbackRepositoryImpl
import com.pashkite.artium.core.data.repository.PracticeRepositoryImpl
import com.pashkite.artium.core.data.repository.ProjectRepositoryImpl
import com.pashkite.artium.core.data.repository.ReferenceBoardRepositoryImpl
import com.pashkite.artium.core.data.security.AndroidKeystoreSecretCipher
import com.pashkite.artium.core.data.security.SecretCipher
import com.pashkite.artium.core.data.security.SecretStoreImpl
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.SecretStore
import com.pashkite.artium.core.model.SystemClockProvider
import com.pashkite.artium.core.model.repository.AssetRepository
import com.pashkite.artium.core.model.repository.BackupRepository
import com.pashkite.artium.core.model.repository.CurriculumRepository
import com.pashkite.artium.core.model.repository.FeedbackRepository
import com.pashkite.artium.core.model.repository.PracticeRepository
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.ReferenceBoardRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataProvidesModule {

    @Provides
    @Singleton
    fun provideClockProvider(): ClockProvider = SystemClockProvider

    @Provides
    @Singleton
    fun provideStoragePaths(@ApplicationContext context: Context): ArtiumStoragePaths =
        ArtiumStoragePaths(context)

    @Provides
    @Singleton
    fun provideDiskSpaceProvider(): DiskSpaceProvider = AndroidDiskSpaceProvider()

    @Provides
    @Singleton
    fun provideArtiumDatabase(@ApplicationContext context: Context): ArtiumDatabase =
        Room.databaseBuilder(
            context,
            ArtiumDatabase::class.java,
            ArtiumDatabase.DATABASE_NAME,
        )
            .applyArtiumMigrations()
            .build()

    @Provides
    fun provideCurriculumDao(db: ArtiumDatabase): CurriculumDao = db.curriculumDao()

    @Provides
    fun provideProjectDao(db: ArtiumDatabase): ProjectDao = db.projectDao()

    @Provides
    fun provideAssetDao(db: ArtiumDatabase): AssetDao = db.assetDao()

    @Provides
    fun providePracticeDao(db: ArtiumDatabase): PracticeDao = db.practiceDao()

    @Provides
    fun provideFeedbackDao(db: ArtiumDatabase): FeedbackDao = db.feedbackDao()

    @Provides
    fun provideReferenceBoardDao(db: ArtiumDatabase): ReferenceBoardDao = db.referenceBoardDao()

    @Provides
    @Singleton
    fun provideSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("artium_settings") },
        )

    @Provides
    @Singleton
    fun provideSecretCipher(): SecretCipher = AndroidKeystoreSecretCipher()

    @Provides
    @Singleton
    fun provideSecretStore(
        storagePaths: ArtiumStoragePaths,
        secretCipher: SecretCipher,
    ): SecretStore = SecretStoreImpl(
        storageFile = storagePaths.secretsFile,
        cipher = secretCipher,
    )

    @Provides
    @Singleton
    fun provideBackupRepository(
        @dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context,
        database: ArtiumDatabase,
        storagePaths: ArtiumStoragePaths,
        clockProvider: ClockProvider,
        diskSpaceProvider: DiskSpaceProvider,
    ): BackupRepository = BackupRepositoryImpl(
        database = database,
        storagePaths = storagePaths,
        clockProvider = clockProvider,
        diskSpaceProvider = diskSpaceProvider,
        // Recorded in each backup's manifest: the installed app's real version.
        appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "unknown",
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindsModule {

    @Binds
    @Singleton
    abstract fun bindProjectRepository(impl: ProjectRepositoryImpl): ProjectRepository

    @Binds
    @Singleton
    abstract fun bindCurriculumRepository(impl: CurriculumRepositoryImpl): CurriculumRepository

    @Binds
    @Singleton
    abstract fun bindPracticeRepository(impl: PracticeRepositoryImpl): PracticeRepository

    @Binds
    @Singleton
    abstract fun bindAssetRepository(impl: AssetRepositoryImpl): AssetRepository

    @Binds
    @Singleton
    abstract fun bindReferenceBoardRepository(impl: ReferenceBoardRepositoryImpl): ReferenceBoardRepository

    @Binds
    @Singleton
    abstract fun bindFeedbackRepository(impl: FeedbackRepositoryImpl): FeedbackRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
}
