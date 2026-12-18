@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.truckie

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.OutlinedButton
import app.truckie.core.PaneSplit
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.truckie.core.ArrivalRules
import app.truckie.core.ArrivalState
import app.truckie.core.DistanceToGo
import app.truckie.core.NavApp
import app.truckie.core.OptimizeBy
import app.truckie.core.OptimizeFrom
import app.truckie.core.Stop
import app.truckie.core.StopType
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

internal val Navy = Color(0xFF1F4E79)
private val Amber = Color(0xFFF2A900)
private val NavBlue = Color(0xFF1565C0)
internal val DoneGreen = Color(0xFF2E7D32)

@Composable
fun TruckieTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Navy, onPrimary = Color.White, secondary = Amber, primaryContainer = Color(0xFFDCE8F5)),
        content = content,
    )
}

/** 1.17: the tabs, in swipe order. */
private val TABS = listOf("Run", "Work history")
// A long strip of pages that repeats the tabs, starting in the middle: swiping either way never runs out.
private const val TAB_LOOP_PAGES = 10_000
private const val TAB_LOOP_START = TAB_LOOP_PAGES / 2

@Composable
fun TruckieScreen(
    state: UiState,
    vm: MainViewModel,
    navigate: (Stop) -> Unit,
    allowOpenMaps: () -> Unit,
    /** Starts voice typing for several stops; true when the Pickup chip is on. */
    listen: (Boolean) -> Unit,
    /** v0.12.0: turns the in-app mic off. */
    stopListening: () -> Unit = {},
    /** 1.15b: share the to-do stops as a CSV, and pick a CSV to read back in. */
    shareCsv: () -> Unit = {},
    importCsv: () -> Unit = {},
    /** 1.17: Start/Continue on the shift pop-up (also opens the mic for adding stops). */
    startContinue: () -> Unit = vm::startContinue,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    // Folded next-stop card. Starts folded in a short window (split screen) the first time.
    val shortWindow = LocalConfiguration.current.screenHeightDp < 500
    var collapsed by rememberSaveable { mutableStateOf(prefs.headerCollapsed || shortWindow) }
    var sideBySide by remember { mutableStateOf(prefs.splitScreenAdjacent) }
    var showMap by rememberSaveable { mutableStateOf(false) }
    var showSplitGuide by remember { mutableStateOf(false) }
    // v0.13.0: "Open Maps by itself" is on by default, but Android makes the driver grant it, so ask once.
    var askOpenMaps by remember { mutableStateOf(state.autoComplete && !state.canOpenMaps && !prefs.openMapsAsked) }
    val listState = rememberLazyListState()
    // The title bar slides away as you scroll down the run and comes back as soon as you scroll up.
    val barScroll = TopAppBarDefaults.enterAlwaysScrollBehavior(
        canScroll = { listState.canScrollForward || listState.canScrollBackward },
    )
    // 1.17.4: the title bar (Map, Optimize, ⋮) must never stay hidden. Bring it back whenever the map
    // closes, and whenever the list is too short to scroll (then there's no scroll-up to reveal it).
    val listScrolls = listState.canScrollForward || listState.canScrollBackward
    LaunchedEffect(showMap, listScrolls) {
        if (!showMap || !listScrolls) {
            barScroll.state.heightOffset = 0f
            barScroll.state.contentOffset = 0f
        }
    }

    var confirmEndShift by remember { mutableStateOf(false) }
    val mapStats: (@Composable () -> Unit)? = if (state.shiftOn) {
        { ShiftStatsCompact(state.stops.open.size, state.driveMsToGo, state.driveMeasuredAt, state.clockMs) }
    } else null

    // 1.22: when the window has room for two phone columns (landscape, a square or wide split-screen
    // window, a tablet), the stops stay pinned on the left and the live map fills the right. A tablet
    // using the whole screen gives the map two thirds. Switches live as the window is resized.
    val config = LocalConfiguration.current
    val tabletFullScreen = config.smallestScreenWidthDp >= PaneSplit.TWO_PANE_DP && context.findActivity()?.isInMultiWindowMode != true
    val stopsWidthDp = PaneSplit.stopsWidthDp(config.screenWidthDp, tabletFullScreen)
    LaunchedEffect(stopsWidthDp != null) { if (stopsWidthDp != null) showMap = false }

    val stopsPane: @Composable (Modifier, Boolean) -> Unit = { paneModifier, mapBeside -> Scaffold(
        modifier = paneModifier.nestedScroll(barScroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("Truckie") },
                scrollBehavior = barScroll,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Navy, scrolledContainerColor = Navy,
                    titleContentColor = Color.White, actionIconContentColor = Color.White,
                ),
                actions = {
                    // v0.13.0: every stop on a map, pickups yellow, drop-offs blue. (1.22: not needed when the map is already beside the list.)
                    if (!mapBeside) TextButton(onClick = { showMap = true }) {
                        Text("Map", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    if (Features.OPTIMIZE) {
                        // Wider, two lines: shows which mode Optimize will use before you tap.
                        TextButton(
                            onClick = vm::optimize,
                            enabled = state.busy == null,
                            modifier = Modifier.widthIn(min = 132.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Optimize", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 18.sp)
                                Text(state.optimizeFrom.short, color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
                            }
                        }
                    }
                    Box {
                        TextButton(onClick = { menuOpen = true }) { Text("⋮", color = Color.White, fontSize = 22.sp) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            NavApp.entries.forEach { app ->
                                DropdownMenuItem(
                                    text = { Text((if (state.navApp == app) "● " else "○ ") + "Navigate with ${app.label}") },
                                    onClick = { vm.setNavApp(app); menuOpen = false },
                                )
                            }
                            HorizontalDivider()
                            // 1.18.2: where Optimize starts.
                            OptimizeFrom.entries.forEach { from ->
                                DropdownMenuItem(
                                    text = { Text((if (state.optimizeFrom == from) "● " else "○ ") + from.label) },
                                    onClick = { vm.setOptimizeFrom(from); menuOpen = false },
                                )
                            }
                            if (Features.OPTIMIZE_BY_DRIVE_TIME) {
                                HorizontalDivider()
                                OptimizeBy.entries.forEach { by ->
                                    DropdownMenuItem(
                                        text = { Text((if (state.optimizeBy == by) "● " else "○ ") + by.label) },
                                        onClick = { vm.setOptimizeBy(by); menuOpen = false },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text((if (sideBySide) "☑ " else "☐ ") + "Split screen: Maps in other half") },
                                onClick = { sideBySide = !sideBySide; prefs.splitScreenAdjacent = sideBySide; menuOpen = false },
                            )
                            // The Play build has no accessibility helper (Play policy), so no menu item for it.
                            if (sideBySide && !BuildConfig.PLAY_BUILD) {
                                // v0.11.0: lets Truckie start split screen itself when it is full screen.
                                DropdownMenuItem(
                                    text = { Text((if (SplitScreenHelper.isOn) "    ☑ " else "    ☐ ") + "Start split screen from full screen") },
                                    // v0.13.0: explain the steps first instead of dropping the driver in Settings.
                                    onClick = { menuOpen = false; showSplitGuide = true },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text((if (state.voiceCheckList) "☑ " else "☐ ") + "Voice: check list before adding") },
                                onClick = { vm.setVoiceCheckList(!state.voiceCheckList); menuOpen = false },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text((if (state.autoComplete) "☑ " else "☐ ") + "Auto-complete on arrival") },
                                onClick = { vm.setAutoComplete(!state.autoComplete); menuOpen = false },
                            )
                            if (state.autoComplete) {
                                DropdownMenuItem(
                                    text = { Text("    Arrival zone: ${state.arrivalRadiusM} m (tap to change)") },
                                    onClick = { vm.cycleArrivalRadius() },
                                )
                                DropdownMenuItem(
                                    text = { Text("    Stop timer: ${ArrivalRules.mmss(state.arrivalDwellSeconds)} (tap to change)") },
                                    onClick = { vm.cycleArrivalDwell() },
                                )
                                DropdownMenuItem(
                                    text = { Text((if (state.canOpenMaps) "    ☑ " else "    ☐ ") + "Open Maps by itself") },
                                    onClick = { allowOpenMaps(); menuOpen = false },
                                )
                            }
                            HorizontalDivider()
                            // 1.16: shift log and day summary.
                            DropdownMenuItem(text = { Text("Day summary") }, onClick = { menuOpen = false; vm.openSummary() })
                            DropdownMenuItem(
                                text = { Text(if (state.shiftOn) "End shift" else "Start/Continue shift") },
                                onClick = { menuOpen = false; if (state.shiftOn) confirmEndShift = true else vm.startContinue() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Undo optimize (order added)") }, onClick = { vm.undoOptimize(); menuOpen = false })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Share to-do stops (CSV)") }, onClick = { menuOpen = false; shareCsv() })
                            DropdownMenuItem(text = { Text("Import stops from CSV…") }, onClick = { menuOpen = false; importCsv() })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Android Auto: check setup") }, onClick = { vm.androidAutoStatus(); menuOpen = false })
                            DropdownMenuItem(text = { Text("Check for updates") }, onClick = { vm.checkForUpdates(); menuOpen = false })
                            DropdownMenuItem(text = { Text("Clear all stops…") }, onClick = { confirmClear = true; menuOpen = false })
                            DropdownMenuItem(text = { Text("Version ${BuildConfig.VERSION_NAME}") }, onClick = { menuOpen = false })
                        }
                    }
                },
            )
        },
    ) { pad ->
      // 1.17: tabs. Swipe left or right for the next one; it loops round, so there's no dead end.
      val pager = rememberPagerState(initialPage = TAB_LOOP_START) { TAB_LOOP_PAGES }
      val scope = rememberCoroutineScope()
      Column(Modifier.padding(pad).fillMaxSize()) {
        TabRow(selectedTabIndex = pager.currentPage % TABS.size, containerColor = Navy, contentColor = Color.White) {
            TABS.forEachIndexed { i, label ->
                Tab(
                    selected = pager.currentPage % TABS.size == i,
                    onClick = {
                        // The nearest page showing that tab, so a tap never spins the long way round.
                        val now = pager.currentPage
                        val target = now - now % TABS.size + i
                        scope.launch { pager.animateScrollToPage(target) }
                    },
                    text = { Text(label, fontWeight = FontWeight.SemiBold) },
                )
            }
        }
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { it }, beyondViewportPageCount = 0) { page ->
          if (page % TABS.size == 1) WorkHistoryTab()
          else Box(Modifier.fillMaxSize()) {
            // v0.7.0: the whole screen is one scrolling list (next-stop card, add row and every stop),
            // so it works at any window size, including split screen.
            val haptics = LocalHapticFeedback.current
            val reorderState = rememberReorderableLazyListState(listState) { from, to ->
                // Only open stops are drop targets; their keys are stop ids.
                val fromId = from.key as? Long ?: return@rememberReorderableLazyListState
                val toId = to.key as? Long ?: return@rememberReorderableLazyListState
                vm.dragTo(fromId, toId)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            val baseConfig = LocalViewConfiguration.current
            val holdConfig = remember(baseConfig) { HoldToDragConfiguration(baseConfig) }
            // 1.18.1: the badges in the bottom corner (GPS and the shift readout) grew taller in 1.18 and
            // sat over the last stops, so the end of the run couldn't be scrolled into view. The list now
            // leaves room for however tall the badges really are, plus a margin.
            val showBadges = state.arrivalRunning || state.shiftOn
            var badgesHeight by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            val bottomRoom = if (showBadges) with(density) { badgesHeight.toDp() } + 24.dp else 24.dp
            LazyColumn(
                // consumeWindowInsets: the Scaffold already made room for the nav bar, so the keyboard
                // padding mustn't count it twice.
                Modifier.fillMaxSize().consumeWindowInsets(pad).imePadding(),
                state = listState,
                contentPadding = PaddingValues(bottom = bottomRoom),
            ) {
                state.busy?.let { busy -> item(key = "busy") {
                    Column {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(busy, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
                    }
                } }
                item(key = "next-card") {
                    NextStopCard(
                        state,
                        collapsed = collapsed,
                        onToggle = { collapsed = !collapsed; prefs.headerCollapsed = collapsed },
                        onComplete = vm::completeNext,
                        navigate = navigate,
                    )
                }
                item(key = "arrival-line") { ArrivalLine(state) }
                state.note?.let { note ->
                    item(key = "note") { Text(note, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium) }
                }
                if (state.voiceListening) item(key = "listening") { ListeningCard(state.voicePartial, onStop = stopListening) }
                item(key = "add-row") { AddStopRow(enabled = state.busy == null, onAdd = vm::addStop, onListen = listen) }
                val open = state.stops.open
                item(key = "todo-header") {
                    RunHeader(open = open.size, done = state.stops.done.size, toGo = state.distanceToGo, canDrag = Features.DRAG_REORDER && open.size > 1)
                }
                // 1.21: the "Charge here" line from the range typed at Start/Continue.
                val charge = state.chargeLine
                if (charge != null && charge.afterIndex < 0 && open.isNotEmpty()) item(key = "charge-now") { ChargeHereLine(charge.kmLeft, now = true) }
                itemsIndexed(open, key = { _, stop -> stop.id }) { index, stop ->
                    ReorderableItem(reorderState, key = stop.id, enabled = Features.DRAG_REORDER) { isDragging ->
                        val lift by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "lift")
                        val scale by animateFloatAsState(if (isDragging) 1.03f else 1f, label = "scale")
                        Surface(
                            shadowElevation = lift,
                            color = if (isDragging) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                        ) {
                            CompositionLocalProvider(LocalViewConfiguration provides holdConfig) {
                                OpenStopRow(
                                    number = index + 1,
                                    stop = stop,
                                    vm = vm,
                                    navigate = navigate,
                                    dragModifier = Modifier.longPressDraggableHandle(
                                        enabled = Features.DRAG_REORDER,
                                        onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    ),
                                )
                            }
                        }
                    }
                    if (charge != null && charge.afterIndex == index && index < open.lastIndex) ChargeHereLine(charge.kmLeft, now = false)
                }
                val done = state.stops.done
                if (done.isNotEmpty()) {
                    item {
                        Text(
                            (if (showDone) "▾ " else "▸ ") + "Done (${done.size})",
                            Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(16.dp, 12.dp),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    if (showDone) items(done, key = { "done-${it.id}" }) { stop -> DoneStopRow(stop, onRestore = { vm.restore(stop.id) }) }
                }
            }
        // 1.18: today's km, drive time and stop time from the shift log, under the GPS badge (1.19: plus finish time).
        if (showBadges) Column(Modifier.align(Alignment.BottomStart).onSizeChanged { badgesHeight = it.height }.padding(12.dp)) {
            if (state.arrivalRunning) GpsBadge(state.arrival)
            if (state.shiftOn) ShiftStatsBadge(state.stops.open.size, state.driveMsToGo, state.driveMeasuredAt, state.clockMs, Modifier.padding(top = 6.dp))
        }
          }
        }
      }
    } }

    when {
        stopsWidthDp != null -> Row(Modifier.fillMaxSize()) {
            // Each side only pads for the system bars and cutouts on its own edge.
            stopsPane(
                Modifier.width(stopsWidthDp.dp).fillMaxHeight()
                    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.End)),
                true,
            )
            VerticalDivider(color = Navy)
            StopsMapPanel(
                state.stops.open,
                onClose = null,
                navigate = navigate,
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)),
                stats = mapStats,
            )
        }
        // 1.17.3: the map takes over Truckie's whole window (its half in split screen). Its own slim
        // top bar, with the ✕, stands in for the title bar and tabs, so the way out is always on show.
        showMap -> StopsMapPanel(
            state.stops.open,
            onClose = { showMap = false },
            navigate = { showMap = false; navigate(it) },
            modifier = Modifier.fillMaxSize(),
            stats = mapStats,
        )
        else -> stopsPane(Modifier, false)
    }

    if (showSplitGuide) SplitScreenGuide(onClose = { showSplitGuide = false })
    if (askOpenMaps) {
        AlertDialog(
            onDismissRequest = { askOpenMaps = false; prefs.openMapsAsked = true },
            title = { Text("Let Truckie open Maps by itself?") },
            text = {
                Text(
                    "When auto-complete ticks off a stop, Truckie can open Maps or Waze to the next one without you " +
                        "touching the phone. Android needs your OK for that once.\n\n" +
                        "Tap Allow, find Truckie in the list, turn on \"Allow display over other apps\", then press Back."
                )
            },
            confirmButton = { Button(onClick = { askOpenMaps = false; prefs.openMapsAsked = true; allowOpenMaps() }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { askOpenMaps = false; prefs.openMapsAsked = true }) { Text("Not now") } },
        )
    }
    // 1.16: drawn after the other launch pop-ups so it sits on top.
    if (state.shiftPrompt) ShiftPrompt(
        state.shiftOn, onStartContinue = startContinue, onEndShift = { confirmEndShift = true }, onSummary = vm::openSummary,
        onDismiss = vm::startContinue, onRange = vm::setRange,
    )
    if (state.showSummary) DaySummaryDialog(onClose = vm::closeSummary)
    if (state.askNavigateNext) state.stops.next?.let { next ->
        NavigateNextDialog(next, state.navApp, onYes = { vm.dismissNavigateNext(); navigate(next) }, onNo = vm::dismissNavigateNext)
    }
    if (state.choices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = vm::dismissChoices,
            title = { Text("Which one?") },
            text = {
                Column {
                    state.choices.forEach { p ->
                        Text(p.label, Modifier.fillMaxWidth().clickable { vm.addPlace(p, state.choiceType) }.padding(vertical = 12.dp))
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::dismissChoices) { Text("Cancel") } },
        )
    }
    state.voice?.let { items -> VoiceCheckDialog(items, vm, onMore = { listen(false) }) }
    state.update?.let { r ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("${r.name} is available") },
            text = {
                val notes = r.notes.ifBlank { "A newer version of Truckie is ready." }.take(600)
                // Until the shared signing key is set up, Android refuses to install over the old app.
                val signing = if (BuildConfig.SHARED_SIGNING_KEY) "" else
                    "\n\nIf Android says \"App not installed\", uninstall Truckie first, then install the downloaded update. (Your stops list is lost when you uninstall.)"
                Text(if (state.updateBusy) "Downloading…" else notes + signing)
            },
            confirmButton = { Button(onClick = vm::downloadAndInstall, enabled = !state.updateBusy) { Text("Update now") } },
            dismissButton = { TextButton(onClick = vm::dismissUpdate, enabled = !state.updateBusy) { Text("Later") } },
        )
    }
    state.csvImport?.let { read ->
        val lookUp = read.stops.count { it.location == null }
        AlertDialog(
            onDismissRequest = vm::cancelCsvImport,
            title = { Text("Import ${read.stops.size} stop${if (read.stops.size == 1) "" else "s"}?") },
            text = {
                Text(buildString {
                    append("Replace: the file becomes your to-do list (done stops stay under Done). Add: the file's stops go on the end.")
                    if (lookUp > 0) append("\n\n$lookUp ha${if (lookUp == 1) "s" else "ve"} no lat/lng, so Truckie will look ${if (lookUp == 1) "it" else "them"} up by address.")
                    if (read.skipped.isNotEmpty()) append("\n\nSkipping ${read.skipped.size} line${if (read.skipped.size == 1) "" else "s"}: ${read.skipped.take(3).joinToString("; ")}")
                })
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { vm.importCsv(replace = false) }) { Text("Add to end") }
                    TextButton(onClick = { vm.importCsv(replace = true) }) { Text("Replace") }
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelCsvImport) { Text("Cancel") } },
        )
    }
    // 1.22: End shift asks first, so a stray tap mid-day can be backed out of. The GPS log is kept either way.
    if (confirmEndShift) {
        AlertDialog(
            onDismissRequest = { confirmEndShift = false },
            title = { Text("End shift?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Clear all stops too? Your GPS log and Work history are kept either way.")
                    // Two smaller choices side by side, then one big blue way out underneath.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { confirmEndShift = false; vm.endShift(); vm.clearAll() },
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) { Text("Yes, clear", fontWeight = FontWeight.SemiBold, maxLines = 1) }
                        OutlinedButton(
                            onClick = { confirmEndShift = false; vm.endShift() },
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) { Text("No, keep", fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    }
                    Button(
                        onClick = { confirmEndShift = false },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(percent = 50),
                        colors = ButtonDefaults.buttonColors(containerColor = NavBlue, contentColor = Color.White),
                    ) { Text("✕  Cancel", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = {},
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all stops?") },
            text = { Text("Removes every stop, done or not. Use this to start a new day.") },
            confirmButton = { TextButton(onClick = { vm.clearAll(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NextStopCard(
    state: UiState,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onComplete: () -> Unit,
    navigate: (Stop) -> Unit,
) {
    val next = state.stops.next
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        if (next == null) {
            Column(Modifier.padding(12.dp)) {
                Text("No stops to do", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Type an address below. New stops go on the end of the list.", style = MaterialTheme.typography.bodyMedium)
            }
            return@Card
        }
        val left = state.stops.open.size
        val kind = if (next.type == StopType.PICKUP) "PICKUP" else "DELIVERY"
        if (collapsed) {
            // One slim row: tap the address to unfold; both buttons stay in reach.
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f).clickable(onClick = onToggle)) {
                    Text("NEXT · $kind · $left to go  ▾", style = MaterialTheme.typography.labelMedium, color = Navy, maxLines = 1)
                    Text(next.address, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PillButton("Navigate", NavBlue, Modifier.height(48.dp)) { navigate(next) }
                PillButton("Done ✓", DoneGreen, Modifier.height(48.dp), onClick = onComplete)
            }
            return@Card
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
                Text("NEXT · $kind · $left to go", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Navy)
                Text("▴ Fold", style = MaterialTheme.typography.labelMedium, color = Navy, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp))
            }
            Text(next.address, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            // Two pill buttons, colour-coded so they can't be mixed up at a glance:
            // blue Navigate on the left, green done on the right.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { navigate(next) },
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = RoundedCornerShape(percent = 50),
                    colors = ButtonDefaults.buttonColors(containerColor = NavBlue, contentColor = Color.White),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Navigate", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(state.navApp.label, fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = onComplete,
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = RoundedCornerShape(percent = 50),
                    colors = ButtonDefaults.buttonColors(containerColor = DoneGreen, contentColor = Color.White),
                ) {
                    Text(
                        DONE_LABEL,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PillButton(label: String, colour: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(percent = 50),
        colors = ButtonDefaults.buttonColors(containerColor = colour, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** v0.12.0: shows the mic is on and stays on; Stop turns it off. */
@Composable
private fun ListeningCard(partial: String, onStop: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("🎤 Listening… take your time", fontWeight = FontWeight.Bold)
                Text(
                    partial.ifBlank { "Say \"pick up …\" or \"delivery …\" before each address. Say \"done\" or \"stop\" to finish." },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onStop) { Text("Stop") }
        }
    }
}

@Composable
private fun AddStopRow(enabled: Boolean, onAdd: (String, StopType) -> Unit, onListen: (Boolean) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var pickup by rememberSaveable { mutableStateOf(false) }
    val submit = {
        if (text.isNotBlank()) {
            onAdd(text, if (pickup) StopType.PICKUP else StopType.DELIVERY)
            text = ""
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            singleLine = true,
            placeholder = { Text("Add stop: address or lat,lng") },
            // Pickup toggle sits inside the box so the add row is one line high.
            trailingIcon = {
                FilterChip(
                    selected = pickup,
                    onClick = { pickup = !pickup },
                    label = { Text("Pickup") },
                    modifier = Modifier.padding(end = 6.dp),
                )
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            enabled = enabled,
        )
        Spacer(Modifier.width(6.dp))
        // v0.9.0: empty box shows the mic (say several stops); typing swaps it for Add.
        if (text.isBlank()) {
            Button(
                onClick = { onListen(pickup) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 52.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text("🎤", fontSize = 22.sp) }
        } else {
            Button(onClick = submit, enabled = enabled) { Text("Add") }
        }
    }
}

/**
 * v0.9.0: the check list after saying several stops. Each row shows what Truckie found;
 * tap it for the next match, ✎ to retype, ✕ to drop it. "Add all" appends them in spoken order.
 */
@Composable
private fun VoiceCheckDialog(items: List<VoiceItem>, vm: MainViewModel, onMore: () -> Unit) {
    val looking = items.any { it.looking }
    val ready = items.count { it.place != null }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(if (looking) "Finding ${items.size} stops…" else "Add these ${items.size} stops?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (items.isEmpty()) Text("Nothing left. Tap 🎤 Add more, or Cancel.")
                items.forEachIndexed { i, item -> VoiceRow(i + 1, item, vm) }
            }
        },
        confirmButton = {
            Button(onClick = vm::voiceAddAll, enabled = !looking && ready > 0) { Text("Add all ($ready)") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = vm::voiceCancel) { Text("Cancel") }
                TextButton(onClick = onMore) { Text("🎤 Add more") }
            }
        },
    )
}

@Composable
private fun VoiceRow(number: Int, item: VoiceItem, vm: MainViewModel) {
    var editing by remember(item.id) { mutableStateOf(false) }
    var text by remember(item.id) { mutableStateOf(item.heard) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$number.", Modifier.width(28.dp), fontWeight = FontWeight.Bold)
            Column(
                Modifier.weight(1f).clickable(enabled = item.matches.size > 1) { vm.voiceNextMatch(item.id) },
            ) {
                val place = item.place
                when {
                    item.looking -> Text("Looking up…", style = MaterialTheme.typography.bodyMedium)
                    place != null -> Text(place.label, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    else -> Text(item.error ?: "Not found. Tap ✎ to fix it.", color = MaterialTheme.colorScheme.error)
                }
                val more = if (item.matches.size > 1) " · match ${item.pick + 1} of ${item.matches.size}, tap for next" else ""
                Text("Heard: \"${item.heard}\"$more", style = MaterialTheme.typography.bodySmall)
            }
            FilterChip(
                selected = item.type == StopType.PICKUP,
                onClick = { vm.voiceToggleType(item.id) },
                label = { Text("Pickup", fontSize = 12.sp) },
            )
            TextButton(onClick = { editing = !editing }, contentPadding = PaddingValues(4.dp)) { Text("✎") }
            TextButton(onClick = { vm.voiceRemove(item.id) }, contentPadding = PaddingValues(4.dp)) { Text("✕") }
        }
        if (editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.voiceRetype(item.id, text); editing = false }),
                )
                TextButton(onClick = { vm.voiceRetype(item.id, text); editing = false }) { Text("Find") }
            }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
    }
}

/** Same as the phone's settings, except a stop must be held for [Features.DRAG_HOLD_MILLIS] before it lifts. */
private class HoldToDragConfiguration(base: ViewConfiguration) : ViewConfiguration by base {
    override val longPressTimeoutMillis: Long = Features.DRAG_HOLD_MILLIS
}

/** "To do" heading with a progress bar: how far through the run you are, and how far is left to drive. */
@Composable
private fun RunHeader(open: Int, done: Int, toGo: String?, canDrag: Boolean) {
    val total = open + done
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 1.15.1b: estimated driving distance left leads the heading: "142 km to do (12)". Read-only.
            Text(
                DistanceToGo.heading(toGo, open),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (total > 0) Text("$done of $total done", style = MaterialTheme.typography.labelLarge, color = DoneGreen, maxLines = 1)
        }
        if (total > 0) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { done.toFloat() / total },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = DoneGreen,
            )
        }
        if (canDrag) Text("Tap a stop for options · hold to drag it", style = MaterialTheme.typography.bodySmall, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun OpenStopRow(number: Int, stop: Stop, vm: MainViewModel, navigate: (Stop) -> Unit, dragModifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        Row(
            Modifier.fillMaxWidth().then(dragModifier).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Numbered badge: navy for deliveries, amber for pickups, so pickups stand out down the list.
            val pickup = stop.type == StopType.PICKUP
            Box(
                Modifier.size(28.dp).background(if (pickup) Amber else Navy, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$number", color = if (pickup) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stop.address,
                    // 1.22: a notch smaller (was 17 sp) so more of the run fits on screen.
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (number == 1) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pickup) Text("PICKUP", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9A6B00), fontWeight = FontWeight.Bold)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Navigate here") }, onClick = { menu = false; navigate(stop) })
            // v0.13.0: paste the address into another app (work PDA notes, texts, a different map).
            DropdownMenuItem(text = { Text("Copy address") }, onClick = { menu = false; copyAddress(context, stop.address) })
            if (Features.MANUAL_REORDER) {
                DropdownMenuItem(text = { Text("Make next stop") }, onClick = { menu = false; vm.makeNext(stop.id) })
                DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; vm.move(stop.id, -1) })
                DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; vm.move(stop.id, +1) })
            }
            val other = if (stop.type == StopType.PICKUP) StopType.DELIVERY else StopType.PICKUP
            DropdownMenuItem(
                text = { Text(if (other == StopType.PICKUP) "Mark as pickup" else "Mark as delivery") },
                onClick = { menu = false; vm.setType(stop.id, other) },
            )
            DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; vm.remove(stop.id) })
        }
    }
    HorizontalDivider()
}

