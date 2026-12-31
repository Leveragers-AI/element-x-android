/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.zacsweers.metro.Inject
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.appconfig.LeveragersConfig
import io.element.android.features.announcement.api.Announcement
import io.element.android.features.announcement.api.AnnouncementService
import io.element.android.features.home.impl.datasource.RoomListDataSource
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.filters.into
import io.element.android.features.home.impl.leveragers.CollapsedRoomListSectionsStore
import io.element.android.features.home.impl.leveragers.RoomListSection
import io.element.android.features.home.impl.leveragers.WebRoomListSections
import io.element.android.features.home.impl.leveragers.WebRoomListSectionsLoader
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.search.GlobalSearchState
import io.element.android.features.home.impl.search.RoomListSearchEvent
import io.element.android.features.home.impl.search.RoomListSearchState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.into
import io.element.android.features.home.impl.spacefilters.selectedFilter
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent.AcceptInvite
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent.DeclineInvite
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.features.preferences.impl.tasks.MarkRoomAsRead
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.api.ShowAllActivityInRoomListFeature
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsState
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.encryption.LeveragersRecoverySetup
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.leveragers.WorkingAgentsService
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.ui.safety.rememberHideInvitesAvatar
import io.element.android.libraries.push.api.battery.BatteryOptimizationState
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analytics.api.watchers.AnalyticsColdStartWatcher
import io.element.android.services.analyticsproviders.api.trackers.captureInteraction
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@Inject
class RoomListPresenter(
    private val client: MatrixClient,
    private val leaveRoomPresenter: Presenter<LeaveRoomState>,
    private val roomListDataSource: RoomListDataSource,
    private val filtersPresenter: Presenter<RoomListFiltersState>,
    private val searchPresenter: Presenter<RoomListSearchState>,
    private val analyticsService: AnalyticsService,
    private val acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState>,
    private val fullScreenIntentPermissionsPresenter: Presenter<FullScreenIntentPermissionsState>,
    private val batteryOptimizationPresenter: Presenter<BatteryOptimizationState>,
    private val markRoomAsRead: MarkRoomAsRead,
    private val seenInvitesStore: SeenInvitesStore,
    private val announcementService: AnnouncementService,
    private val coldStartWatcher: AnalyticsColdStartWatcher,
    private val spaceFiltersPresenter: Presenter<SpaceFiltersState>,
    private val globalSearchPresenter: Presenter<GlobalSearchState>,
    private val featureFlagService: FeatureFlagService,
    private val sessionStore: SessionStore,
    private val webRoomListSectionsLoader: WebRoomListSectionsLoader,
    private val collapsedRoomListSectionsStore: CollapsedRoomListSectionsStore,
    private val leveragersRecoverySetup: LeveragersRecoverySetup,
    private val workingAgentsService: WorkingAgentsService,
    private val systemClock: SystemClock,
) : Presenter<RoomListState> {
    private val encryptionService = client.encryptionService

    /** Leveragers: a change made on the web doesn't change the rooms, so the sections are also read when the home screen is shown. */
    private val timesHomeShown = mutableIntStateOf(0)

    @Composable
    override fun present(): RoomListState {
        val coroutineScope = rememberCoroutineScope()
        val leaveRoomState = leaveRoomPresenter.present()
        val filtersState = filtersPresenter.present()
        val searchState = searchPresenter.present()
        val spaceFiltersState = spaceFiltersPresenter.present()
        val acceptDeclineInviteState = acceptDeclineInvitePresenter.present()
        val globalSearchState = globalSearchPresenter.present()

        LaunchedEffect(Unit) {
            roomListDataSource.launchIn(this)
        }

        var securityBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val showNewNotificationSoundBanner by remember {
            announcementService.announcementsToShowFlow().map { announcements ->
                announcements.contains(Announcement.NewNotificationSound)
            }
        }.collectAsState(false)
        val showSwipeAvatarBanner by remember {
            combine(
                announcementService.announcementsToShowFlow(),
                sessionStore.sessionsFlow(),
            ) { announcements, sessions ->
                // The swipe gesture on the avatar is only available when there are several accounts
                sessions.size >= 2 && announcements.contains(Announcement.SwipeAvatarToSwitchAccount)
            }
        }.collectAsState(false)

        // Avatar indicator
        val hideInvitesAvatar by client.rememberHideInvitesAvatar()

        val contextMenu = remember { mutableStateOf<RoomListState.ContextMenu>(RoomListState.ContextMenu.Hidden) }
        val declineInviteMenu = remember { mutableStateOf<RoomListState.DeclineInviteMenu>(RoomListState.DeclineInviteMenu.Hidden) }

        val showAllActivity by produceState(initialValue = false) {
            featureFlagService.isFeatureEnabledFlow(ShowAllActivityInRoomListFeature).collect { value = it }
        }

        // Leveragers: the sections collapsed on this device, for the space shown (the first one, as on the web).
        val homeSpaceId by remember {
            client.spaceService.spaceFiltersFlow.map { filters -> filters.firstOrNull { it.level == 0 }?.spaceRoom?.roomId?.value }
        }.collectAsState(initial = null)
        val collapsedSectionKeys by collapsedRoomListSectionsStore.collapsedKeys.collectAsState()

        fun handleEvent(event: RoomListEvent) {
            when (event) {
                is RoomListEvent.UpdateVisibleRange -> coroutineScope.launch {
                    roomListDataSource.updateVisibleRange(event.range)
                }
                RoomListEvent.DismissRequestVerificationPrompt -> securityBannerDismissed = true
                RoomListEvent.DismissBanner -> securityBannerDismissed = true
                RoomListEvent.DismissNewNotificationSoundBanner -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.NewNotificationSound)
                }
                RoomListEvent.DismissSwipeAvatarBanner -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.SwipeAvatarToSwitchAccount)
                }
                RoomListEvent.ToggleSearchResults -> searchState.eventSink(RoomListSearchEvent.ToggleSearchVisibility)
                RoomListEvent.HomeShown -> timesHomeShown.intValue++
                is RoomListEvent.ToggleSection -> coroutineScope.launch {
                    collapsedRoomListSectionsStore.toggle(CollapsedRoomListSectionsStore.collapseKey(homeSpaceId, event.kind))
                }
                is RoomListEvent.ShowContextMenu -> {
                    coroutineScope.showContextMenu(event, contextMenu)
                }
                is RoomListEvent.HideContextMenu -> {
                    contextMenu.value = RoomListState.ContextMenu.Hidden
                }
                is RoomListEvent.LeaveRoom -> {
                    leaveRoomState.eventSink(LeaveRoomEvent.LeaveRoom(event.roomId, needsConfirmation = event.needsConfirmation))
                }
                is RoomListEvent.SetRoomIsFavorite -> coroutineScope.setRoomIsFavorite(event.roomId, event.isFavorite)
                is RoomListEvent.MarkAsRead -> coroutineScope.markAsRead(event.roomId)
                is RoomListEvent.MarkAsUnread -> coroutineScope.markAsUnread(event.roomId)
                is RoomListEvent.AcceptInvite -> {
                    acceptDeclineInviteState.eventSink(
                        AcceptInvite(event.roomSummary.toInviteData())
                    )
                }
                is RoomListEvent.DeclineInvite -> {
                    acceptDeclineInviteState.eventSink(
                        DeclineInvite(event.roomSummary.toInviteData(), blockUser = event.blockUser, shouldConfirm = false)
                    )
                }
                is RoomListEvent.ShowDeclineInviteMenu -> declineInviteMenu.value = RoomListState.DeclineInviteMenu.Shown(event.roomSummary)
                RoomListEvent.HideDeclineInviteMenu -> declineInviteMenu.value = RoomListState.DeclineInviteMenu.Hidden
            }
        }

        LaunchedEffect(filtersState.filterSelectionStates, spaceFiltersState.selectedFilter()) {
            val selectedFilters = filtersState.selectedFilters().map { filter -> filter.into() }
            val selectedSpaceFilter = spaceFiltersState.selectedFilter().into()
            val allFilters = RoomListFilter.All(selectedFilters + listOfNotNull(selectedSpaceFilter))
            roomListDataSource.updateFilter(allFilters)
        }

        // Leveragers: no reporting.
        val canReportRoom by produceState(false) { value = LeveragersConfig.ALLOWS_BLOCKING_AND_REPORTING && client.canReportRoom() }
        val showUnreadCount by produceState(false) {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.UnreadIndicatorCount).collect { value = it }
        }

        val contentState = roomListContentState(
            securityBannerDismissed,
            showNewNotificationSoundBanner,
            showSwipeAvatarBanner,
            showUnreadCount,
            showAllActivity,
            collapsedSectionKeys.toImmutableSet(),
            homeSpaceId,
        )

        return RoomListState(
            contextMenu = contextMenu.value,
            declineInviteMenu = declineInviteMenu.value,
            leaveRoomState = leaveRoomState,
            filtersState = filtersState,
            searchState = searchState,
            globalSearchState = globalSearchState,
            spaceFiltersState = spaceFiltersState,
            contentState = contentState,
            acceptDeclineInviteState = acceptDeclineInviteState,
            hideInvitesAvatars = hideInvitesAvatar,
            canReportRoom = canReportRoom,
            eventSink = ::handleEvent,
        )
    }

    @Composable
    private fun rememberSecurityBannerState(
        securityBannerDismissed: Boolean,
    ): State<SecurityBannerState> {
        val currentSecurityBannerDismissed by rememberUpdatedState(securityBannerDismissed)
        val recoveryState by encryptionService.recoveryStateStateFlow.collectAsState()
        val holdsBackRecoveryBanner by leveragersRecoverySetup.holdsBackRecoveryBanner.collectAsState()
        LaunchedEffect(recoveryState) {
            // Leveragers: the person is not told, only the log is (LeveragersConfig.MENTIONS_RECOVERY_KEY).
            if (recoveryState == RecoveryState.INCOMPLETE) Timber.w("Recovery incomplete: some of the account's keys are missing on this device")
        }
        return remember {
            derivedStateOf {
                calculateBannerState(
                    securityBannerDismissed = currentSecurityBannerDismissed,
                    recoveryState = recoveryState,
                    holdsBackRecoveryBanner = holdsBackRecoveryBanner,
                )
            }
        }
    }

    private fun calculateBannerState(
        securityBannerDismissed: Boolean,
        recoveryState: RecoveryState,
        holdsBackRecoveryBanner: Boolean,
    ): SecurityBannerState {
        if (securityBannerDismissed || !LeveragersConfig.MENTIONS_RECOVERY_KEY) {
            return SecurityBannerState.None
        }

        when (recoveryState) {
            // Leveragers: not while the app sets up recovery without asking (SilentRecoverySetup.kt).
            RecoveryState.DISABLED -> return if (holdsBackRecoveryBanner) SecurityBannerState.None else SecurityBannerState.SetUpRecovery
            RecoveryState.INCOMPLETE -> return SecurityBannerState.RecoveryKeyConfirmation
            RecoveryState.UNKNOWN,
            RecoveryState.WAITING_FOR_SYNC,
            RecoveryState.ENABLED -> Unit
        }

        return SecurityBannerState.None
    }

    @Composable
    private fun roomListContentState(
        securityBannerDismissed: Boolean,
        showNewNotificationSoundBanner: Boolean,
        showSwipeAvatarBanner: Boolean,
        showUnreadCount: Boolean,
        showAllActivity: Boolean,
        collapsedSectionKeys: ImmutableSet<String>,
        homeSpaceId: String?,
    ): RoomListContentState {
        val roomSummaries by produceState(initialValue = AsyncData.Loading()) {
            // Leveragers: with the agents that are working.
            combine(roomListDataSource.roomSummariesFlow, workingAgentsService.names()) { summaries, names ->
                if (names.isEmpty()) summaries else summaries.map { it.copy(workingAgentName = names[it.roomId]) }.toImmutableList()
            }.collect { value = AsyncData.Success(it) }
        }
        val loadingState by roomListDataSource.loadingState.collectAsState()
        val showEmpty by remember {
            derivedStateOf {
                (loadingState as? RoomList.LoadingState.Loaded)?.numberOfRooms == 0
            }
        }
        val showSkeleton by remember {
            derivedStateOf {
                loadingState == RoomList.LoadingState.NotLoaded || roomSummaries is AsyncData.Loading
            }
        }
        val seenRoomInvites by remember { seenInvitesStore.seenRoomIds() }.collectAsState(emptySet())
        val securityBannerState by rememberSecurityBannerState(securityBannerDismissed)
        val sections = if (LeveragersConfig.HAS_WEB_ROOM_LIST_SECTIONS) rememberWebRoomListSections(roomSummaries) else null
        return when {
            showEmpty -> RoomListContentState.Empty(
                securityBannerState = securityBannerState,
            )
            // Leveragers: keep the loading rows until the sections of Element Web are known.
            showSkeleton || sections is AsyncData.Loading -> RoomListContentState.Skeleton(count = 16)
            else -> {
                coldStartWatcher.onRoomListVisible()

                RoomListContentState.Rooms(
                    securityBannerState = securityBannerState,
                    showNewNotificationSoundBanner = showNewNotificationSoundBanner,
                    showSwipeAvatarBanner = showSwipeAvatarBanner,
                    showUnreadCount = showUnreadCount,
                    fullScreenIntentPermissionsState = fullScreenIntentPermissionsPresenter.present(),
                    batteryOptimizationState = batteryOptimizationPresenter.present(),
                    summaries = roomSummaries.dataOrNull().orEmpty().toImmutableList(),
                    showAllActivity = showAllActivity,
                    seenRoomInvites = seenRoomInvites.toImmutableSet(),
                    sections = sections?.dataOrNull(),
                    collapsedSections = sections?.dataOrNull().orEmpty()
                        .map { it.kind }
                        .filter { CollapsedRoomListSectionsStore.collapseKey(homeSpaceId, it) in collapsedSectionKeys }
                        .toImmutableSet(),
                )
            }
        }
    }

    /**
     * Leveragers: the rooms grouped into the sections of Element Web, as in the iOS app.
     *
     * The sections and the tags of every room are read at the first launch, then at most once a minute, to follow the
     * changes made on the web. In between, a change of the joined rooms (once they settle) only reads the tags of the
     * rooms not read yet: one request per room. The last ones read are kept for the next launches; without them, the
     * list waits for them [SECTIONS_TIMEOUT] at most.
     */
    @OptIn(FlowPreview::class)
    @Composable
    private fun rememberWebRoomListSections(
        roomSummaries: AsyncData<ImmutableList<RoomListRoomSummary>>,
    ): AsyncData<ImmutableList<RoomListSection>> {
        var webSections by remember { mutableStateOf<WebRoomListSections?>(null) }
        var hasTimedOut by remember { mutableStateOf(false) }
        val currentRoomSummaries by rememberUpdatedState(roomSummaries)
        LaunchedEffect(Unit) {
            webSections = webSections ?: webRoomListSectionsLoader.cached()
            delay(SECTIONS_TIMEOUT)
            hasTimedOut = true
        }
        LaunchedEffect(Unit) {
            var lastLoadedRoomIds: Set<RoomId>? = null
            var lastFullLoadMillis: Long? = null
            snapshotFlow { currentRoomSummaries.dataOrNull()?.let { it to timesHomeShown.intValue } }
                .filterNotNull()
                .map { (summaries, _) -> summaries.filter { it.displayType == RoomSummaryDisplayType.ROOM }.map { it.roomId }.toSet() }
                .debounce(SECTIONS_RELOAD_DEBOUNCE)
                .collect { joinedRoomIds ->
                    val loadsEveryRoom = lastFullLoadMillis.let {
                        // Also when the clock of the phone was moved back.
                        it == null || systemClock.epochMillis() - it !in 0..SECTIONS_RELOAD_INTERVAL.inWholeMilliseconds
                    }
                    if (loadsEveryRoom || joinedRoomIds != lastLoadedRoomIds) {
                        lastLoadedRoomIds = joinedRoomIds
                        if (loadsEveryRoom) {
                            lastFullLoadMillis = systemClock.epochMillis()
                        }
                        val loaded = webRoomListSectionsLoader.load(joinedRoomIds, previous = webSections, newRoomsOnly = !loadsEveryRoom)
                        if (loaded != null) {
                            webSections = loaded
                        } else if (loadsEveryRoom) {
                            // Try every room again at the next change.
                            lastFullLoadMillis = null
                        }
                    }
                }
        }
        // The rooms of the first space, as on the web where the last space picked (by default the first) is shown.
        val spaceRoomIds by remember {
            client.spaceService.spaceFiltersFlow.map { filters ->
                filters.firstOrNull { it.level == 0 }?.descendants?.toSet()
            }
        }.collectAsState(initial = null)
        val currentWebSections = webSections
        val summaries = roomSummaries.dataOrNull()
        return when {
            summaries == null -> AsyncData.Loading()
            currentWebSections == null && !hasTimedOut -> AsyncData.Loading()
            else -> AsyncData.Success(
                remember(summaries, spaceRoomIds, currentWebSections) {
                    RoomListSection.sections(summaries, spaceRoomIds, currentWebSections ?: WebRoomListSections.EMPTY)
                }
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun CoroutineScope.showContextMenu(event: RoomListEvent.ShowContextMenu, contextMenuState: MutableState<RoomListState.ContextMenu>) = launch {
        val initialState = RoomListState.ContextMenu.Shown(
            roomId = event.roomSummary.roomId,
            roomName = event.roomSummary.name,
            isDm = event.roomSummary.isDm,
            isFavorite = event.roomSummary.isFavorite,
            hasNewContent = event.roomSummary.hasNewContent,
        )
        contextMenuState.value = initialState

        client.getRoom(event.roomSummary.roomId)?.use { room ->

            val isShowingContextMenuFlow = snapshotFlow { contextMenuState.value is RoomListState.ContextMenu.Shown }
                .distinctUntilChanged()

            val isFavoriteFlow = room.roomInfoFlow
                .map { it.isFavorite }
                .distinctUntilChanged()

            isFavoriteFlow
                .onEach { isFavorite ->
                    contextMenuState.value = initialState.copy(isFavorite = isFavorite)
                }
                .flatMapLatest { isShowingContextMenuFlow }
                .takeWhile { isShowingContextMenu -> isShowingContextMenu }
                .collect()
        }
    }

    private fun CoroutineScope.setRoomIsFavorite(roomId: RoomId, isFavorite: Boolean) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setIsFavorite(isFavorite)
                .onSuccess {
                    analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuFavouriteToggle)
                }
        }
    }

    private fun CoroutineScope.markAsRead(roomId: RoomId) = launch {
        markRoomAsRead(roomId)
            .onSuccess {
                analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
            }
    }

    private fun CoroutineScope.markAsUnread(roomId: RoomId) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setUnreadFlag(isUnread = true)
                .onSuccess {
                    analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
                }
        }
    }
}

// Leveragers: timings of the Element Web sections.
private val SECTIONS_TIMEOUT = 5.seconds
private val SECTIONS_RELOAD_DEBOUNCE = 1.seconds
private val SECTIONS_RELOAD_INTERVAL = 1.minutes
