package co.fallsoft.vipi.horizon

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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

/** Canonical destinations reachable in 1 tap from the `[ ⊞ ]` Live Capability Atlas. */
enum class HorizonAtlasDestination(
    val wireId: String,
    @StringRes val titleRes: Int,
) {
    ME("me", R.string.me_space_title),
    MIRROR("mirror", R.string.me_space_step_mirror),
    ALONE_TIME("alone_time", R.string.me_space_step_alone_time),
    BROADCASTS("broadcasts", R.string.broadcasts_floor_title),
    APP_THEMES("app_themes", R.string.me_space_themes_title),
    GRAMMAR("grammar", R.string.atlas_dest_grammar),
    CUSTOM_SOUNDS("custom_sounds", R.string.me_directory_sounds),
    ETIQUETTE("etiquette", R.string.atlas_dest_etiquette),
    SHARE_TARGET("share_target", R.string.atlas_dest_share_target),
}

/** First-Friday monthly feature Parcel item archived inside `"Me"` / `[ ⊞ ]` Atlas. */
data class ArchivedParcelSummary(
    val parcelId: String,
    val title: String,
    val monthTag: String,
)

/** Host callbacks for Bottom Universal Omnibar & `[ ⊞ ]` Live Capability Atlas actions. */
data class UniversalOmnibarCallbacks(
    val onJumpToMe: () -> Unit = {},
    val onSearchQueryChanged: (String) -> Unit = {},
    val onOpenPeerChat: (String) -> Unit = {},
    val onExecuteInMe: (String) -> Unit = {},
    val onSaveNoteToMe: (String) -> Unit = {},
    val onOpenWayfinder: (String) -> Unit = {},
    val onSelectAtlasDestination: (HorizonAtlasDestination) -> Unit = {},
    val onOpenArchivedParcel: (ArchivedParcelSummary) -> Unit = {},
)

/**
 * Deterministic zero-LLM controller backing the Bottom Universal Omnibar and `[ ⊞ ]` Live
 * Capability Atlas.
 */
class UniversalOmnibarController(private val meEngineProvider: () -> MeBotEngine) {
    var query by mutableStateOf("")
        private set

    var isAtlasOpen by mutableStateOf(false)
        private set

    var atlasFilterQuery by mutableStateOf("")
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
        routeDecision = decision
        if (decision.kind == OmnibarRouteKind.OPEN_CAPABILITY_ATLAS) {
            isAtlasOpen = true
        }
    }

    fun tapOpenAtlas() {
        routeDecision =
            HorizonOmnibarRouter.route(
                rawInput = query,
                openAtlasTapped = true,
                meEngine = meEngineProvider(),
            )
        atlasFilterQuery = ""
        isAtlasOpen = true
    }

    fun dismissAtlas() {
        isAtlasOpen = false
        atlasFilterQuery = ""
    }

    fun updateAtlasFilter(raw: String) {
        atlasFilterQuery = raw
    }

    fun clearQuery() {
        query = ""
        routeDecision = OmnibarRouteDecision(kind = OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES)
    }

    fun filterDestinations(
        labelsByDest: Map<HorizonAtlasDestination, String>
    ): List<HorizonAtlasDestination> {
        val needle = atlasFilterQuery.trim().lowercase()
        if (needle.isEmpty()) return HorizonAtlasDestination.entries
        return HorizonAtlasDestination.entries.filter { dest ->
            val label = labelsByDest[dest].orEmpty().lowercase()
            needle in label || needle in dest.wireId.replace('_', ' ')
        }
    }
}

