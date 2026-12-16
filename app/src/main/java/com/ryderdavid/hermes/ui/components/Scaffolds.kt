package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How far the floating header reaches down the screen. Scrolling content adds it to
 * its own top content padding ([belowHeader]) so it starts below the header and then
 * scrolls underneath it. Zero outside a floating header.
 */
val LocalHeaderInset = compositionLocalOf { 0.dp }

/**
 * How far the shell's bottom chrome (tab bar, chat box or action button, plus the system
 * navigation area under it) reaches up the screen; lists add it to their bottom padding
 * ([belowHeader]) so their last item scrolls clear of it.
 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }

/** True when MainShell draws a bottom dock (phone layout), so a screen must not draw its own launcher. */
val LocalHasFloatingBottomBar = compositionLocalOf { false }

/** Registers a callback for the shell's New project button on the Projects tab. */
val LocalNewProjectAction = compositionLocalOf<(() -> Unit) -> Unit> { {} }

/**
 * Concave edge-dissolve alpha stops for [HeaderScrim]: a tight falloff so scrolling content
 * stays crisp right up to the header pill edge.
 */
fun headerScrimAlphaStops(solidDp: Float, fadeDp: Float, isDark: Boolean): List<Pair<Float, Float>> {
    val total = solidDp + fadeDp
    val stop = if (total > 0f) (solidDp / total).coerceIn(0f, 1f) else 0f
    val mid = (stop + 1f) * 0.5f
    val midAlpha = if (isDark) 0.22f else 0.38f
    return listOf(
        0f to 1f,
        stop to 1f,
        mid to midAlpha,
        1f to 0f,
    )
}

/**
 * Shared floating-chrome tokens for pills, composers, and scroll-to-bottom buttons.
 * In day mode, floating chrome sits lighter than recessed cards (`surfaceContainerLowest`)
 * with a crisp subtle shadow; in dark mode, `surfaceContainerHigh` + hairline border carries it.
 */
@Composable
fun floatingChromeColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() >= 0.5f) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

@Composable
fun floatingChromeShadow(): Dp = 2.dp

@Composable
fun floatingChromeBorder(): BorderStroke =
    BorderStroke(
        1.dp,
        MaterialTheme.colorScheme.outlineVariant.copy(
            alpha = if (MaterialTheme.colorScheme.surface.luminance() >= 0.5f) 0.55f else 0.4f,
        ),
    )

/** The gap between a list's last item and whatever sits over the bottom of the screen. */
val ListEndGap = 24.dp

/**
 * How far the frame's floating action button reaches up from the bottom chrome: its measured
 * height plus the 16dp it floats above the chrome; zero without a button.
 */
val LocalFabClearance = compositionLocalOf { 0.dp }

/**
 * The bottom padding that ends content clear of everything over the bottom of the screen: the
 * shell's dock or the system navigation area ([LocalBottomBarInset]), the action button
 * ([LocalFabClearance]) and one [ListEndGap]. Screens never pass guessed sizes for this.
 */
@Composable
fun bottomChromePadding(): Dp = LocalBottomBarInset.current + LocalFabClearance.current + ListEndGap

/**
 * These content paddings with the floating header's height added to the top and
 * [bottomChromePadding] to the bottom. Pass only item-specific extras.
 */
@Composable
fun PaddingValues.belowHeader(): PaddingValues {
    val dir = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(dir),
        top = calculateTopPadding() + LocalHeaderInset.current,
        end = calculateEndPadding(dir),
        bottom = calculateBottomPadding() + bottomChromePadding(),
    )
}

/** These content paddings with [bottomChromePadding] added to the bottom (content already below the header). */
@Composable
fun PaddingValues.aboveBottomChrome(): PaddingValues {
    val dir = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(dir),
        top = calculateTopPadding(),
        end = calculateEndPadding(dir),
        bottom = calculateBottomPadding() + bottomChromePadding(),
    )
}

/**
 * Bottom padding of [bottomChromePadding], for scrolling forms built with a Column that pads
 * itself for the keyboard (`imePadding()`): the part of the bottom chrome the open keyboard
 * already covers is not added again (the same rule as `keyboardOverlap`).
 */
