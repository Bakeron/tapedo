package io.github.bakeron.tapedo.ui.settings

import io.github.bakeron.tapedo.ui.components.Swap
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.ai.AiProblem
import io.github.bakeron.tapedo.core.ai.UsdRate
import io.github.bakeron.tapedo.core.ai.lowFunds
import io.github.bakeron.tapedo.core.ai.Problem
import io.github.bakeron.tapedo.core.ai.UsedUp
import io.github.bakeron.tapedo.core.settings.AiMode
import io.github.bakeron.tapedo.core.settings.AiProvider
import io.github.bakeron.tapedo.core.settings.AppSettings
import io.github.bakeron.tapedo.ui.cards.RuledText
import io.github.bakeron.tapedo.ui.components.CounterSlider
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.FoldLabel
import io.github.bakeron.tapedo.ui.components.FoldValue
import io.github.bakeron.tapedo.ui.components.SlideSelector
import io.github.bakeron.tapedo.ui.components.ToggleLever
import io.github.bakeron.tapedo.ui.theme.TapedoTheme

/** What the AI part of Settings can do - wired to [SettingsViewModel] by the route. */
class AiActions(
    val toggle: (AiProvider, Boolean) -> Unit = { _, _ -> },
    val editKey: (AiProvider, String) -> Unit = { _, _ -> },
    val showKey: (AiProvider, Boolean) -> Unit = { _, _ -> },
    val saveKey: (AiProvider) -> Unit = {},
    val deleteKey: (AiProvider) -> Unit = {},
    val keyNoteSeen: (AiProvider) -> Unit = {},
    val setModel: (AiProvider, String) -> Unit = { _, _ -> },
    val check: (AiProvider) -> Unit = {},
    val fetchModels: (AiProvider) -> Unit = {},
    val setDailyLimit: (Int) -> Unit = {},
    /** Claude's top-up in US cents; null clears it. */
    val setTopUp: (Int?) -> Unit = {},
    val setMode: (AiMode) -> Unit = {},
    /** Claude's daily spending limit in US cents; null = no limit. */
    val setDayLimit: (Int?) -> Unit = {},
)

private class ProviderTexts(
    @StringRes val what: Int,
    @StringRes val privacy: Int,
    @StringRes val hint: Int,
    val steps: List<Int>,
)

private fun textsOf(p: AiProvider) = when (p) {
    AiProvider.GROQ -> ProviderTexts(
        R.string.ai_groq_what, R.string.ai_groq_privacy, R.string.ai_p_groq_hint,
        listOf(R.string.ai_how_groq_1, R.string.ai_how_groq_2, R.string.ai_how_groq_3),
    )
    AiProvider.ANTHROPIC -> ProviderTexts(
        R.string.ai_anthropic_what, R.string.ai_anthropic_privacy, R.string.ai_p_anthropic_hint,
        listOf(R.string.ai_how_anthropic_1, R.string.ai_how_anthropic_2, R.string.ai_how_anthropic_3),
    )
    AiProvider.OPENAI -> ProviderTexts(
        R.string.ai_openai_what, R.string.ai_openai_privacy, R.string.ai_p_openai_hint,
        listOf(R.string.ai_how_openai_1, R.string.ai_how_openai_2, R.string.ai_how_openai_3),
    )
    AiProvider.GEMINI -> ProviderTexts(
        R.string.ai_gemini_what, R.string.ai_gemini_privacy, R.string.ai_p_gemini_hint,
        listOf(R.string.ai_how_gemini_1, R.string.ai_how_gemini_2, R.string.ai_how_gemini_3),
    )
}

@Composable
fun providerName(p: AiProvider): String = stringResource(
    when (p) {
        AiProvider.GROQ -> R.string.ai_p_groq
        AiProvider.ANTHROPIC -> R.string.ai_p_anthropic
        AiProvider.OPENAI -> R.string.ai_p_openai
        AiProvider.GEMINI -> R.string.ai_p_gemini
    },
)

/** What happened and what to do - in words, never the technical text. */
@Composable
fun problemText(p: Problem): String = stringResource(
    when (p) {
        Problem.KEY -> R.string.ai_problem_key
        Problem.API_OFF -> R.string.ai_problem_api_off
        Problem.NO_FREE_TIER -> R.string.ai_problem_no_free_tier
        Problem.VERIFY -> R.string.ai_problem_verify
        Problem.DENIED -> R.string.ai_problem_denied
        Problem.MODEL -> R.string.ai_problem_model
        Problem.LIMIT -> R.string.ai_problem_limit
        Problem.BUSY -> R.string.ai_problem_busy
        Problem.CAP -> R.string.ai_problem_cap
        Problem.BUDGET -> R.string.ai_problem_budget
        Problem.NO_KEY -> R.string.ai_problem_no_key
        Problem.KEY_UNREADABLE -> R.string.ai_problem_key_unreadable
        Problem.OFFLINE -> R.string.ai_problem_offline
        Problem.ANSWER -> R.string.ai_problem_answer
        Problem.OTHER -> R.string.ai_problem_other
    },
)

