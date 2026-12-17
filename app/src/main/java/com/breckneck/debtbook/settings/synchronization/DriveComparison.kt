package com.breckneck.debtbook.settings.synchronization

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsRow
import com.breckneck.deptbook.domain.backup.BackupSection
import java.text.DateFormat
import java.util.Date

internal sealed interface DriveComparison {
    data object Reading : DriveComparison
    data object Missing : DriveComparison
    data object Unavailable : DriveComparison
    data object Unreadable : DriveComparison
    data class Checked(val created: Long?, val checked: Long, val differences: Set<BackupSection>) : DriveComparison
}

@Composable
internal fun CompareDriveRow(state: DriveComparison?, enabled: Boolean, begin: (() -> Unit) -> Unit) {
    val events = LocalPlanEvents.current
    val colors = bubbleColors()
    Box(Modifier.fillMaxWidth().planExposure(PlanAction.COMPARE_BACKUP, enabled)) {
        SettingsRow(
            title = stringResource(R.string.backup_compare),
            detail = stringResource(R.string.backup_compare_scope),
            enabled = enabled,
            onClick = planClick(PlanAction.COMPARE_BACKUP) { begin { events?.backupCompared() } },
        )
    }
    AnimatedContent(
        targetState = state,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        transitionSpec = {
            (fadeIn() + scaleIn(initialScale = .98f)) togetherWith (fadeOut() + scaleOut(targetScale = .98f))
        },
        label = "Drive comparison",
    ) { result ->
        when (result) {
            null -> Spacer(Modifier.fillMaxWidth())
            DriveComparison.Reading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            is DriveComparison.Checked -> ComparisonSummary(result)
            else -> Text(stringResource(when (result) {
                DriveComparison.Missing -> R.string.backup_comparison_missing
                DriveComparison.Unreadable -> R.string.backup_comparison_damaged
                else -> R.string.backup_comparison_failed
            }), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), color = colors.danger)
        }
    }
}

@Composable
private fun ComparisonSummary(result: DriveComparison.Checked) {
    val colors = bubbleColors()
    val same = result.differences.isEmpty()
    val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, regionalDateLocale())
    val created = result.created?.let { formatter.format(Date(it)) } ?: stringResource(R.string.backup_unknown_date)
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(if (same) R.string.backup_compared_same else R.string.backup_compared_different),
            fontWeight = FontWeight.SemiBold, color = if (same) colors.action else colors.ink)
        result.differences.forEach {
            Text(stringResource(when (it) {
                BackupSection.FINANCES -> R.string.backup_compared_finances
                BackupSection.DEBTS -> R.string.backup_compared_debts
                BackupSection.GOALS -> R.string.backup_compared_goals
                BackupSection.PLANS -> R.string.backup_compared_plans
            }))
        }
        Text(stringResource(R.string.backup_compared_at, created, formatter.format(Date(result.checked))),
            color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(if (same) R.string.backup_compared_same_hint else R.string.backup_compared_warning),
            style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}
