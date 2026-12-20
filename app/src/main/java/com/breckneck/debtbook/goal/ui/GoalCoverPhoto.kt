package com.breckneck.debtbook.goal.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.breckneck.debtbook.R

internal val goalListCardContentPadding = 16.dp
internal val goalCoverHeight = 150.dp
internal val goalCoverCornerRadius = 16.dp

@Composable
internal fun GoalCoverPhoto(
    model: Any,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = goalCoverCornerRadius,
) {
    AsyncImage(
        model = model,
        contentDescription = stringResource(R.string.goal_s_photo),
        modifier = modifier.fillMaxWidth().height(goalCoverHeight).clip(RoundedCornerShape(cornerRadius)),
        alignment = Alignment.Center,
        contentScale = ContentScale.Crop,
    )
}
