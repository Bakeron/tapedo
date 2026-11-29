package io.github.bakeron.tapedo.ui.settings

import io.github.bakeron.tapedo.ui.components.SwapText
import io.github.bakeron.tapedo.ui.components.Swap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.ai.LowFunds
import io.github.bakeron.tapedo.core.ai.Spent
import io.github.bakeron.tapedo.core.ai.TopUpInput
import io.github.bakeron.tapedo.core.ai.USD_PLN
import io.github.bakeron.tapedo.core.ai.UsdRate
import io.github.bakeron.tapedo.core.ai.lowFunds
import io.github.bakeron.tapedo.core.settings.AppSettings
import io.github.bakeron.tapedo.ui.cards.RuledText
import io.github.bakeron.tapedo.ui.cards.appLocale
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.FoldValue
import io.github.bakeron.tapedo.ui.theme.TapedoTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay

// Claude's spending in the AI settings: today's cost, the top-up left, prices in złoty at NBP's rate.

/** "1,23 $" / "$1.23"; a few calls under a cent are not shown as zero. */
private fun usdText(usd: Double, locale: Locale): String {
    val small = usd > 0 && usd < 0.005
    val n = String.format(locale, "%.2f", if (small) 0.01 else usd.coerceAtLeast(0.0))
    // No-break space: "1,23" and "$" must not land on two lines.
    val text = if (locale.language == "pl") "$n $" else "$$n"
    return if (small) "< $text" else text
}

/** Dollars in złoty at NBP's rate, or the rough one - always shown as "about". */
private fun plnText(usd: Double, locale: Locale, rate: Double = USD_PLN) = String.format(locale, "%.2f", usd.coerceAtLeast(0.0) * rate)

/** "3,6512" - the rate as NBP gives it, without trailing zeros. */
private fun rateText(rate: Double, locale: Locale): String =
    java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 4 }.format(rate)

/**
 * The daily spending limit for paid AI (in $), by the tap that spends it - as in the job-offers board. Under it
 * what Claude cost today, in $ and about in złoty (NBP's rate of the day, or the rough one without a connection).
 */
