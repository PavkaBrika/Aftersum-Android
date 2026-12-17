package com.breckneck.debtbook.core.subscription

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface SubscriptionModule {
    @Binds fun bindSubscriptionAccess(account: PlusAccount): SubscriptionAccess
}
