package com.ryderdavid.hermes.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.ui.components.BottomFade
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.LocalBottomBarInset
import com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar
import com.ryderdavid.hermes.ui.components.LocalShellDrawsBottomFade
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel

/**
 * The shell's frame around the nav display (unify-frame-and-dock): it decides from the route
 * alone what the bottom dock holds (chat box or New project button, then the tab bar), draws
 * it with the one bottom fade, and tells the screen below how much of its bottom the shell
 * covers ([LocalBottomBarInset]). Screens never hide or re-create dock content themselves.
 *
 * [isBar] is true when the tabs are a bottom bar (phones), false for a rail or none; [showNav]
 * is true when the route shows the tabs at all. [composer] is the route's chat box, drawn only
 * where [shouldShowShellComposer] says so. [onContentScroll] fires on a user drag of the content
 * while the chat box shows (the shell folds it).
 */
@Composable
internal fun ShellFrame(
    top: NavKey?,
    current: TopLevel,
    isBar: Boolean,
    showNav: Boolean,
    navBar: @Composable (Modifier) -> Unit,
    composer: @Composable () -> Unit,
    onNewProject: () -> Unit,
    onContentScroll: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    var navRowPx by remember { mutableIntStateOf(0) }
    var dockPx by remember { mutableIntStateOf(0) }
    var floatPx by remember { mutableIntStateOf(0) }
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val hideNavForIme = shouldHideBottomNavForIme(top, imeVisible)
    val showShellComposer = isBar && shouldShowShellComposer(top, current)
    val stackedFab = if (isBar) shouldShowStackedFab(top) else AdjacentFabKind.None
    val showNavRow = isBar && !hideNavForIme
    val showBottomDock = showNavRow || showShellComposer || stackedFab != AdjacentFabKind.None
    // Chat draws its own chat box and fade above the tab bar; every other dock route gets the
    // shell's fade, and so does a tab on a rail layout (over the system navigation area).
    val dockFade = showBottomDock && top !is ChatRoute
    val railTabFade = !isBar && showNav && top is TopLevel
    val bottomInset = when {
        top is ChatRoute -> if (showNavRow) with(density) { navRowPx.toDp() } else 0.dp
        showBottomDock -> with(density) { dockPx.toDp() }
        else -> navInset
    }
    val onScroll by rememberUpdatedState(onContentScroll)
    val foldOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 4f) onScroll()
                return Offset.Zero
            }
        }
    }
    Box(modifier.fillMaxSize().let { m -> if (showShellComposer) m.nestedScroll(foldOnScroll) else m }) {
        CompositionLocalProvider(
            LocalBottomBarInset provides bottomInset,
            LocalHasFloatingBottomBar provides showBottomDock,
            LocalShellDrawsBottomFade provides (dockFade || railTabFade),
        ) { content() }
        if (railTabFade) {
            BottomFade(solid = navInset, modifier = Modifier.align(Alignment.BottomCenter))
        }
        if (showBottomDock) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
                if (dockFade) {
                    val hasFloating = showShellComposer || stackedFab != AdjacentFabKind.None
                    val floating = if (hasFloating) with(density) { floatPx.toDp() } else 0.dp
                    val solid = with(density) { dockPx.toDp() } - floating
                    BottomFade(solid = solid, floating = floating, modifier = Modifier.align(Alignment.BottomCenter))
                }
                // Measure only the dock column (with its margins), never this outer Box:
                // the Box also holds the fade, whose height is derived from dockPx.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = if (imeVisible || showNavRow) 0.dp else navInset)
                        .onSizeChanged { dockPx = it.height },
                ) {
                    if (showShellComposer) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .onSizeChanged { floatPx = it.height }
                                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = if (showNavRow) 8.dp else 10.dp),
                        ) { composer() }
                    } else if (stackedFab == AdjacentFabKind.NewProject) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { floatPx = it.height }
                                .padding(end = 16.dp, bottom = 16.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            FloatingActionButton(
                                onClick = onNewProject,
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(ShellFabSize),
                            ) {
                                Icon(FluentIcons.FolderAddFilled, contentDescription = "New project")
                            }
                        }
                    }
                    if (showNavRow) {
                        navBar(Modifier.fillMaxWidth().onSizeChanged { navRowPx = it.height })
                    }
                }
            }
        }
    }
}
