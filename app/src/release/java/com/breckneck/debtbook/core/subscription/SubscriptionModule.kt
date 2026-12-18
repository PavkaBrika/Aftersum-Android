package com.breckneck.debtbook.core.subscription

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface SubscriptionModule {
    @Binds fun billing(api: PlusApi): PlusBilling
    @Binds fun bindSubscriptionAccess(account: PlusAccount): SubscriptionAccess
}

internal suspend fun Context.preparePlusDemo() = false
