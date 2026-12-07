package com.breckneck.debtbook.core.onboarding

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.breckneck.deptbook.domain.backup.FirstEntryHistory
import dagger.hilt.android.qualifiers.ApplicationContext
import database.AppDataBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

internal enum class FirstEntrySection { FINANCES, DEBTS, GOALS }

internal data class FirstRunProgress(
    val installationChecked: Boolean = false,
    val introCompleted: Boolean = false,
    val history: FirstEntryHistory = FirstEntryHistory(),
) {
    fun atLaunch(existingInstallation: Boolean, existingEntries: FirstEntryHistory): FirstRunProgress {
        val confirmedHistory = history.merge(existingEntries)
        return copy(
            installationChecked = true,
            introCompleted = introCompleted || confirmedHistory.hasAny ||
                (!installationChecked && existingInstallation),
            history = confirmedHistory,
        )
    }

    fun afterEntries(entries: FirstEntryHistory) = copy(
        introCompleted = introCompleted || entries.hasAny,
        history = history.merge(entries),
    )
}

@Singleton
internal class FirstRunState @Inject constructor(@ApplicationContext private val context: Context) {
    private val preferences = context.getSharedPreferences("first_run", Context.MODE_PRIVATE)
    private val progress = MutableStateFlow(FirstRunProgress(
        installationChecked = preferences.getBoolean("installation_checked", false),
        introCompleted = preferences.getBoolean("intro_completed", false),
        history = FirstEntryHistory(
            finances = preferences.getBoolean("finances_used", false),
            debts = preferences.getBoolean("debts_used", false),
            goals = preferences.getBoolean("goals_used", false),
        ),
    ))
    private val bookLoaded = MutableStateFlow(false)
    private var sectionResetGeneration = 0

    fun couldShowChoice(existingInstallation: Boolean): Boolean {
        val current = progress.value
        return !current.introCompleted && (current.installationChecked || !existingInstallation)
    }

    suspend fun load(existingInstallation: Boolean): Boolean {
        val generation = synchronized(this) { sectionResetGeneration }
        val current = try {
            val database = AppDataBase(context)
            database.withTransaction {
                val dao = database.appDao()
                FirstEntryHistory(dao.hasFinanceEntries(), dao.hasDebtPeople(), dao.hasGoalEntries())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("FirstRunState", "Unable to check first-entry history", failure)
            synchronized(this) {
                if (generation == sectionResetGeneration) bookLoaded.value = true
            }
            return false
        }
        return synchronized(this) {
            if (generation == sectionResetGeneration) {
                update { atLaunch(existingInstallation, current) }
                bookLoaded.value = true
            }
            !progress.value.introCompleted
        }
    }

    @Composable
    fun showHint(section: FirstEntrySection): Boolean? {
        val loaded by bookLoaded.collectAsStateWithLifecycle()
        val current by progress.collectAsStateWithLifecycle()
        val used = when (section) {
            FirstEntrySection.FINANCES -> current.history.finances
            FirstEntrySection.DEBTS -> current.history.debts
            FirstEntrySection.GOALS -> current.history.goals
        }
        return if (used) false else true.takeIf { loaded }
    }

    @Synchronized
    fun claimAddTip(section: FirstEntrySection): Boolean {
        val shown = preferences.getStringSet(SHOWN_ADD_TIPS, emptySet()).orEmpty()
        if (section.name in shown) return false
        preferences.edit { putStringSet(SHOWN_ADD_TIPS, shown + section.name) }
        return true
    }

    fun skip() = update { copy(introCompleted = true) }

    fun recordCreated(section: FirstEntrySection) = mergeRestored(when (section) {
        FirstEntrySection.FINANCES -> FirstEntryHistory(finances = true)
        FirstEntrySection.DEBTS -> FirstEntryHistory(debts = true)
        FirstEntrySection.GOALS -> FirstEntryHistory(goals = true)
    })

    fun history(): FirstEntryHistory = progress.value.history

    fun mergeRestored(history: FirstEntryHistory) = update { afterEntries(history) }

    @Synchronized
    fun resetSectionHints() {
        sectionResetGeneration++
        update { copy(history = FirstEntryHistory()) }
        preferences.edit { remove(SHOWN_ADD_TIPS) }
        bookLoaded.value = true
    }

    @VisibleForTesting
    @Synchronized
    internal fun resetForTest() {
        sectionResetGeneration++
        preferences.edit { remove(SHOWN_ADD_TIPS) }
        update { FirstRunProgress(installationChecked = true) }
        bookLoaded.value = false
    }

    private companion object {
        const val SHOWN_ADD_TIPS = "shown_add_tips"
    }

    @Synchronized
    private fun update(change: FirstRunProgress.() -> FirstRunProgress) {
        val current = progress.value
        val next = current.change()
        if (next == current) return
        preferences.edit {
            putBoolean("installation_checked", next.installationChecked)
            putBoolean("intro_completed", next.introCompleted)
            putBoolean("finances_used", next.history.finances)
            putBoolean("debts_used", next.history.debts)
            putBoolean("goals_used", next.history.goals)
        }
        progress.value = next
    }
}
