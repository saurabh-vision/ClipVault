package com.clipvault.app.di

import com.clipvault.app.security.AesGcmCipher
import com.clipvault.app.security.AndroidKeystoreProvider
import com.clipvault.app.security.BiometricAuthenticator
import com.clipvault.app.security.DefaultBiometricAuthenticator
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.KeyDerivation
import com.clipvault.app.security.KeystoreProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.security.SecureRandom
import javax.inject.Singleton

/**
 * Hilt module configuring cryptographic primitives, keystore provider, and biometric authentication.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    @Singleton
    abstract fun bindAesGcmCipher(
        impl: JcaAesGcmCipher,
    ): AesGcmCipher

    @Binds
    @Singleton
    abstract fun bindKeyDerivation(
        impl: DefaultKeyDerivation,
    ): KeyDerivation

    @Binds
    @Singleton
    abstract fun bindKeystoreProvider(
        impl: AndroidKeystoreProvider,
    ): KeystoreProvider

    @Binds
    @Singleton
    abstract fun bindBiometricAuthenticator(
        impl: DefaultBiometricAuthenticator,
    ): BiometricAuthenticator

    companion object {
        @Provides
        @Singleton
        fun provideSecureRandom(): SecureRandom = SecureRandom()
    }
}

