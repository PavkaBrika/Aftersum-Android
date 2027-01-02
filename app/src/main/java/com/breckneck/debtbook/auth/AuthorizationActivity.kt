package com.breckneck.debtbook.auth

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import javax.inject.Inject
import com.breckneck.debtbook.core.enableBubbleEdgeToEdge
import com.breckneck.deptbook.domain.usecase.Settings.GetPinLockDelay
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.screen.AuthorizationScreen
import com.breckneck.debtbook.auth.util.BiometricPromptManager
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.finance.main.ExpenseShortcut
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.deptbook.domain.util.PINCodeAction.CHECK
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AuthorizationActivity : AppCompatActivity() {
    @Inject lateinit var getPinLockDelay: GetPinLockDelay
    private val vm by viewModels<AuthorizationViewModel>()
    val biometricPromptManager = BiometricPromptManager(this)
    private var completed = false
    private var trustedCaller = false
    private val recovery = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Result codes/extras alone never unlock the app.
        if (it.resultCode == RESULT_OK && AuthSession.isUnlocked) completeAuthentication()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Debtbook)
        super.onCreate(savedInstanceState)
        enableBubbleEdgeToEdge()
        trustedCaller = callingActivity?.packageName == packageName
        vm.setPINCodeAction(allowedPINAction(
            intent.getStringExtra("PINCodeState"),
            pinEnabled = vm.isPINCodeEnabled.value == true,
            trustedCaller = trustedCaller
        ))

        if (vm.pinCodeAction.value == CHECK && AuthSession.canAccess(
                pinEnabled = vm.isPINCodeEnabled.value == true,
                nowMillis = SystemClock.elapsedRealtime(),
                delayMillis = getPinLockDelay.execute().millis)) {
            if (!trustedCaller) {
                // Leave the launch window in place until Main draws its own content.
                window.decorView.viewTreeObserver.addOnPreDrawListener { false }
            }
            completeAuthentication()
            return
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        vm.loadStoredPIN(this)

        setContent {
            DebtBookTheme {
                AuthorizationScreen(
                    activity = this,
                    vm = vm,
                    biometricPromptManager = biometricPromptManager,
                    onAuthenticated = ::completeAuthentication,
                    onRecoverPin = { recovery.launch(Intent(this, PinRecoveryActivity::class.java)) },
                )
            }
        }
    }

    /** Called only after a verified PIN, allowed biometric success, or a disabled lock. */
    private fun completeAuthentication() {
        if (completed) return
        completed = true
        AuthSession.unlock()
        if (trustedCaller) {
            setResult(RESULT_OK, Intent().putExtra("PINCodeState", vm.pinCodeAction.value.name))
        } else {
            val paymentReturn = intent.action == Intent.ACTION_VIEW &&
                intent.dataString == "aftersum://payment-return"
            val expense = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && intent.action == ExpenseShortcut.ACTION
            val statement = if (intent.action == Intent.ACTION_SEND) runCatching {
                androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)
                    ?.takeIf { it.scheme == "content" && it.authority != null &&
                        packageManager.resolveContentProvider(it.authority!!, 0)?.packageName != packageName }
            }.getOrNull() else null
            // Launcher extras are untrusted. Forward only the requested destination.
            startActivity(Intent(this, MainActivity::class.java).apply {
                action = when {
                    statement != null -> {
                        data = statement
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        Intent.ACTION_SEND
                    }
                    expense -> ExpenseShortcut.ACTION
                    paymentReturn -> MainActivity.ACTION_OPEN_PAYMENT_RETURN
                    else -> MainActivity.ACTION_OPEN_FROM_LAUNCHER
                }
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (paymentReturn || expense) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
        finish()
    }

    override fun onStart() {
        super.onStart()
        if (!completed && vm.isFingerprintAuthEnabled.value && vm.pinCodeAction.value == CHECK) {
            biometricPromptManager.showBiometricPrompt(
                title = getString(R.string.login_in_the_debtbook),
                description = getString(R.string.scan_your_fingerprint),
                authenticators = BIOMETRIC_STRONG,
                negativeButtonText = getString(R.string.cancel)
            )
        }
    }
}
