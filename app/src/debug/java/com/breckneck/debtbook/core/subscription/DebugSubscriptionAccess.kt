package com.breckneck.debtbook.core.subscription

import android.content.Context
import androidx.core.content.edit
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
internal class DebugSubscriptionAccess @Inject constructor(
    @ApplicationContext context: Context,
) : SubscriptionAccess {
    private val preferences = context.getSharedPreferences("dev_subscription", Context.MODE_PRIVATE)
    private val active = MutableStateFlow(preferences.getBoolean("active", false))
    override val isActive = active.asStateFlow()

    fun setActive(enabled: Boolean) {
        preferences.edit { putBoolean("active", enabled) }
        active.value = enabled
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SubscriptionModule {
    @Binds fun bindSubscriptionAccess(access: DebugSubscriptionAccess): SubscriptionAccess
}
