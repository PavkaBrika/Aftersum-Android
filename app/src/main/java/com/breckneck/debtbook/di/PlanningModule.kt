package com.breckneck.debtbook.di

import android.content.Context
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.planning.PlanningAccess
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.repository.GoalPlanRepository
import com.breckneck.deptbook.domain.repository.LoanCheckRepository
import com.breckneck.deptbook.domain.repository.WorkOrderRepository
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import database.AppDataBase
import repository.PlanningStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object PlanningModule {
    @Provides
    @Singleton
    fun planningAccess(subscription: Lazy<SubscriptionAccess>) =
        PlanningAccess.resolve(BuildConfig.PLUS_ENABLED, subscription::get)

    @Provides
    @Singleton
    fun store(@ApplicationContext context: Context, access: PlanningAccess) =
        PlanningStore(AppDataBase(context)) { access.unrestricted.value }

    @Provides fun limits(store: PlanningStore): ExpenseLimitRepository = store
    @Provides fun goals(store: PlanningStore): GoalPlanRepository = store
    @Provides fun checks(store: PlanningStore): LoanCheckRepository = store
    @Provides fun orders(store: PlanningStore): WorkOrderRepository = store
}