@Suppress("ModifierFactoryExtensionFunction", "ComposableModifierFactory")
@Composable
fun Modifier.aboveBottomChrome(): Modifier {
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val chrome = (LocalBottomBarInset.current - ime).coerceAtLeast(0.dp)
    return padding(bottom = chrome + LocalFabClearance.current + ListEndGap)
}

/** The frame's action button, lifted above the bottom chrome; reports its height as [LocalFabClearance]. */
@Composable
private fun FrameFab(bottom: Dp, onClearance: (Dp) -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Box(Modifier.padding(bottom = bottom)) {
        Box(Modifier.onSizeChanged { onClearance(if (it.height > 0) with(density) { it.height.toDp() } + 16.dp else 0.dp) }) {
            content()
        }
    }
}

/** Top padding equal to the floating header, for content that does not scroll under it. */
@Suppress("ModifierFactoryExtensionFunction", "ComposableModifierFactory")
@Composable
fun Modifier.belowHeader(): Modifier = padding(top = LocalHeaderInset.current)

/** Row of floating pills: top gap under the status bar and pill height. */
private val HeaderTopGap = 8.dp
private val PillHeight = 52.dp
private val HeadlineGap = 12.dp
/** Scroll distance over which the big title folds into the lead pill. */
private val MorphRange = 84.dp

/** Height of the floating header's pills and round buttons. */
val HeaderPillHeight: Dp get() = PillHeight

/** Gap between the status bar and the floating header's pills. */
val HeaderPillTopGap: Dp get() = HeaderTopGap

/**
 * How far a folded floating header reaches down the screen, for content that scrolls under it
 * (the tabs' frame, Chat, the worker thread): the pill row below the status bar plus 8dp.
 */
fun floatingHeaderInset(statusTop: Dp): Dp = statusTop + HeaderTopGap + PillHeight + 8.dp

/**
 * Tracks how far the content under the header has scrolled, from the scroll it
 * actually consumed, so the big title can fold into the lead pill. Overscroll at the
 * top resyncs it to zero.
 */
@Stable
class HeaderScrollState(initialOffset: Float = 0f) {
    var offset by mutableFloatStateOf(initialOffset)
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            offset = if (available.y > 0f) 0f else (offset - consumed.y).coerceAtLeast(0f)
            return Offset.Zero
        }
    }

    companion object {
        val Saver: Saver<HeaderScrollState, Float> = Saver(
            save = { it.offset },
            restore = { HeaderScrollState(it) },
        )
    }
}

/**
 * Screen frame with a floating Material 3 Expressive header instead of a bar: the
 * navigation button and title share one pill at the leading edge, actions sit in a
 * second pill at the trailing edge, and content scrolls underneath both under a soft
 * fade. At the top of the content the title is a large headline; scrolling folds it
 * into the lead pill and scrolling back to the top unfolds it again. Content must add
 * [LocalHeaderInset] to its top content padding ([belowHeader]); the [PaddingValues]
 * passed to [content] carry no top padding. Form screens pass [collapsible] = false
 * for a header that is always folded, since the keyboard scrolls a focused field
 * into view. The header never leaves the screen.
 *
 * Content runs to the bottom of the window: the frame adds no system bottom inset to the
 * [PaddingValues] it passes, and lists end clear of the bottom chrome through [belowHeader]
 * ([bottomChromePadding]). The frame draws the one [BottomFade] unless the shell does. A screen
 * that places its own bar at the bottom edge and pads it for the system area itself (a reply
 * bar, an action row, a toolbar) passes [ownsBottomEdge]: the frame then draws no fade and
 * reports nothing over the content's bottom.
 */
