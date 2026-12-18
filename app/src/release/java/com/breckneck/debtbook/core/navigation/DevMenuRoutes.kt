package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.subscription.PlusStatus

internal fun Destination.devMenuRow(): (@Composable () -> Unit)? = null

internal fun NavGraphBuilder.devMenuDestination(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) = Unit

@Composable
internal fun PlusPreview(close: () -> Unit) = Unit

@Composable
internal fun PlusDemoControls(status: PlusStatus, enabled: Boolean, refresh: () -> Unit) = Unit

@Composable
internal fun PlusDemoNotice() = Unit
