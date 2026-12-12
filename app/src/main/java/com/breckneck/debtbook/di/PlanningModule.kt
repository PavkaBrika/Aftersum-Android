package com.breckneck.debtbook.di

import android.content.Context
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.repository.GoalPlanRepository
import com.breckneck.deptbook.domain.repository.LoanCheckRepository
import com.breckneck.deptbook.domain.repository.WorkOrderRepository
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
    fun store(@ApplicationContext context: Context, access: SubscriptionAccess) =
        PlanningStore(AppDataBase(context)) { access.isActive.value }

    @Provides fun limits(store: PlanningStore): ExpenseLimitRepository = store
    @Provides fun goals(store: PlanningStore): GoalPlanRepository = store
    @Provides fun checks(store: PlanningStore): LoanCheckRepository = store
    @Provides fun orders(store: PlanningStore): WorkOrderRepository = store
}