@Composable
fun HermesScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
    collapsible: Boolean = true,
    ownsBottomEdge: Boolean = false,
    topLevel: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    if (topLevel) {
        TopLevelScaffold(title, modifier, subtitle, leading, actions, floatingActionButton, snackbarHostState, content)
        return
    }
    val header = rememberSaveable(saver = HeaderScrollState.Saver) { HeaderScrollState() }
    var previousTitle by rememberSaveable { mutableStateOf(title) }
    // A new title (another folder, another file) starts with its list at the top, without resetting on back-stack return.
    LaunchedEffect(title) {
        if (title != previousTitle) {
            previousTitle = title
            header.offset = 0f
        }
    }
    // Notifications take over the header's title pill (toast-in-title-pill), never the bottom.
    val toast = rememberHeaderToast(snackbarHostState)
    val chromeBottom = LocalBottomBarInset.current
    var fabClearance by remember { mutableStateOf(0.dp) }
    CompositionLocalProvider(LocalHeaderToastHost provides snackbarHostState) {
    Scaffold(
        modifier = modifier.nestedScroll(header.connection),
        floatingActionButton = { FrameFab(chromeBottom, { fabClearance = it }, floatingActionButton) },
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = contentWindowInsets,
    ) { padding ->
        val density = LocalDensity.current
        val dir = LocalLayoutDirection.current
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        var headlineHeight by remember { mutableStateOf(if (collapsible) 64.dp else 0.dp) }
        val rowBottom = statusTop + HeaderTopGap + PillHeight
        val inset = if (collapsible) rowBottom + HeadlineGap + headlineHeight else rowBottom + 8.dp
        val contentPadding = PaddingValues(
            start = padding.calculateStartPadding(dir),
            end = padding.calculateEndPadding(dir),
            bottom = padding.calculateBottomPadding(),
        )
        val rangePx = with(density) { MorphRange.toPx() }
        val rawFraction = if (collapsible) (header.offset / rangePx).coerceIn(0f, 1f) else 1f
        // Snap cleanly to collapsed or expanded when past the midpoint so the title never rests half-morphed.
        val snappedTarget = when {
            !collapsible -> 1f
            rawFraction >= 0.45f -> 1f
            rawFraction <= 0.08f -> 0f
            else -> rawFraction
        }
        val fraction by androidx.compose.animation.core.animateFloatAsState(
            targetValue = snappedTarget,
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 420f),
            label = "header-morph",
        )
        // Expand the pill ahead of the title so the pill is already full width when the title arrives.
        val pillReveal = if (collapsible) {
            val p = (fraction / 0.5f).coerceIn(0f, 1f)
            1f - (1f - p).pow(3)
        } else 1f
        val eased = 1f - (1f - fraction).pow(3)
        var origin by remember { mutableStateOf(Offset.Zero) }
        var target by remember { mutableStateOf<Rect?>(null) }

        Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
            CompositionLocalProvider(
                LocalHeaderInset provides inset,
                LocalBottomBarInset provides if (ownsBottomEdge) 0.dp else chromeBottom,
                LocalFabClearance provides fabClearance,
            ) { content(contentPadding) }
            if (!ownsBottomEdge && !LocalShellDrawsBottomFade.current) {
                BottomFade(
                    solid = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            HeaderScrim(statusTop) {
                val o = header.offset
                if (collapsible) ((o - 20.dp.toPx()) / 50.dp.toPx()).coerceIn(0f, 1f) else (o / 24.dp.toPx()).coerceIn(0f, 1f)
            }
            FloatingHeaderRow(
                navigationIcon = onBack?.let { back -> { TooltipIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", back) } },
                reveal = pillReveal,
                // Disjoint fade ranges: ghost fades out by 0.65, pill text fades in from 0.65..0.85 so they never double-render.
                textAlpha = if (collapsible) ((fraction - 0.65f) / 0.20f).coerceIn(0f, 1f) else 1f,
                lead = {
                    HeaderTitle(title, subtitle, onTitlePositioned = { c -> target = c.boundsInRoot().translate(-origin) })
                },
                actions = actions,
                modifier = Modifier.padding(top = statusTop),
                toast = toast,
            )
            if (collapsible) {
                val baseX = 20.dp
                val baseY = rowBottom + HeadlineGap
                val titleStyle = MaterialTheme.typography.headlineLarge
                val pillStyle = MaterialTheme.typography.titleSmall
                val scaleTo = pillStyle.fontSize.value / titleStyle.fontSize.value
                var ghostHeight by remember { mutableFloatStateOf(0f) }
                Column(
                    Modifier
                        .padding(start = baseX, end = 20.dp, top = baseY)
                        .onSizeChanged { headlineHeight = with(density) { it.height.toDp() } }
                        .padding(bottom = 4.dp),
                ) {
                    // The large title is drawn over the content and travels into the lead
                    // pill, shrinking as it goes, then hands over to the pill's own text.
                    Text(
                        title,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .onSizeChanged { ghostHeight = it.height.toFloat() }
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0f)
                                val t = target
                                if (t != null) {
                                    val s = 1f + (scaleTo - 1f) * eased
                                    scaleX = s
                                    scaleY = s
                                    translationX = (t.left - baseX.toPx()) * eased
                                    translationY = (t.top + (t.height - ghostHeight * scaleTo) / 2f - baseY.toPx()) * eased
                                }
                                alpha = 1f - ((fraction - 0.45f) / 0.20f).coerceIn(0f, 1f)
                            },
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp).graphicsLayer {
                                translationY = -header.offset
                                alpha = 1f - (header.offset / 36.dp.toPx()).coerceIn(0f, 1f)
                            },
                        )
                    }
                }
            }
        }
    }
    }
}

