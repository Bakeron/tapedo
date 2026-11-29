package io.github.bakeron.tapedo.ui.home

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButtonDefaults
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.onClick
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.report.Problem
import io.github.bakeron.tapedo.core.rules.ListTitles
import io.github.bakeron.tapedo.core.settings.AppSettings
import io.github.bakeron.tapedo.core.settings.OnlineSpeech
import io.github.bakeron.tapedo.core.settings.RecordingEnd
import io.github.bakeron.tapedo.report.ReportMail
import io.github.bakeron.tapedo.ui.cards.kindNumbers
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.FoldValue
import io.github.bakeron.tapedo.ui.components.fadeSwap
import io.github.bakeron.tapedo.speech.rememberOnDeviceRecognition
import io.github.bakeron.tapedo.ui.theme.TapedoTheme

/**
 * @param debugTranscript debug builds only: text passed with `adb shell am start ... --es debug_transcript "..."`
 * goes straight to the review window - the emulator cannot recognise speech.
 */
@Composable
fun HomeRoute(viewModel: HomeViewModel, onOpenSettings: () -> Unit, debugTranscript: String? = null) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val recordBlocked = settings?.onlineSpeech == OnlineSpeech.NEVER && !rememberOnDeviceRecognition()
    val recording by viewModel.recording.collectAsStateWithLifecycle()
    // Not delegated: read only while the seismograph draws, so its 20 ticks a second do not recompose this screen.
    val trace = viewModel.trace.collectAsStateWithLifecycle()
    val stack by viewModel.stack.collectAsStateWithLifecycle()
    val editing by viewModel.editing.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val moved by viewModel.moved.collectAsStateWithLifecycle()
    val actionFailed by viewModel.actionFailed.collectAsStateWithLifecycle()
    val lockedNotes by viewModel.lockedNotes.collectAsStateWithLifecycle()
    val appending by viewModel.appending.collectAsStateWithLifecycle()
    val cardRefine by viewModel.cardRefine.collectAsStateWithLifecycle()
    val ownAudioRefused by viewModel.ownAudioRefused.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // No address in this build (e.g. built from GitHub without local.properties) - no report button.
    val report: ((Problem) -> Unit)? =
        if (ReportMail.available) { problem -> ReportMail.send(context, problem, settings?.speechLanguage.orEmpty()) } else null

    val listTitles = ListTitles(
        shopping = stringResource(R.string.default_shopping_title),
        checklist = stringResource(R.string.default_checklist_title),
    )
    SideEffect { viewModel.listTitles = listTitles }
    val stripMs = rememberStripMs()
    SideEffect { viewModel.stripMs = stripMs }
    // The first frame waits for the settings and the cards (author 21.11.2026: the start showed empty dividers and
    // "Goes to: Notes" for a moment, then jumped). The system's launch screen stays meanwhile; never longer than
    // START_HOLD_MS, so a slow disk cannot keep the app blank.
    val view = LocalView.current
    var holdGiveUp by remember { mutableStateOf(false) }
    val ready = holdGiveUp || (settings != null && stack !is StackState.Loading)
    DisposableEffect(ready) {
        if (ready) return@DisposableEffect onDispose { }
        val hold = android.view.ViewTreeObserver.OnPreDrawListener { false }
        view.viewTreeObserver.addOnPreDrawListener(hold)
        onDispose { view.viewTreeObserver.removeOnPreDrawListener(hold) }
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(START_HOLD_MS)
        holdGiveUp = true
    }
    // Screen off or another app: write what is open now - the phone may close Tapedo in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onBackground() }

    // The open divider is the kind of the next recording (kept in the settings); a recording started on "Done"
    // has no kind - the rules or the AI sort it into cards of any kind (author 26.11.2026).
    var onDone by rememberSaveable { mutableStateOf(false) }
    val kind = settings?.noteTypeChoice ?: NoteType.NOTE
    val tab = if (onDone) StackTab.DONE else StackTab.of(kind)
    SideEffect { viewModel.recordAuto = onDone }

    var debugUsed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(debugTranscript, settings != null) {
        // Wait for settings, so the chosen type and AI provider apply; use the text once.
        if (debugTranscript != null && settings != null && !debugUsed) {
            debugUsed = true
            // "auto:" in front: as if recorded on the "Done" divider - the only way to the window after recording
            // for one card, which the emulator cannot record.
            val auto = debugTranscript.startsWith("auto:")
            if (auto) onDone = true
            viewModel.onTranscript(debugTranscript.removePrefix("auto:"), auto = auto)
        }
    }

    // The card view, the window after recording and the box fade into one another (author 11.11.2026:
    // nothing in the app may just blink). The screen fading out keeps what it showed until it is gone.
    val screen = when {
        editing != null -> HomeShown.CARD
        recording is RecordingState.Structuring || recording is RecordingState.Review -> HomeShown.REVIEW
        else -> HomeShown.BOX
    }
    val last = remember { arrayOfNulls<Any>(2) } // [0] the open card, [1] review state
    editing?.let { last[0] = it }
    if (screen == HomeShown.REVIEW) last[1] = recording
    val stillNow = TapedoTheme.reduceMotion
    // Remembered: this screen recomposes on every letter typed into an open card.
    val numbers = remember(stack) { (stack as? StackState.Loaded)?.notes?.let(::kindNumbers) }

    // First steps: on the first start (and when asked for again in Settings), over the card box only.
    // Closed at once on screen; the setting is written behind - its change also clears "closed" for next time.
    val tourSpots = remember { TourSpots() }
    var tourStep by rememberSaveable { mutableIntStateOf(0) }
    // The search and the place in the box outlive opening a card and recording - both swap the box out.
    var stackQuery by rememberSaveable { mutableStateOf("") }
    // The search line shows only after the magnifier (author 21.11.2026) - the box keeps its room otherwise.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // Each divider keeps its own place in the box - also across a screen turn.
    val stackScrolls = rememberSaveable(saver = StackScrollsSaver) { stackListStates() }
    // Each screen keeps its saved state while another is shown: back from a card, the review window does not type
    // and drop its cards again, and the "Undo" strip's time line goes on where it was.
    val screens = rememberSaveableStateHolder()
    val inReview = recording is RecordingState.Structuring || recording is RecordingState.Review
    LaunchedEffect(inReview) { if (!inReview) screens.removeState(HomeShown.REVIEW.name) }
    LaunchedEffect(editing?.note?.id) { if (editing == null) screens.removeState(HomeShown.CARD.name) }
    var tourClosed by rememberSaveable(settings?.firstStepsSeen) { mutableStateOf(false) }
    val touring = settings?.firstStepsSeen == false && !tourClosed &&
        screen == HomeShown.BOX && recording !is RecordingState.Active
    val finishTour = {
        tourClosed = true
        tourStep = 0
        viewModel.finishFirstSteps()
    }

    Box(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalTourSpots provides tourSpots) {
    AnimatedContent(
        targetState = screen,
        // Under the tips the screen is out of a screen reader's reach - only the slip is read.
        // Nor can the keyboard focus wander there.
        modifier = if (touring) {
            Modifier
                .clearAndSetSemantics { }
                .focusProperties { onEnter = { cancelFocusChange() } }
                .focusGroup()
        } else {
            Modifier
        },
        transitionSpec = { fadeSwap(stillNow) },
        label = "home screens",
    ) { target ->
    val edit = editing ?: last[0] as Editing?
    val reviewState = if (screen == HomeShown.REVIEW) recording else last[1] as RecordingState? ?: recording
    // Only the screen being faded in answers "Back" - the one fading out would swallow a quick second press.
    CompositionLocalProvider(LocalBackActive provides (target == screen)) {
    screens.SaveableStateProvider(target.name) {
    when {
        target == HomeShown.CARD && edit != null -> CardScreen(
            note = edit.note,
            number = numbers?.get(edit.note.id),
            // Words being added belong to this card; the review window put aside meanwhile is not shown here.
            recording = if (recording is RecordingState.Review) RecordingState.Idle else recording,
            trace = { trace.value },
            appending = appending,
            actionFailed = actionFailed,
            askOnline = settings?.onlineSpeech == OnlineSpeech.ASK,
            recordBlocked = recordBlocked,
            onOpenSettings = onOpenSettings,
            onChange = viewModel::changeEditing,
            onBack = viewModel::finishEditing,
            onDelete = viewModel::deleteEditing,
            onStartAppend = { viewModel.startRecording(appendTo = edit.note.id) },
            onStopAppend = viewModel::stopRecording,
            onMicDenied = viewModel::micDenied,
            onOnlineOnce = { viewModel.startRecording(allowOnlineOnce = true, appendTo = edit.note.id) },
            onOnlineAlways = { viewModel.allowOnlineAlways(appendTo = edit.note.id) },
            onDismissError = viewModel::dismissError,
            onDismissActionFailed = viewModel::dismissActionFailed,
            onReport = report,
            refine = cardRefine,
            onRefine = viewModel::refineCard,
            onAcceptRefine = viewModel::acceptCardRefine,
            onKeepRefine = viewModel::keepCard,
            onRefineOtherKinds = viewModel::setRefineOtherKinds,
        )

        target == HomeShown.REVIEW -> ReviewPanel(
            state = reviewState,
            onSave = viewModel::saveReview,
            onDiscard = viewModel::discardReview,
            onEdit = viewModel::editDraft,
            onRemove = viewModel::removeCard,
            onRecordMore = { viewModel.recordMore() },
            onRecordMoreDenied = viewModel::recordMoreDenied,
            onRefine = viewModel::refine,
            onAcceptRefined = viewModel::acceptRefined,
            onKeepCards = viewModel::keepCards,
        )

        else -> HomeScreen(
            tab = tab,
            recording = recording,
            trace = { trace.value },
            stack = stack,
            onSelectTab = { t ->
                onDone = t == StackTab.DONE
                t.type?.let(viewModel::chooseType)
            },
            kind = kind,
            auto = onDone,
            onStartRecording = { viewModel.startRecording() },
            onStopRecording = viewModel::stopRecording,
            onMicDenied = viewModel::micDenied,
            onOpenSettings = onOpenSettings,
            askOnline = settings?.onlineSpeech == OnlineSpeech.ASK,
            recordBlocked = recordBlocked,
            onOnlineOnce = { viewModel.startRecording(allowOnlineOnce = true) },
            onOnlineAlways = viewModel::allowOnlineAlways,
            onDismissError = viewModel::dismissError,
            onOpenCard = viewModel::openCard,
            onToggleDone = viewModel::toggleDone,
            onDeleteCard = viewModel::delete,
            onRetryStack = viewModel::retryStack,
            deleted = deleted,
            onUndoDelete = viewModel::undoDelete,
            onDismissDeleted = viewModel::dismissDeleted,
            moved = moved,
            onShowMoved = { t ->
                onDone = t == StackTab.DONE
                t.type?.let(viewModel::chooseType)
                viewModel.dismissMoved()
            },
            onDismissMoved = viewModel::dismissMoved,
            stripMs = stripMs,
            actionFailed = actionFailed,
            onDismissActionFailed = viewModel::dismissActionFailed,
            lockedNotes = lockedNotes,
            onDismissLockedNotes = viewModel::dismissLockedNotes,
            ownAudioRefused = ownAudioRefused,
            onDismissOwnAudioRefused = viewModel::dismissOwnAudioRefused,
            onReport = report,
            pauseSeconds = settings?.pauseSeconds ?: AppSettings().pauseSeconds,
            query = stackQuery,
            onQueryChange = { stackQuery = it },
            listStates = stackScrolls,
            searchOpen = searchOpen,
            onToggleSearch = {
                // Closing also forgets the words - a hidden filter would hide cards with no sign why.
                if (searchOpen) stackQuery = ""
                searchOpen = !searchOpen
            },
        )
    }
    }
    }
    }
    }
    // The shade and the slip fade in and out as one - closed, the last slip stays while it goes.
    val tourShown = remember { intArrayOf(0) }
    if (touring) tourShown[0] = tourStep
    AnimatedVisibility(
        visible = touring,
        enter = if (stillNow) EnterTransition.None else fadeIn(tween(SWAP_MS)),
        exit = if (stillNow) ExitTransition.None else fadeOut(tween(SWAP_MS)),
    ) {
        FirstStepsOverlay(
            step = tourShown[0],
            spots = tourSpots,
            // Keys pressed while the closed tips fade away do nothing.
            onNext = { if (touring) { if (tourStep == FirstStep.entries.lastIndex) finishTour() else tourStep++ } },
            onBack = { if (touring) { if (tourStep == 0) finishTour() else tourStep-- } },
            onSkip = { if (touring) finishTour() },
            endsOnStop = settings?.recordingEnd == RecordingEnd.STOP_BUTTON,
        )
    }
    }
}

