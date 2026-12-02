package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController

internal fun Destination.devMenuRow(): (@Composable () -> Unit)? = null

internal fun NavGraphBuilder.devMenuDestination(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
) = Unit