@Composable
private fun DoneStopRow(stop: Stop, onRestore: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("✓", color = DoneGreen, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
        Text(
            stop.address,
            Modifier.weight(1f).padding(vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = TextDecoration.LineThrough,
            color = Color.Gray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onRestore) { Text("Restore") }
    }
}

/** "Navigate to next stop?" with a 5-second countdown. No tap means Yes. */
@Composable
private fun NavigateNextDialog(next: Stop, app: NavApp, onYes: () -> Unit, onNo: () -> Unit) {
    var secondsLeft by remember(next.id) { mutableIntStateOf(5) }
    LaunchedEffect(next.id) {
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft--
        }
        onYes()
    }
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text("Navigate to next stop?") },
        text = { Text("${next.address}\n\nOpening ${app.label} in $secondsLeft…") },
        confirmButton = { Button(onClick = onYes) { Text("Yes ($secondsLeft)") } },
        dismissButton = { TextButton(onClick = onNo) { Text("No") } },
    )
}

/** One line under the next stop while auto-complete is on, so you can see what it's thinking. */
@Composable
private fun ArrivalLine(state: UiState) {
    if (!state.autoComplete || state.stops.next == null) return
    val a = state.arrival
    val text = if (!state.arrivalRunning) "Auto-complete: starts when you tap Navigate." else when (a) {
        is ArrivalState.Waiting -> "Auto-complete: stopped here, done in %d:%02d unless you move.".format(a.secondsLeft / 60, a.secondsLeft % 60)
        is ArrivalState.Heading -> "Auto-complete: watching (${if (a.metres < 1000) "${a.metres} m" else "%.1f km".format(a.metres / 1000.0)} away)."
        is ArrivalState.Arrived -> "Auto-complete: done."
        ArrivalState.Idle -> "Auto-complete: waiting for a good GPS fix…"
    }
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = DoneGreen)
}