/**
 * Frame for the tabs (Home, Chats, Projects, Artifacts, More): floating header pills over a
 * [HeaderScrim], over content that scrolls under them. The bottom dock is drawn by the shell
 * over the same content; [LocalBottomBarInset] lifts the FAB above it and pads lists through
 * [belowHeader].
 */
@Composable
private fun TopLevelScaffold(
    title: String,
    modifier: Modifier,
    subtitle: String?,
    leading: (@Composable () -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
    floatingActionButton: @Composable () -> Unit,
    snackbarHostState: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val bottom = LocalBottomBarInset.current
    var fabClearance by remember { mutableStateOf(0.dp) }
    val toast = rememberHeaderToast(snackbarHostState)
    CompositionLocalProvider(LocalHeaderToastHost provides snackbarHostState) {
    Scaffold(
        modifier = modifier,
        floatingActionButton = { FrameFab(bottom, { fabClearance = it }, floatingActionButton) },
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
    ) { padding ->
        val dir = LocalLayoutDirection.current
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val contentPadding = PaddingValues(start = padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir))
        val headerInset = floatingHeaderInset(statusTop)
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalHeaderInset provides headerInset, LocalFabClearance provides fabClearance) { content(contentPadding) }
            HeaderScrim(statusTop) { 1f }
            FloatingHeaderRow(
                navigationIcon = leading,
                lead = { HeaderTitle(title, subtitle) },
                actions = actions,
                modifier = Modifier.padding(top = statusTop),
                toast = toast,
            )
        }
    }
    }
}

/** Tonal leading icon badge for top-level tab title pills (Chats, Projects, More). */
@Composable
fun TabHeaderIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.padding(start = 8.dp, end = 6.dp).height(32.dp).width(32.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.height(18.dp).width(18.dp))
        }
    }
}

/** Title (and optional subtitle) text as it sits inside the lead pill. */
@Composable
fun HeaderTitle(title: String, subtitle: String?, onTitlePositioned: (LayoutCoordinates) -> Unit = {}) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.onGloballyPositioned(onTitlePositioned),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The floating header's pills: navigation button and [lead] text joined in one pill at
 * the leading edge, [actions] in a second pill at the trailing edge. [reveal] (0..1)
 * opens the lead text out of the navigation button; with no navigation button the lead
 * pill appears with the text. A [toast] takes over the lead pill's slot (after the
 * navigation button, up to the trailing pill); one with an action covers the whole row.
 */
