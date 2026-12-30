package co.fallsoft.vipi.horizon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MeBotEngine
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette

/** Host callbacks for Bottom Universal Omnibar actions. */
data class UniversalOmnibarCallbacks(
    val onJumpToMe: () -> Unit = {},
    val onSearchQueryChanged: (String) -> Unit = {},
    val onOpenPeerChat: (String) -> Unit = {},
    val onExecuteInMe: (String) -> Unit = {},
    val onSaveNoteToMe: (String) -> Unit = {},
    val onOpenWayfinder: (String) -> Unit = {},
)

/** Deterministic zero-LLM controller backing the Bottom Universal Omnibar. */
class UniversalOmnibarController(private val meEngineProvider: () -> MeBotEngine) {
    var query by mutableStateOf("")
        private set

    var routeDecision by
        mutableStateOf(OmnibarRouteDecision(kind = OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES))
        private set

    fun updateQuery(newQuery: String) {
        query = newQuery
        val decision =
            HorizonOmnibarRouter.route(
                rawInput = newQuery,
                openAtlasTapped = false,
                meEngine = meEngineProvider(),
            )
        routeDecision =
            if (decision.kind == OmnibarRouteKind.OPEN_CAPABILITY_ATLAS) {
                OmnibarRouteDecision(kind = OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES)
            } else {
                decision
            }
    }

    fun clearQuery() {
        query = ""
        routeDecision = OmnibarRouteDecision(kind = OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES)
    }
}

/**
 * Bottom Universal Omnibar (`"Me"` 1-tap jump pill + live search/command router) with full TalkBack
 * and RTL support.
 */
@Composable
fun UniversalOmnibarAndAtlas(
    controller: UniversalOmnibarController,
    theme: MeSpaceAppTheme = MeSpaceAppTheme.GUAVA_CREAM,
    sanctuaryActive: Boolean = false,
    personalLabel: String = "You",
    callbacks: UniversalOmnibarCallbacks = UniversalOmnibarCallbacks(),
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val darkMode = palette.canvas.luminance() < 0.5f
    val colors =
        remember(palette, darkMode, sanctuaryActive) {
            val base =
                MeThemeResolvedColors(
                    canvas = palette.canvas,
                    surface = palette.surface,
                    accentSwatch = palette.focus,
                    actionFill = palette.action,
                    onAction = palette.onAction,
                    ink = palette.ink,
                    secondaryInk = palette.secondary,
                    botCardFill = palette.subdued,
                    noteBubbleFill = palette.outgoing,
                    separator = palette.separator,
                    horizonSky = theme.horizonSky,
                    isDark = darkMode,
                )
            if (!sanctuaryActive) base
            else {
                val anchor = if (darkMode) Color(0xFF24201D) else Color(0xFFF4EFE8)
                base.copy(
                    surface = androidx.compose.ui.graphics.lerp(base.surface, anchor, 0.30f),
                    botCardFill =
                        androidx.compose.ui.graphics.lerp(base.botCardFill, anchor, 0.35f),
                )
            }
        }
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val resolvedPersonalLabel = remember(personalLabel) { personalLabel.trim().ifEmpty { "You" } }
    val jumpToMeA11y = stringResource(R.string.omnibar_jump_to_me_a11y, resolvedPersonalLabel)
    val clearSearchA11y = stringResource(R.string.drawer_search_clear)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.ime)
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (controller.query.isNotBlank()) {
                OmnibarLiveRouteActionRow(
                    controller = controller,
                    colors = colors,
                    callbacks = callbacks,
                )
            }

            Surface(
                color = colors.surface.copy(alpha = 0.96f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, colors.separator.copy(alpha = 0.75f)),
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        onClick = {
                            VipiHaptics.selectionTick(view)
                            callbacks.onJumpToMe()
                        },
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = colors.botCardFill,
                                contentColor = colors.ink,
                            ),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        modifier =
                            Modifier.defaultMinSize(minWidth = 52.dp, minHeight = 46.dp).semantics {
                                contentDescription = jumpToMeA11y
                            },
                    ) {
                        Text(
                            text = resolvedPersonalLabel,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    TextField(
                        value = controller.query,
                        onValueChange = { next ->
                            controller.updateQuery(next)
                            callbacks.onSearchQueryChanged(next)
                        },
                        placeholder = {
                            Text(
                                text =
                                    stringResource(
                                        R.string.omnibar_placeholder,
                                        resolvedPersonalLabel,
                                    ),
                                color = colors.secondaryInk,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                tint = colors.secondaryInk,
                            )
                        },
                        trailingIcon =
                            if (controller.query.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = {
                                            VipiHaptics.selectionTick(view)
                                            controller.clearQuery()
                                            callbacks.onSearchQueryChanged("")
                                            focusManager.clearFocus()
                                        },
                                        modifier =
                                            Modifier.size(48.dp).testTag("omnibar-clear-button"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = clearSearchA11y,
                                            tint = colors.secondaryInk,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = colors.ink,
                                unfocusedTextColor = colors.ink,
                                focusedPlaceholderColor = colors.secondaryInk,
                                unfocusedPlaceholderColor = colors.secondaryInk,
                                cursorColor = colors.accentSwatch,
                            ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun OmnibarLiveRouteActionRow(
    controller: UniversalOmnibarController,
    colors: MeThemeResolvedColors,
    callbacks: UniversalOmnibarCallbacks,
) {
    val decision = controller.routeDecision
    val raw = controller.query.trim()
    when (decision.kind) {
        OmnibarRouteKind.FILTER_OR_OPEN_PEER -> {
            val peerId = decision.matchedPeerId ?: return
            OutlinedButton(
                onClick = {
                    controller.clearQuery()
                    callbacks.onOpenPeerChat(peerId)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(stringResource(R.string.omnibar_route_peer, peerId), color = colors.ink)
            }
        }
        OmnibarRouteKind.ROUTE_ME_COMMAND -> {
            Button(
                onClick = {
                    controller.clearQuery()
                    callbacks.onExecuteInMe(raw)
                },
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.actionFill,
                        contentColor = colors.onAction,
                    ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(stringResource(R.string.omnibar_route_me_command))
            }
        }
        OmnibarRouteKind.ROUTE_ME_JOURNAL -> {
            OutlinedButton(
                onClick = {
                    controller.clearQuery()
                    callbacks.onSaveNoteToMe(raw)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(stringResource(R.string.omnibar_route_save_to_me), color = colors.ink)
            }
        }
        OmnibarRouteKind.ROUTE_WAYFINDER -> {
            OutlinedButton(
                onClick = {
                    controller.clearQuery()
                    callbacks.onOpenWayfinder(raw)
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.accentSwatch),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(
                    text = stringResource(R.string.omnibar_route_wayfinder_honesty),
                    color = colors.ink,
                    fontSize = 13.sp,
                )
            }
        }
        OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES -> {
            if (decision.offersSaveToMeChip) {
                OutlinedButton(
                    onClick = {
                        controller.clearQuery()
                        callbacks.onSaveNoteToMe(raw)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                ) {
                    Text(stringResource(R.string.omnibar_route_save_to_me), color = colors.ink)
                }
            }
        }
        OmnibarRouteKind.OPEN_CAPABILITY_ATLAS -> Unit
    }
}
