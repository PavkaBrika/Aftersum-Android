package com.breckneck.debtbook.core.subscription

import android.content.Context
import androidx.core.content.edit
import com.breckneck.debtbook.BuildConfig
import dagger.Provides
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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
internal object SubscriptionModule {
    @Provides
    @Singleton
    fun billing(@ApplicationContext context: Context, api: PlusApi): PlusBilling =
        if (BuildConfig.PLUS_ENABLED && BuildConfig.PLUS_DEMO) DemoPlusBilling(context) else api

    @Provides
    @Singleton
    fun access(debug: DebugSubscriptionAccess, account: PlusAccount): SubscriptionAccess = object : SubscriptionAccess {
        override val isActive = combine(debug.isActive, account.isActive) { preview, purchased ->
            preview || purchased
        }.stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SharingStarted.Eagerly,
            debug.isActive.value || account.isActive.value)
    }
}
