package com.breckneck.debtbook.goal.ui

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.BubbleActionItem
import com.breckneck.debtbook.core.ui.components.BubbleActionsMenu
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun GoalActionsMenu(
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    diameter: Dp,
    onArchive: (() -> Unit)? = null,
) {
    BubbleActionsMenu(stringResource(R.string.goal_actions), diameter) { dismiss ->
        BubbleActionItem(stringResource(R.string.goal_edit), Icons.Outlined.Edit, { dismiss(); onEdit() })
        if (onArchive != null) {
            BubbleActionItem(stringResource(R.string.goal_archive), Icons.Outlined.Archive,
                planClick(PlanAction.ARCHIVE) { dismiss(); onArchive() }, Modifier.planExposure(PlanAction.ARCHIVE))
        }
        BubbleActionItem(stringResource(R.string.goal_delete), Icons.Outlined.DeleteOutline,
            { dismiss(); onDelete() }, destructive = true)
    }
}

@Composable
internal fun GoalDeleteButton(goalName: String, onDelete: () -> Unit) {
    IconButton(onClick = onDelete, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
        Icon(
            Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.goal_delete_named, goalName),
            tint = bubbleColors().danger,
        )
    }
}