/**
 * v0.5.3: lower-left GPS indicator for testing auto-complete. Yellow = outside the next stop's
 * arrival zone, green = inside it. While stopped in the zone it counts down the stop timer.
 */
@Composable
private fun GpsBadge(a: ArrivalState, modifier: Modifier = Modifier) {
    val inside = when (a) {
        is ArrivalState.Heading -> a.inside
        is ArrivalState.Waiting, is ArrivalState.Arrived -> true
        ArrivalState.Idle -> false
    }
    val tint = if (inside) GpsGreen else GpsYellow
    val label = when (a) {
        is ArrivalState.Waiting -> "%d:%02d".format(a.secondsLeft / 60, a.secondsLeft % 60)
        is ArrivalState.Arrived -> "Done"
        is ArrivalState.Heading -> if (a.inside) "In zone" else if (a.metres < 1000) "${a.metres} m" else "%.1f km".format(a.metres / 1000.0)
        ArrivalState.Idle -> "No fix"
    }
    Row(
        modifier.background(Color(0xCC1B1B1B), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // "My location" crosshair, not a pin: ring, centre dot and four ticks.
        Canvas(Modifier.size(22.dp)) {
            val c = center
            val r = size.minDimension * 0.30f
            val w = size.minDimension * 0.09f
            drawCircle(tint, radius = r, center = c, style = Stroke(width = w))
            drawCircle(tint, radius = r * 0.45f, center = c)
            val tick = size.minDimension * 0.5f
            drawLine(tint, Offset(c.x, c.y - r), Offset(c.x, c.y - tick), w)
            drawLine(tint, Offset(c.x, c.y + r), Offset(c.x, c.y + tick), w)
            drawLine(tint, Offset(c.x - r, c.y), Offset(c.x - tick, c.y), w)
            drawLine(tint, Offset(c.x + r, c.y), Offset(c.x + tick, c.y), w)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

private val GpsYellow = Color(0xFFFFC400)
private val GpsGreen = Color(0xFF4CDB5C)

/** v0.13.0: puts a stop's address on the clipboard and says so. */
private fun copyAddress(context: android.content.Context, address: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Stop address", address))
    android.widget.Toast.makeText(context, "Address copied", android.widget.Toast.LENGTH_SHORT).show()
}

/**
 * v0.13.0: step-by-step setup for "Start split screen from full screen" (the Truckie split screen
 * accessibility helper). Android 13+ greys out accessibility for apps installed from a downloaded APK
 * ("Restricted setting") until the driver allows it in App info, so that step comes first.
 */
@Composable
private fun SplitScreenGuide(onClose: () -> Unit) {
    val context = LocalContext.current
    val restricted = android.os.Build.VERSION.SDK_INT >= 33
    val on = SplitScreenHelper.isOn
    fun open(intent: android.content.Intent) = runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    val appInfo = {
        open(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")))
    }
    val accessibility = {
        // Straight to Truckie's own switch where the phone supports it, else the Accessibility list.
        val direct = restricted && open(
            android.content.Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(android.content.Intent.EXTRA_COMPONENT_NAME, android.content.ComponentName(context, SplitScreenHelper::class.java).flattenToString())
        )
        if (!direct) open(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (on) "Split screen helper is on" else "Start split screen from full screen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (on) {
                    Text("It's working. When Truckie is full screen and you tap Navigate, Truckie moves to one half and Maps opens in the other.\n\nTo turn it off, tap Accessibility below and switch off \"Truckie split screen\".")
                } else {
                    Text("This lets Truckie split the screen by itself when you tap Navigate, so Maps opens in the other half. Android wants you to switch it on yourself, once.\n")
                    if (restricted) {
                        Text("Step 1: allow it", fontWeight = FontWeight.Bold)
                        Text("Tap App info. Tap ⋮ in the top corner, then \"Allow restricted settings\" and confirm. No ⋮ or no such option? Skip to step 2.\n")
                        Text("Step 2: switch it on", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Switch it on", fontWeight = FontWeight.Bold)
                    }
                    Text("Tap Accessibility. Open \"Truckie split screen\" (it may be under \"Installed apps\" or \"Downloaded apps\"), turn it on and tap Allow. Then press Back to return here.\n")
                    Text("Greyed out, or it says \"Restricted setting\"? Do step 1 first.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onClose(); accessibility() }) { Text("Accessibility") }
        },
        dismissButton = {
            Row {
                if (restricted && !on) TextButton(onClick = { appInfo() }) { Text("App info") }
                TextButton(onClick = onClose) { Text("Close") }
            }
        },
    )
}

/** The Activity behind a Compose context (it may be wrapped, e.g. by a theme). */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}
