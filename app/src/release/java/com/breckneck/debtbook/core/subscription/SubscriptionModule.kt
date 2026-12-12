package com.breckneck.debtbook.core.subscription

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@Module
@InstallIn(SingletonComponent::class)
internal object SubscriptionModule {
    // Keep access closed until a verified subscription provider is available.
    @Provides
    @Singleton
    fun provideSubscriptionAccess(): SubscriptionAccess = object : SubscriptionAccess {
        override val isActive = MutableStateFlow(false).asStateFlow()
    }
}