/**
 * Bottom Universal Omnibar (`"Me"` 1-tap jump pill + live search/command router + `[ ⊞ ]` Live
 * Capability Atlas button) with full TalkBack and RTL support.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalOmnibarAndAtlas(
    controller: UniversalOmnibarController,
    theme: MeSpaceAppTheme = MeSpaceAppTheme.GUAVA_CREAM,
    sanctuaryActive: Boolean = false,
    archivedParcels: List<ArchivedParcelSummary> = emptyList(),
    callbacks: UniversalOmnibarCallbacks = UniversalOmnibarCallbacks(),
    modifier: Modifier = Modifier,
) {
    val darkMode = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = vipiPalette()
    val colors =
        remember(theme, darkMode, palette, sanctuaryActive) {
            theme.resolvedForAppearance(
                darkMode = darkMode,
                palette = palette,
                sanctuaryDesaturated = sanctuaryActive,
            )
        }
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val jumpToMeA11y = stringResource(R.string.omnibar_jump_to_me_a11y)
    val openAtlasA11y = stringResource(R.string.omnibar_open_atlas_a11y)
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
                            text = stringResource(R.string.me_space_title),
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
                                text = stringResource(R.string.omnibar_placeholder),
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

                    Surface(
                        color = colors.botCardFill,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        IconButton(
                            onClick = {
                                VipiHaptics.selectionTick(view)
                                controller.tapOpenAtlas()
                            },
                            modifier =
                                Modifier.size(46.dp).semantics {
                                    contentDescription = openAtlasA11y
                                },
                        ) {
                            Icon(
                                Icons.Outlined.GridView,
                                contentDescription = null,
                                tint = colors.accentSwatch,
                            )
                        }
                    }
                }
            }
        }
    }

    if (controller.isAtlasOpen) {
        ModalBottomSheet(
            onDismissRequest = { controller.dismissAtlas() },
            containerColor = colors.surface,
            contentColor = colors.ink,
        ) {
            LiveCapabilityAtlasSheetContent(
                controller = controller,
                colors = colors,
                archivedParcels = archivedParcels,
                onSelectDestination = { dest ->
                    VipiHaptics.selectionTick(view)
                    controller.dismissAtlas()
                    callbacks.onSelectAtlasDestination(dest)
                },
                onSelectParcel = { parcel ->
                    VipiHaptics.selectionTick(view)
                    controller.dismissAtlas()
                    callbacks.onOpenArchivedParcel(parcel)
                },
            )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveCapabilityAtlasSheetContent(
    controller: UniversalOmnibarController,
    colors: MeThemeResolvedColors,
    archivedParcels: List<ArchivedParcelSummary>,
    onSelectDestination: (HorizonAtlasDestination) -> Unit,
    onSelectParcel: (ArchivedParcelSummary) -> Unit,
) {
    val labels = HorizonAtlasDestination.entries.associateWith { stringResource(it.titleRes) }
    val visibleDestinations = controller.filterDestinations(labels)

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.atlas_sheet_title),
                color = colors.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            )
            Text(
                text = stringResource(R.string.atlas_sheet_subtitle),
                color = colors.secondaryInk,
                fontSize = 14.sp,
            )
        }

        Surface(
            color = colors.canvas,
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextField(
                value = controller.atlasFilterQuery,
                onValueChange = { controller.updateAtlasFilter(it) },
                placeholder = {
                    Text(
                        stringResource(R.string.omnibar_placeholder),
                        color = colors.secondaryInk,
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
                singleLine = true,
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink,
                        cursorColor = colors.accentSwatch,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (dest in visibleDestinations) {
                Surface(
                    color = colors.botCardFill.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 1.dp,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 148.dp, minHeight = 52.dp).clickable {
                            onSelectDestination(dest)
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = labels.getValue(dest),
                            color = colors.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = colors.accentSwatch,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = colors.separator.copy(alpha = 0.65f))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.atlas_parcels_title),
                color = colors.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.atlas_parcels_subtitle),
                color = colors.secondaryInk,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            archivedParcels.forEachIndexed { idx, parcel ->
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onSelectParcel(parcel) }
                            .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(parcel.title, color = colors.ink, fontWeight = FontWeight.Medium)
                    Text(parcel.monthTag, color = colors.secondaryInk, fontSize = 13.sp)
                }
                if (idx < archivedParcels.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.separator.copy(alpha = 0.5f),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
    }
}