/**
 * "Google Gemini (gemini-3.5-flash-lite): this Google project has no free plan…", and the provider's own
 * words folded under "Provider's answer" (for when the plain words are not enough).
 */
@Composable
fun ProblemView(problem: AiProblem, modifier: Modifier = Modifier) {
    var open by rememberSaveable(problem) { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The "busy" text speaks of free models shared by many people - Claude is paid, so it gets its own.
        val text = if (problem.problem == Problem.BUSY && problem.provider == AiProvider.ANTHROPIC) {
            stringResource(R.string.ai_problem_busy_claude)
        } else {
            problemText(problem.problem)
        }
        Warning(stringResource(R.string.ai_problem_line, providerName(problem.provider), problem.model, text))
        if (problem.providerMessage.isNotBlank()) {
            Unfold(stringResource(R.string.ai_provider_answer), open, Modifier.padding(start = 26.dp)) { open = !open }
            Fold(open) {
                Text(
                    problem.providerMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 26.dp),
                )
            }
        }
    }
}

/** A warning: a red "!" stamp plus the words, so it is never told by colour alone. */
@Composable
internal fun Warning(text: String, modifier: Modifier = Modifier) {
    val record = TapedoTheme.colors.record
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .padding(top = 1.dp)
                .sizeIn(minWidth = 18.dp, minHeight = 18.dp)
                .border(1.5.dp, record, CircleShape)
                // The text beside says it all - a screen reader should not read out "exclamation mark".
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text("!", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = record)
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

/** An underlined fold / unfold line with a triangle - like a tab on a card divider. */
@Composable
internal fun Unfold(label: String, open: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FoldLabel(
        label,
        open,
        MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { onClick() }
            .padding(vertical = 12.dp),
    )
}

/**
 * Settings - AI, as in the job-offers board (author 15.11.2026): first "Which AI" - free or paid Claude, never
 * both. Free: every free provider on its own index card (on / off, key, model, check), asked in turn, with the
 * daily limit of calls. Claude: its card and the daily spending limit in $, Claude asked only on a tap.
 */
@Composable
fun ColumnScope.AiSection(settings: AppSettings, ai: Map<AiProvider, ProviderState>, actions: AiActions, usdRate: UsdRate? = null) {
    val scheme = MaterialTheme.colorScheme
    val rule = TapedoTheme.colors.rule
    val paid = settings.aiMode == AiMode.CLAUDE
    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RuledText(stringResource(R.string.ai_intro), MaterialTheme.typography.bodySmall, scheme.onSurface, rule)
    }
    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ai_mode), style = MaterialTheme.typography.titleMedium)
        SlideSelector(
            options = AiMode.entries,
            selected = settings.aiMode,
            label = { stringResource(if (it == AiMode.FREE) R.string.ai_mode_free else R.string.ai_mode_claude) },
            onSelect = actions.setMode,
        )
        for (m in AiMode.entries) {
            val (name, hint) = if (m == AiMode.FREE) R.string.ai_mode_free to R.string.ai_mode_free_hint else R.string.ai_mode_claude to R.string.ai_mode_claude_hint
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(stringResource(name)) }
                    append(" - ")
                    append(stringResource(hint))
                },
                style = MaterialTheme.typography.bodySmall,
                color = animateColorAsState(
                    if (m == settings.aiMode) scheme.onSurface else scheme.onSurfaceVariant,
                    if (TapedoTheme.reduceMotion) snap() else tween(200),
                    label = "mode ink",
                ).value,
            )
        }
        Swap(paid, Modifier.padding(top = 4.dp)) { shownPaid ->
            RuledText(
                stringResource(if (shownPaid) R.string.ai_claude_only_click else R.string.ai_queue),
                MaterialTheme.typography.bodySmall,
                scheme.onSurfaceVariant,
                rule,
            )
        }
    }
    // Free cards and the Claude card fade one into the other when the mode changes.
    Swap(paid) { shownPaid ->
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (shownPaid) {
            // Paid Claude is on as long as it is chosen above; "off" goes back to the free ones.
            ProviderCard(AiProvider.ANTHROPIC, true, settings, ai.getValue(AiProvider.ANTHROPIC), actions, usdRate) { on ->
                if (!on) actions.setMode(AiMode.FREE)
            }
        } else {
            for (p in AiProvider.FREE) {
                ProviderCard(p, p in settings.aiProviders, settings, ai.getValue(p), actions, usdRate) { actions.toggle(p, it) }
            }
        }
    }
    }

    Column(Modifier.padding(top = 16.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Calls per day - free providers only; Claude counts money and waits for a tap.
        Swap(paid) { shownPaid ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shownPaid) {
                    ClaudeDay(settings, ai.getValue(AiProvider.ANTHROPIC).spent, usdRate, actions)
                } else {
                    Text(stringResource(R.string.ai_limit), style = MaterialTheme.typography.titleMedium)
                    CounterSlider(
                        options = AppSettings.AI_DAILY_LIMITS,
                        selected = settings.aiDailyLimit,
                        label = { "$it" },
                        onSelect = actions.setDailyLimit,
                    )
                    RuledText(stringResource(R.string.ai_limit_hint), MaterialTheme.typography.bodySmall, scheme.onSurfaceVariant, rule)
                }
            }
        }

        val enabled = settings.autoProviders
        val usedUp = enabled.filter { ai.getValue(it).usedUp != null }
        val usedUpText = if (usedUp.isNotEmpty()) {
            val list = usedUp.map { p ->
                providerName(p) + " (" + stringResource(
                    if (ai.getValue(p).usedUp == UsedUp.APP) R.string.ai_limit_app else R.string.ai_limit_provider,
                ) + ")"
            }.joinToString(", ")
            // Groq is the only free provider (OpenRouter removed 21.11.2026), so a used-up limit means the rules.
            stringResource(R.string.ai_limit_now, list) + " " + stringResource(R.string.ai_limit_all)
        } else {
            null
        }
        FoldValue(usedUpText) { Warning(it) }
        RuledText(stringResource(R.string.ai_privacy), MaterialTheme.typography.bodySmall, scheme.onSurfaceVariant, rule)
    }
}

