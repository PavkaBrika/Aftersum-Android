package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.PlusPlan
import com.breckneck.debtbook.core.subscription.PlusStatus
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.plus.Benefits
import com.breckneck.debtbook.settings.plus.Offers
import com.breckneck.debtbook.settings.plus.PlusPanel
import com.breckneck.debtbook.settings.plus.copyIds

// A read-only catalog. No account, payment model, network request or checkout callback.
private val sample = PlusStatus(
    now = 0, validUntil = 0, state = "available", plan = null, lastInvoice = null,
    renewing = false, renewalPlan = null, renewalPrice = null, pending = null,
    prices = mapOf(PlusPlan.MONTH to 9900, PlusPlan.YEAR to 79000),
    recurringAllowed = true, problem = null, blocked = false, transfer = null,
)

@Composable
internal fun PlusPreview(close: () -> Unit) {
    val places = remember { PlusPlace.entries.filterNot { it == PlusPlace.OVERVIEW } }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val place = places[index]
    val colors = bubbleColors()
    val scroll = rememberScrollState()
    LaunchedEffect(place) { scroll.scrollTo(0) }
    key(place) {
        PlanTracking(PlanScreen.PLUS_PREVIEW, place) {
            PlusPanel(place, scroll, close) {
                val (title, detail) = place.copyIds
                Text(stringResource(title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(detail), color = colors.muted)
                Offers(sample, busy = false, buy = null)
                BubbleOutlinedButton(
                    planClick(PlanAction.NEXT_OFFER) { index = (index + 1) % places.size },
                    Modifier.fillMaxWidth().planExposure(PlanAction.NEXT_OFFER),
                ) {
                    Text(stringResource(R.string.dev_plus_next, index + 1, places.size))
                }
                Benefits()
            }
        }
    }
}