@Composable
internal fun ClaudeDay(settings: AppSettings, spent: Spent?, usdRate: UsdRate?, actions: AiActions) {
    val scheme = MaterialTheme.colorScheme
    val rule = TapedoTheme.colors.rule
    val locale = appLocale()
    val cents = settings.claudeDayCents
    val saved = cents?.let { String.format(locale, "%.2f", it / 100.0) }.orEmpty()
    var draft by rememberSaveable(saved) { mutableStateOf(saved) }
    var wrong by rememberSaveable { mutableStateOf(false) }
    var justSaved by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val label = stringResource(R.string.ai_day_usd)
    fun save() {
        when (val v = TopUpInput.parse(draft)) {
            TopUpInput.Wrong -> wrong = true
            TopUpInput.Cleared -> {
                wrong = false
                if (cents != null) {
                    actions.setDayLimit(null)
                    justSaved = true
                }
            }
            is TopUpInput.Cents -> {
                wrong = false
                if (v.cents != cents) {
                    actions.setDayLimit(v.cents)
                    justSaved = true
                }
            }
        }
    }
    LaunchedEffect(justSaved) {
        if (justSaved) {
            delay(3_000)
            justSaved = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        LineField(
            value = draft,
            onValueChange = {
                draft = it.take(16)
                wrong = false
            },
            label = label,
            placeholder = String.format(locale, "%.2f", 1.0),
            secret = false,
            onDone = { focus.clearFocus() },
            onLeave = ::save,
            number = true,
        )
        FoldValue(if (wrong) stringResource(R.string.ai_topup_wrong) else null) { Warning(it) }
        Fold(justSaved) { SavedNote() }
        Swap(cents != null) { limited ->
            RuledText(
                stringResource(if (limited) R.string.ai_day_usd_hint else R.string.ai_day_usd_none),
                MaterialTheme.typography.bodySmall,
                scheme.onSurfaceVariant,
                rule,
            )
        }
        FoldValue(spent) { spent ->
            val pln = usdRate?.pln ?: USD_PLN
            val today = if (cents != null) {
                stringResource(R.string.ai_spent_today_of, usdText(spent.today, locale), usdText(cents / 100.0, locale), plnText(spent.today, locale, pln))
            } else {
                stringResource(R.string.ai_spent_today_no_limit, usdText(spent.today, locale), plnText(spent.today, locale, pln))
            }
            val rate = if (usdRate != null) {
                stringResource(R.string.ai_rate_nbp, nbpDay(usdRate.day, locale), rateText(usdRate.pln, locale))
            } else {
                stringResource(R.string.ai_rate_rough, rateText(USD_PLN, locale))
            }
            Text(
                "$today $rate",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** NBP's "2026-11-13" as a date in the app's language; as written when it does not read as one. */
private fun nbpDay(day: String, locale: Locale): String = try {
    LocalDate.parse(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
} catch (e: Exception) {
    day
}

private fun dayText(epochDay: Long, locale: Locale): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

@Composable
internal fun lowFundsText(low: LowFunds): String {
    val locale = appLocale()
    return stringResource(R.string.ai_low_funds, usdText(low.left, locale), usdText(low.topUp, locale))
}

/** After a recording: Claude answered, but less than 10% of the top-up is left. */
@Composable
fun LowFundsWarning(low: LowFunds, modifier: Modifier = Modifier) {
    Warning(lowFundsText(low) + " " + stringResource(R.string.ai_low_funds_where), modifier)
}

/**
 * The last top-up of the Claude account (in $, as Anthropic counts; about how much in złoty). Spending is
 * counted from the day it is typed in. Below: spent of it and what is left, today and this month.
 */
@Composable
internal fun TopUp(settings: AppSettings, spent: Spent?, usdRate: UsdRate?, actions: AiActions) {
    val scheme = MaterialTheme.colorScheme
    val locale = appLocale()
    val pln = usdRate?.pln ?: USD_PLN
    val cents = settings.claudeTopUpCents
    val saved = cents?.let { String.format(locale, "%.2f", it / 100.0) }.orEmpty()
    var draft by rememberSaveable(saved) { mutableStateOf(saved) }
    var wrong by rememberSaveable { mutableStateOf(false) }
    var justSaved by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val label = stringResource(R.string.ai_topup)
    fun save() {
        when (val v = TopUpInput.parse(draft)) {
            TopUpInput.Wrong -> wrong = true
            TopUpInput.Cleared -> {
                wrong = false
                if (cents != null) {
                    actions.setTopUp(null)
                    justSaved = true
                }
            }
            is TopUpInput.Cents -> {
                wrong = false
                if (v.cents != cents) {
                    actions.setTopUp(v.cents)
                    justSaved = true
                }
            }
        }
    }
    LaunchedEffect(justSaved) {
        if (justSaved) {
            delay(3_000)
            justSaved = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        LineField(
            value = draft,
            onValueChange = {
                draft = it.take(16)
                wrong = false
            },
            label = label,
            placeholder = String.format(locale, "%.2f", 5.0),
            secret = false,
            onDone = { focus.clearFocus() },
            onLeave = ::save,
            number = true,
        )
        FoldValue(if (wrong) stringResource(R.string.ai_topup_wrong) else null) { Warning(it) }
        Fold(justSaved) { SavedNote() }
        val usd = settings.claudeTopUpUsd
        val day = settings.claudeTopUpDay
        SwapText(
            if (usd != null && day != null) {
                stringResource(R.string.ai_topup_pln, plnText(usd, locale, pln), dayText(day, locale), rateText(pln, locale))
            } else {
                stringResource(R.string.ai_topup_hint)
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            contentAlignment = Alignment.CenterStart,
        )
        FoldValue(spent) { spent ->
            Column(
                Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val since = spent.sinceTopUp
                if (usd != null && day != null && since != null) {
                    val left = (usd - since).coerceAtLeast(0.0)
                    Text(
                        stringResource(
                            R.string.ai_spent,
                            dayText(day, locale), usdText(since, locale), usdText(usd, locale), usdText(left, locale), plnText(left, locale, pln),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FoldValue(lowFunds(usd, since)) { Warning(lowFundsText(it) + " " + stringResource(R.string.ai_low_funds_here)) }
                }
                Text(
                    stringResource(R.string.ai_spent_periods, usdText(spent.today, locale), usdText(spent.month, locale)),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(stringResource(R.string.ai_spent_hint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}