@Composable
fun FloatingHeaderRow(
    navigationIcon: (@Composable () -> Unit)?,
    lead: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    reveal: Float = 1f,
    textAlpha: Float = 1f,
    trailing: (@Composable () -> Unit)? = null,
    toast: HeaderToast? = null,
) {
    val showLead = navigationIcon != null || reveal > 0.01f
    val density = LocalDensity.current
    var navWidth by remember { mutableStateOf(0.dp) }
    var trailingWidth by remember { mutableStateOf(0.dp) }
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = HeaderTopGap)
            .height(PillHeight),
    ) {
    Row(
        Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (showLead) Arrangement.SpaceBetween else Arrangement.End,
    ) {
        if (showLead) {
            HeaderPill(
                Modifier
                    .weight(1f, fill = false)
                    .padding(end = 8.dp)
                    .graphicsLayer { if (navigationIcon == null) alpha = (reveal * 3f).coerceAtMost(1f) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (navigationIcon != null) {
                        Box(
                            Modifier
                                .padding(start = 1.dp)
                                .onSizeChanged { navWidth = with(density) { it.width.toDp() } + 1.dp }
                                .headerToastSide(toast, HeaderEdge.Start),
                        ) { navigationIcon() }
                    }
                    RevealWidth(reveal, Modifier.graphicsLayer { alpha = textAlpha }) {
                        Box(Modifier.padding(start = if (navigationIcon != null) 2.dp else 20.dp, end = 20.dp).headerToastTitle(toast)) { lead() }
                    }
                }
            }
        }
        Box(
            Modifier
                .onSizeChanged { trailingWidth = with(density) { it.width.toDp() } }
                .headerToastSide(toast, HeaderEdge.End),
        ) {
            if (trailing != null) trailing() else ActionsPill(actions)
        }
    }
    if (toast != null) {
        HeaderToastOverlay(
            toast = toast,
            plainStart = if (navigationIcon != null) navWidth + 8.dp else 0.dp,
            // An empty actions pill is a couple of dp wide and invisible; nothing to keep clear.
            plainEnd = if (trailingWidth > 8.dp) trailingWidth + 8.dp else 0.dp,
            modifier = Modifier.matchParentSize(),
        )
    }
    }
}

/** Length of [HeaderScrim]'s fade below the status bar. */
private val HeaderFadeLength = HeaderTopGap + PillHeight * 0.85f

/** How far down the screen [HeaderScrim]'s top-edge fade reaches; nothing meant to be read should rest above it. */
fun headerFadeBottom(statusTop: Dp): Dp = statusTop + HeaderFadeLength

/** A top fade from the surface colour so content reads as passing under the header. */
@Composable
fun HeaderScrim(statusTop: Dp, opacity: androidx.compose.ui.unit.Density.() -> Float) {
    val surface = MaterialTheme.colorScheme.surface
    val isDark = surface.luminance() < 0.5f
    val fade = HeaderFadeLength
    val height = headerFadeBottom(statusTop)
    val stops = headerScrimAlphaStops(statusTop.value, fade.value, isDark)
        .map { (pos, alpha) -> pos to surface.copy(alpha = alpha) }
        .toTypedArray()
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = opacity() }
            .background(Brush.verticalGradient(*stops)),
    )
}

@Composable
private fun HeaderPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = floatingChromeColor(),
        shadowElevation = floatingChromeShadow(),
        border = floatingChromeBorder(),
        modifier = modifier.height(PillHeight),
        content = { Box(contentAlignment = Alignment.CenterStart) { content() } },
    )
}

/** The trailing actions in one pill; invisible when the screen has no actions. */
@Composable
private fun ActionsPill(actions: @Composable RowScope.() -> Unit) {
    var hasActions by remember { mutableStateOf(false) }
    HeaderPill(Modifier.graphicsLayer { alpha = if (hasActions) 1f else 0f }) {
        Row(Modifier.padding(horizontal = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.onSizeChanged { hasActions = it.width > 0 }, verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

/** Lays [content] out at full width but shows only [fraction] of it, clipped. */
@Composable
private fun RevealWidth(fraction: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.clipToBounds()) { measurables, constraints ->
        val p = measurables.first().measure(constraints.copy(minWidth = 0))
        val w = (p.width * fraction).roundToInt().coerceIn(0, constraints.maxWidth)
        layout(w, p.height) { p.placeRelative(0, 0) }
    }
}

/** An icon button with a plain tooltip carrying its label (M3 guidance for icon-only buttons). */
@Composable
fun TooltipIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tonal: Boolean = false,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        if (tonal) {
            FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = modifier) { Icon(icon, label) }
        } else {
            IconButton(onClick = onClick, enabled = enabled, modifier = modifier) { Icon(icon, label) }
        }
    }
}

/** Content width cap so long lines stay readable on unfolded screens. */
val ReadableWidth = 760

/**
 * The extended FAB, labelled for accessibility: Material's expanded FAB clears
 * its text's semantics, so without this the button has no spoken name.
 */
@Composable
fun HermesExtendedFab(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(icon, null) },
        text = { Text(label) },
        modifier = modifier.semantics { contentDescription = label },
    )
}