private enum class HomeShown { BOX, REVIEW, CARD }

/** False in a home screen that is fading out - its "Back" handlers stand down. */
internal val LocalBackActive = compositionLocalOf { true }

private const val START_HOLD_MS = 1500L
private const val KEYS_MS = 160

/**
 * Home: the card box (or the live recording) in the middle - its open divider is where the next recording
 * goes; the record key where the thumb is - at the bottom in portrait, in a column on the right in landscape,
 * so the middle never shrinks to nothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    tab: StackTab,
    recording: RecordingState,
    /** The seismograph line - read while drawing only. */
    trace: () -> Trace = { Trace() },
    stack: StackState,
    onSelectTab: (StackTab) -> Unit,
    /** The kind the next recording becomes. */
    kind: NoteType,
    /** "Done" is open: the next recording has no kind of its own ("Goes to: by itself"). */
    auto: Boolean = false,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onMicDenied: () -> Unit,
    onOpenSettings: () -> Unit,
    /** No offline language pack and the setting is "ask" - offer online recognition. */
    askOnline: Boolean = false,
    /** "Online: never" on a phone with no recognition of its own - no record key, a note instead (author 26.11.2026). */
    recordBlocked: Boolean = false,
    onOnlineOnce: () -> Unit = {},
    onOnlineAlways: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onOpenCard: (Note) -> Unit = {},
    onToggleDone: (Note) -> Unit = {},
    onDeleteCard: (Note) -> Unit = {},
    onRetryStack: () -> Unit = {},
    deleted: Note? = null,
    onUndoDelete: () -> Unit = {},
    onDismissDeleted: () -> Unit = {},
    moved: Moved? = null,
    onShowMoved: (StackTab) -> Unit = {},
    onDismissMoved: () -> Unit = {},
    /** How long the bottom strip stays, for its time line. */
    stripMs: Long = UNDO_MS,
    actionFailed: Boolean = false,
    onDismissActionFailed: () -> Unit = {},
    lockedNotes: Boolean = false,
    onDismissLockedNotes: () -> Unit = {},
    /** The recognizer's error number when it refused Tapedo's own recording - null: nothing to tell. */
    ownAudioRefused: Int? = null,
    onDismissOwnAudioRefused: () -> Unit = {},
    /** Opens the user's mail app with an error report for the app's author; null = no report button. */
    onReport: ((Problem) -> Unit)? = null,
    /** Seconds of silence that start a new list item (Settings); 0 = never. */
    pauseSeconds: Int = 2,
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    listStates: Map<StackTab, LazyListState> = remember { stackListStates() },
    searchOpen: Boolean = false,
    onToggleSearch: () -> Unit = {},
) {
    val context = LocalContext.current
    val isRecording = recording is RecordingState.Active

    // The screen must not dim or lock mid-sentence.
    val view = LocalView.current
    DisposableEffect(isRecording) {
        view.keepScreenOn = isRecording
        onDispose { view.keepScreenOn = false }
    }

    // "Back" never closes the app mid-recording (author 11.11.2026): during "3, 2, 1" it cancels (nothing is
    // recorded yet), afterwards it works like "Stop" - the card is made from what was said.
    val backActive = LocalBackActive.current
    BackHandler(enabled = backActive && isRecording, onBack = onStopRecording)
    // An error note on the box is the last thing that happened - "Back" closes it before leaving the app.
    BackHandler(enabled = backActive && recording is RecordingState.Failed, onBack = onDismissError)

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onStartRecording() else onMicDenied()
    }
    val onRecordKey = {
        when {
            isRecording -> onStopRecording()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> onStartRecording()
            else -> askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val middle = @Composable { modifier: Modifier ->
        // The box, the countdown and the live recording fade into one another - nothing just blinks in.
        val mode = when {
            recording is RecordingState.Active && recording.countdown > 0 -> Middle.COUNTDOWN
            recording is RecordingState.Active -> Middle.LISTENING
            else -> Middle.STACK
        }
        // The last digit stays on the dial while it fades out.
        val lastDigit = remember { intArrayOf(3) }
        (recording as? RecordingState.Active)?.countdown?.takeIf { it > 0 }?.let { lastDigit[0] = it }
        val stillNow = TapedoTheme.reduceMotion
        AnimatedContent(
            targetState = mode,
            modifier = modifier,
            transitionSpec = { fadeSwap(stillNow) },
            label = "home middle",
        ) { shownMode ->
          Box(Modifier.fillMaxSize()) {
            if (shownMode == Middle.COUNTDOWN) {
                // Nothing else in the middle - the digit stays in one place, the eye has nothing else to read.
                CountdownDial(lastDigit[0], onCancel = onStopRecording, modifier = Modifier.align(Alignment.Center))
            } else if (shownMode == Middle.LISTENING) {
                (recording as? RecordingState.Active)?.let {
                    ListeningPanel(it, trace, Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp))
                }
            } else {
                CardStack(
                    stack = stack,
                    tab = tab,
                    onSelectTab = onSelectTab,
                    onOpen = onOpenCard,
                    onToggleDone = onToggleDone,
                    onRetry = onRetryStack,
                    modifier = Modifier.fillMaxSize(),
                    onDelete = onDeleteCard,
                    query = query,
                    onQueryChange = onQueryChange,
                    listStates = listStates,
                    searchOpen = searchOpen,
                    onCloseSearch = onToggleSearch,
                    top = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FoldValue(recording as? RecordingState.Failed) { failed ->
                                ErrorNote(
                                    failed.error, askOnline, onOnlineOnce, onOnlineAlways, onDismissError,
                                    code = failed.code, onReport = onReport,
                                )
                            }
                            FoldValue(ownAudioRefused) { OwnAudioRefusedNote(it, onReport, onDismissOwnAudioRefused) }
                            Fold(lockedNotes) { LockedNotesNote(onDismissLockedNotes) }
                            Fold(actionFailed) { ActionFailedNote(onDismissActionFailed) }
                        }
                    },
                )
                BottomStrip(
                    deleted = deleted,
                    moved = moved,
                    tab = tab,
                    durationMs = stripMs,
                    onUndo = onUndoDelete,
                    onDismissDeleted = onDismissDeleted,
                    onShowMoved = onShowMoved,
                    onDismissMoved = onDismissMoved,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
          }
        }
    }
    val controls = @Composable { _: ColumnScope ->
        val stillKeys = TapedoTheme.reduceMotion
        AnimatedContent(
            targetState = recordBlocked && !isRecording,
            transitionSpec = { fadeSwap(stillKeys) },
            label = "record key or why not",
        ) { blocked ->
            if (blocked) NoOfflineSpeech(onOpenSettings) else RecordControls(recording, kind.takeUnless { auto }, pauseSeconds, onRecordKey)
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val landscape = maxWidth > maxHeight
        val controlsWidth = maxWidth * 0.42f
        // While typing in the search line the record controls step aside, so the found cards have room.
        val typing = WindowInsets.isImeVisible
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Nameplate(stringResource(R.string.app_name))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Open: the magnifier sits in a pressed-in socket, like a latched recorder key.
                    val socket by animateFloatAsState(
                        targetValue = if (searchOpen) 1f else 0f,
                        animationSpec = if (TapedoTheme.reduceMotion) snap() else tween(SWAP_MS),
                        label = "search key",
                    )
                    val edge = TapedoTheme.colors.controlEdge
                    val sunk = TapedoTheme.colors.cardEdge
                    // Greyed out while recording - faded, not switched (the button's own disabled colour jumps).
                    val keyInk by animateFloatAsState(
                        targetValue = if (isRecording) 0.38f else 1f,
                        animationSpec = if (TapedoTheme.reduceMotion) snap() else tween(SWAP_MS),
                        label = "search key ink",
                    )
                    IconButton(
                        onClick = onToggleSearch,
                        enabled = !isRecording,
                        colors = IconButtonDefaults.iconButtonColors(disabledContentColor = LocalContentColor.current),
                        modifier = Modifier.graphicsLayer { alpha = keyInk }.drawBehind {
                            if (socket > 0f) {
                                drawCircle(sunk.copy(alpha = socket), radius = 19.dp.toPx())
                                drawCircle(edge.copy(alpha = socket), radius = 19.dp.toPx(), style = Stroke(1.dp.toPx()))
                            }
                        },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            contentDescription = stringResource(if (searchOpen) R.string.search_close else R.string.search_open),
                        )
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.tourSpot(TourSpot.SETTINGS)) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.home_open_settings))
                    }
                }
            }
            // The keyboard pushes the record controls aside and gives them back with a quick slide, not a jump.
            val still = TapedoTheme.reduceMotion
            if (landscape) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    middle(Modifier.weight(1f).fillMaxHeight())
                    AnimatedVisibility(
                        visible = !typing,
                        enter = if (still) EnterTransition.None else expandHorizontally(tween(KEYS_MS)) + fadeIn(tween(KEYS_MS)),
                        exit = if (still) ExitTransition.None else shrinkHorizontally(tween(KEYS_MS)) + fadeOut(tween(KEYS_MS)),
                    ) {
                        Column(
                            Modifier.width(controlsWidth).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                        ) { controls(this) }
                    }
                }
            } else {
                middle(Modifier.weight(1f).fillMaxWidth())
                AnimatedVisibility(
                    visible = !typing,
                    enter = if (still) EnterTransition.None else expandVertically(tween(KEYS_MS)) + fadeIn(tween(KEYS_MS)),
                    exit = if (still) ExitTransition.None else shrinkVertically(tween(KEYS_MS)) + fadeOut(tween(KEYS_MS)),
                ) {
                    Column { controls(this) }
                }
            }
        }
    }
}

private enum class Middle { STACK, COUNTDOWN, LISTENING }

internal const val SWAP_MS = 220