@Composable
private fun ProviderCard(
    p: AiProvider,
    on: Boolean,
    settings: AppSettings,
    st: ProviderState,
    actions: AiActions,
    usdRate: UsdRate?,
    onToggle: (Boolean) -> Unit,
) {
    val colors = TapedoTheme.colors
    val scheme = MaterialTheme.colorScheme
    val texts = textsOf(p)
    val name = providerName(p)
    var open by rememberSaveable(p) { mutableStateOf(false) }
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(scheme.background, shape)
            // A card that is on gets an inked edge - the lever and its words say it too.
            .border(
                animateDpAsState(if (on) 1.5.dp else 1.dp, if (TapedoTheme.reduceMotion) snap() else tween(200), label = "card edge").value,
                animateColorAsState(if (on) colors.controlEdge else colors.cardEdge, if (TapedoTheme.reduceMotion) snap() else tween(200), label = "card edge ink").value,
                shape,
            )
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { open = !open }
                    .semantics { stateDescription = "" },
                verticalArrangement = Arrangement.Center,
            ) {
                Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                FoldLabel(stringResource(if (open) R.string.ai_fold else R.string.ai_unfold), open, MaterialTheme.typography.labelLarge)
            }
            ToggleLever(
                checked = on,
                onChange = onToggle,
                stateLabel = stringResource(if (on) R.string.ai_on else R.string.ai_off),
                modifier = Modifier.semantics { contentDescription = name },
                allLabels = listOf(stringResource(R.string.ai_on), stringResource(R.string.ai_off)),
            )
        }
        Text(
            buildAnnotatedString {
                if (p.free) {
                    append(stringResource(R.string.ai_free))
                } else {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(stringResource(R.string.ai_paid)) }
                }
                append(" - ")
                append(stringResource(texts.hint))
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        val low = if (p == AiProvider.ANTHROPIC) lowFunds(settings.claudeTopUpUsd, st.spent?.sinceTopUp) else null
        val warning = if (!on) null else when {
            st.keySuffix == null -> stringResource(R.string.ai_no_key)
            // Claude counts money, not calls - the limit of calls is for the free providers only.
            st.usedUp == UsedUp.APP && p.free -> stringResource(R.string.ai_used_up_app, settings.aiDailyLimit)
            st.usedUp == UsedUp.PROVIDER -> stringResource(R.string.ai_used_up_provider, name)
            low != null -> lowFundsText(low)
            else -> null
        }
        FoldValue(warning) { Warning(it) }
        Fold(open) {
            ProviderBody(p, texts, settings, st, actions, usdRate)
        }
    }
}

@Composable
private fun ProviderBody(p: AiProvider, texts: ProviderTexts, settings: AppSettings, st: ProviderState, actions: AiActions, usdRate: UsdRate?) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Block(stringResource(R.string.ai_what_title), stringResource(texts.what))
        Block(stringResource(R.string.ai_privacy_title), stringResource(texts.privacy))
        KeySteps(p, texts.steps, noKey = st.keySuffix == null)
        KeyField(p, st, actions)
        ModelField(p, settings, actions)
        if (p.free) ModelPicker(p, settings.modelFor(p), st, actions)
        ConnectionCheck(p, st, actions)
        Text(
            if (p.free) {
                stringResource(R.string.ai_usage, st.callsToday, settings.aiDailyLimit, st.callsMonth)
            } else {
                stringResource(R.string.ai_usage_claude, st.callsToday, st.callsMonth)
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        if (p == AiProvider.ANTHROPIC) TopUp(settings, st.spent, usdRate, actions)
    }
}

@Composable
private fun Block(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
