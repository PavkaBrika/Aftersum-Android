package com.breckneck.debtbook.core

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.debtbook.settings.rating.AppRatingState
import com.breckneck.deptbook.domain.usecase.Settings.GetAppTheme
import com.breckneck.deptbook.domain.usecase.Settings.GetPINCodeEnabled
import com.breckneck.deptbook.domain.usecase.Settings.GetPinLockDelay
import com.breckneck.deptbook.domain.usecase.Settings.SetIsFingerprintAuthEnabled
import com.breckneck.deptbook.domain.usecase.Settings.SetPINCodeEnabled
import com.breckneck.deptbook.domain.usecase.Settings.GetAdsDisabled
import com.breckneck.deptbook.domain.usecase.Settings.SetAdsDisabled
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    private val getAppTheme: GetAppTheme,
    private val setPINCodeEnabled: SetPINCodeEnabled,
    private val getPINCodeEnabled: GetPINCodeEnabled,
    private val setIsFingerprintAuthEnabled: SetIsFingerprintAuthEnabled,
    private val getAdsDisabled: GetAdsDisabled,
    private val setAdsDisabled: SetAdsDisabled,
    private val getPinLockDelay: GetPinLockDelay
    ) : ViewModel() {

    private val TAG = "MainActivityViewModel"

    internal var appRating by mutableStateOf<AppRatingState?>(null)
        private set
    internal val automaticRatingDue = ratingPrompt.due
    internal fun isRatingPromptPending() = appRating != null || ratingPrompt.isDue()
    private val _appTheme = MutableLiveData<String>()
    val appTheme: LiveData<String>
        get() = _appTheme
    private val _isPINCodeEnabled = MutableLiveData<Boolean>(false)
    val isPINCodeEnabled: LiveData<Boolean>
        get() = _isPINCodeEnabled
    private val _adsDisabled = MutableLiveData<Boolean>(false)
    val adsDisabled: LiveData<Boolean>
        get() = _adsDisabled

    init {
        Log.e(TAG, "Main Activity View Model Started")
        getAppTheme()
        loadAdsDisabled()
    }

    override fun onCleared() {
        super.onCleared()
        Log.e(TAG, "Main Activity View Model cleared")
    }

    internal fun showAppRating(fromSettings: Boolean) {
        if (appRating != null || (!fromSettings && !ratingPrompt.isDue())) return
        appRating = AppRatingState(fromSettings)
    }

    internal fun selectAppRating(rating: Int) {
        appRating = appRating?.copy(rating = rating)
    }

    internal fun confirmAppRating() = ratingPrompt.recordRating()

    internal fun showAppReview() {
        appRating = appRating?.copy(writingReview = true)
    }

    internal fun returnToAppRating() {
        appRating = appRating?.copy(writingReview = false)
    }

    internal fun updateAppReview(text: String) {
        appRating = appRating?.copy(reviewText = text)
    }

    internal fun closeAppRating() {
        val rating = appRating ?: return
        if (!rating.fromSettings) ratingPrompt.dismissAutomaticPrompt()
        appRating = null
    }

    internal fun recordNavigationAction() = interstitialActions.recordAction()

    fun getAppTheme() {
        _appTheme.value = getAppTheme.execute()
    }

    fun setIsPINCodeEnabled(enabled: Boolean) {
        _isPINCodeEnabled.value = enabled
        setPINCodeEnabled.execute(_isPINCodeEnabled.value!!)
    }

    fun pinLockDelayMillis(): Long = getPinLockDelay.execute().millis

    fun getIsPINCodeEnabled() {
        _isPINCodeEnabled.value = getPINCodeEnabled.execute()
    }

    fun setIsFingerprintEnabled(isEnabled: Boolean) {
        setIsFingerprintAuthEnabled.execute(isEnabled = isEnabled)
    }

    private fun loadAdsDisabled() {
        _adsDisabled.value = getAdsDisabled.execute()
    }

    fun toggleAdsDisabled() {
        val newValue = !(_adsDisabled.value ?: false)
        _adsDisabled.value = newValue
        setAdsDisabled.execute(isDisabled = newValue)
    }
}
