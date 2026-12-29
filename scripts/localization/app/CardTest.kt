package com.breckneck.debtbook.debt

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.*
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.debt.details.LoanCard
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.io.File
import java.util.Locale
import org.junit.*

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(
    sdk = [33],
    application = android.app.Application::class,
    qualifiers = "w360dp-h920dp-xhdpi",
)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class CardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cards() {
        val base =
            androidx.test.core.app.ApplicationProvider.getApplicationContext<
                android.content.Context
            >()
        var tag by mutableStateOf("es-MX")
        var sign by mutableIntStateOf(1)
        fun cfg() =
            Configuration(base.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
                fontScale = 1.3f
            }
        lateinit var root: android.view.View
        compose.setContent {
            root = LocalView.current
            val config = cfg()
            val ctx = base.createConfigurationContext(config)
            CompositionLocalProvider(
                LocalContext provides ctx,
                LocalConfiguration provides config,
                LocalDensity provides Density(2f, 1.3f),
            ) {
                DebtBookTheme(false) {
                    Box(Modifier.width(320.dp).testTag("panel")) {
                        LoanCard(
                            DebtDomain(
                                1,
                                (100 * sign).toBigDecimal(),
                                1,
                                "Anna",
                                "2025-01-01",
                                recordedAsLoan = true,
                            ),
                            70.toBigDecimal(),
                            "RUB",
                            "2025-01-02",
                            true,
                            repay = {},
                            actions = {},
                            due = {},
                        )
                    }
                }
            }
        }
        for (loc in
            "es-MX pl-PL pt-BR pt-PT es-ES tr-TR kk-KZ uk-UA it-IT id-ID hi-IN vi-VN ru-RU de-DE fr-FR en-US"
                .split(" ")) {
            for (direction in listOf(1, -1)) {
                compose.runOnIdle {
                    tag = loc
                    sign = direction
                }
                compose.waitForIdle()
                val localized = base.createConfigurationContext(cfg())
                val names = GetFinanceCategoryNameInLocalLanguage()
                val category =
                    FinanceCategory(77, "Shopping", FinanceCategoryState.EXPENSE, "#FFFFFF", 0)
                Assert.assertEquals("Shopping", names.execute(category, localized))
                Assert.assertEquals(
                    localized.getString(R.string.preset_shopping),
                    names.execute(category.copy(preset = true), localized),
                )
                compose
                    .onNodeWithText(
                        localized.getString(
                            if (direction > 0) R.string.debt_remaining_to_receive
                            else R.string.debt_remaining_to_repay
                        )
                    )
                    .assertIsDisplayed()
                val bounds = compose.onNodeWithTag("panel").fetchSemanticsNode().boundsInRoot
                val bitmap =
                    compose.runOnIdle {
                        Bitmap.createBitmap(
                                bounds.width.toInt(),
                                bounds.height.toInt(),
                                Bitmap.Config.ARGB_8888,
                            )
                            .apply {
                                val canvas = Canvas(this)
                                canvas.drawColor(android.graphics.Color.WHITE)
                                canvas.translate(-bounds.left, -bounds.top)
                                root.draw(canvas)
                            }
                    }
                val dir = File(System.getProperty("waveOutput"), "cards").apply { mkdirs() }
                val role = if (direction > 0) "lent" else "borrowed"
                File(dir, "$tag-$role.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
            }
        }
    }
}
