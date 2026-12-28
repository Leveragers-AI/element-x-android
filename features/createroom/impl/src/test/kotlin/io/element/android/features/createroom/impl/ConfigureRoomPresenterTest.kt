/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.createroom.impl

import android.net.Uri
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.core.net.toUri
import app.cash.turbine.TurbineTestContext
import com.google.common.truth.Truth.assertThat
import im.vector.app.features.analytics.plan.CreatedRoom
import io.element.android.appconfig.LeveragersConfig
import io.element.android.features.createroom.impl.configureroom.ConfigureRoomEvent
import io.element.android.features.createroom.impl.configureroom.ConfigureRoomPresenter
import io.element.android.features.createroom.impl.configureroom.ConfigureRoomState
import io.element.android.features.createroom.impl.configureroom.CreateRoomConfig
import io.element.android.features.createroom.impl.configureroom.CreateRoomConfigStore
import io.element.android.features.createroom.impl.configureroom.JoinRuleItem
import io.element.android.features.createroom.impl.configureroom.RoomAddress
import io.element.android.features.createroom.impl.configureroom.RoomNotAddedToSpaceException
import io.element.android.features.createroom.impl.configureroom.RoomVisibilityState
import io.element.android.features.enterprise.test.FakeSessionEnterpriseService
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.TemporaryUriDeleter
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.createroom.CreateRoomParameters
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.RoomAgentService
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.alias.ResolvedRoomAlias
import io.element.android.libraries.matrix.api.room.alias.RoomAliasHelper
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.api.room.powerlevels.RoomPowerLevels
import io.element.android.libraries.matrix.api.room.powerlevels.RoomPowerLevelsValues
import io.element.android.libraries.matrix.api.spaces.SpaceRoom
import io.element.android.libraries.matrix.test.AN_AVATAR_URL
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_MESSAGE
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_NAME
import io.element.android.libraries.matrix.test.A_SPACE_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.leveragers.FakeRoomAgentService
import io.element.android.libraries.matrix.test.leveragers.anAgentOffer
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.alias.FakeRoomAliasHelper
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.matrix.ui.media.AvatarAction
import io.element.android.libraries.matrix.ui.room.address.RoomAddressValidity
import io.element.android.libraries.mediapickers.api.PickerProvider
import io.element.android.libraries.mediapickers.test.FakePickerProvider
import io.element.android.libraries.mediaupload.api.MediaPreProcessor
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaupload.test.FakeMediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.test.FakeMediaPreProcessor
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenterFactory
import io.element.android.libraries.previewutils.room.aSpaceRoom
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.fake.FakeTemporaryUriDeleter
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.matching
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.test
import io.mockk.mockk
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Optional
import kotlin.jvm.optionals.getOrNull

private const val AN_URI_FROM_CAMERA = "content://uri_from_camera"
private const val AN_URI_FROM_CAMERA_2 = "content://uri_from_camera_2"
private const val AN_URI_FROM_GALLERY = "content://uri_from_gallery"

class ConfigureRoomPresenterTest : RobolectricTest() {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `present - initial state`() = runTest {
        val presenter = createConfigureRoomPresenter()
        presenter.test {
            val initialState = initialState()
            assertThat(initialState.config).isEqualTo(CreateRoomConfig())
            assertThat(initialState.config.roomName).isNull()
            assertThat(initialState.config.topic).isNull()
            assertThat(initialState.config.invites).isEmpty()
            assertThat(initialState.config.avatarUri).isNull()
            assertThat(initialState.config.visibilityState).isEqualTo(RoomVisibilityState.Private(JoinRuleItem.PrivateVisibility.Private))
            assertThat(initialState.createRoomAction).isInstanceOf(AsyncAction.Uninitialized::class.java)
            assertThat(initialState.homeserverName).isEqualTo("matrix.org")
        }
    }

    @Test
    fun `present - create room button is enabled only if the required fields are completed`() = runTest {
        // Leveragers: a room is always created in a space, see the tests of REQUIRES_A_SPACE_FOR_NEW_ROOMS below.
        assumeFalse(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val presenter = createConfigureRoomPresenter()
        presenter.test {
            val initialState = initialState()
            var config = initialState.config
            assertThat(initialState.isValid).isFalse()

            // Room name not empty
            initialState.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            var newState: ConfigureRoomState = consumeItemsUntilPredicate { it.config.roomName == A_ROOM_NAME }.last()
            config = config.copy(roomName = A_ROOM_NAME)
            assertThat(newState.config).isEqualTo(config)
            assertThat(newState.isValid).isTrue()

            // Clear room name
            newState.roomName.setTextAndPlaceCursorAtEnd("")
            newState = consumeItemsUntilPredicate { it.config.roomName == null }.last()
            config = config.copy(roomName = null)
            assertThat(newState.config).isEqualTo(config)
            assertThat(newState.isValid).isFalse()
        }
    }

    @Test
    fun `present - state is updated when fields are changed`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val pickerProvider = FakePickerProvider()
        val permissionsPresenter = FakePermissionsPresenter()
        val roomAliasHelper = FakeRoomAliasHelper()
        val presenter = createConfigureRoomPresenter(
            dataStore = CreateRoomConfigStore(roomAliasHelper),
            pickerProvider = pickerProvider,
            permissionsPresenter = permissionsPresenter,
        )
        presenter.test {
            val initialState = initialState()
            var expectedConfig = CreateRoomConfig()
            assertThat(initialState.config).isEqualTo(expectedConfig)
            // Room name
            initialState.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            var newState = consumeItemsUntilPredicate { it.config.roomName == A_ROOM_NAME }.last()
            expectedConfig = expectedConfig.copy(roomName = A_ROOM_NAME)
            assertThat(newState.config).isEqualTo(expectedConfig)

            // Room topic
            newState.topic.setTextAndPlaceCursorAtEnd(A_MESSAGE)
            newState = consumeItemsUntilPredicate { it.config.topic == A_MESSAGE }.last()
            expectedConfig = expectedConfig.copy(topic = A_MESSAGE)
            assertThat(newState.config).isEqualTo(expectedConfig)

            // Room avatar
            // Pick avatar
            pickerProvider.givenResult(null)
            // From gallery
            val uriFromGallery = AN_URI_FROM_GALLERY
            pickerProvider.givenResult(uriFromGallery.toUri())
            newState.eventSink(ConfigureRoomEvent.HandleAvatarAction(AvatarAction.ChoosePhoto))
            newState = awaitItem()
            expectedConfig = expectedConfig.copy(avatarUri = uriFromGallery)
            assertThat(newState.config).isEqualTo(expectedConfig)
            // From camera
            val uriFromCamera = AN_URI_FROM_CAMERA
            pickerProvider.givenResult(uriFromCamera.toUri())
            assertThat(newState.cameraPermissionState.permissionGranted).isFalse()
            newState.eventSink(ConfigureRoomEvent.HandleAvatarAction(AvatarAction.TakePhoto))
            newState = awaitItem()
            assertThat(newState.cameraPermissionState.showDialog).isTrue()
            permissionsPresenter.setPermissionGranted()
            newState = awaitItem()
            assertThat(newState.cameraPermissionState.permissionGranted).isTrue()
            newState = awaitItem()
            expectedConfig = expectedConfig.copy(avatarUri = uriFromCamera)
            assertThat(newState.config).isEqualTo(expectedConfig)
            // Do it again, no permission is requested
            val uriFromCamera2 = AN_URI_FROM_CAMERA_2
            pickerProvider.givenResult(uriFromCamera2.toUri())
            newState.eventSink(ConfigureRoomEvent.HandleAvatarAction(AvatarAction.TakePhoto))
            newState = awaitItem()
            expectedConfig = expectedConfig.copy(avatarUri = uriFromCamera2)
            assertThat(newState.config).isEqualTo(expectedConfig)
            // Remove
            newState.eventSink(ConfigureRoomEvent.HandleAvatarAction(AvatarAction.Remove))
            newState = awaitItem()
            expectedConfig = expectedConfig.copy(avatarUri = null)
            assertThat(newState.config).isEqualTo(expectedConfig)

            // Room privacy
            newState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            newState = awaitItem()
            expectedConfig = expectedConfig.copy(
                visibilityState = RoomVisibilityState.Public(
                    roomAddress = RoomAddress.AutoFilled(roomAliasHelper.roomAliasNameFromRoomDisplayName(expectedConfig.roomName.orEmpty())),
                    joinRuleItem = JoinRuleItem.PublicVisibility.Public,
                )
            )
            assertThat(newState.config).isEqualTo(expectedConfig)
            // The room address text field is updated with the address derived from the room name
            newState = awaitItem()
            assertThat(newState.roomAddress.text.toString()).isEqualTo(roomAliasHelper.roomAliasNameFromRoomDisplayName(A_ROOM_NAME))
        }
    }

    @Test
    fun `present - trigger create room action`() = runTest {
        // Leveragers: a room is always created in a space, see the tests of REQUIRES_A_SPACE_FOR_NEW_ROOMS below.
        assumeFalse(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val matrixClient = createMatrixClient()
        val presenter = createConfigureRoomPresenter(
            matrixClient = matrixClient
        )
        presenter.test {
            val initialState = initialState()
            val createRoomResult = Result.success(RoomId("!createRoomResult:domain"))

            matrixClient.givenCreateRoomResult(createRoomResult)

            initialState.eventSink(ConfigureRoomEvent.CreateRoom)
            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)
            val stateAfterCreateRoom = awaitItem()
            assertThat(stateAfterCreateRoom.createRoomAction).isInstanceOf(AsyncAction.Success::class.java)
            assertThat(stateAfterCreateRoom.createRoomAction.dataOrNull()).isEqualTo(createRoomResult.getOrNull())
        }
    }

    @Test
    fun `present - when creating a room in a space if the room doesn't receive the power levels value it can't be added to the space`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val addChildToSpaceResult = lambdaRecorder<RoomId, RoomId, Result<Unit>> { _, _ -> Result.success(Unit) }
        val spaceService = FakeSpaceService(
            editableSpacesResult = { Result.success(emptyList()) },
            addChildToSpaceResult = addChildToSpaceResult,
        )
        val roomInfoFlow = MutableStateFlow<Optional<RoomInfo>>(Optional.empty())
        val getRoomInfoFlowLambda = lambdaRecorder<RoomId, Flow<Optional<RoomInfo>>> { roomInfoFlow }
        val matrixClient = createMatrixClient(spaceService = spaceService).apply {
            this.getRoomInfoFlowLambda = getRoomInfoFlowLambda
        }
        val presenter = createConfigureRoomPresenter(
            matrixClient = matrixClient
        )
        presenter.test {
            val initialState = initialState()
            val createRoomResult = Result.success(RoomId("!createRoomResult:domain"))

            matrixClient.givenCreateRoomResult(createRoomResult)

            // Use a public parent space so AskToJoin is a valid option
            val parentSpace = aSpaceRoom(joinRule = JoinRule.Public)
            initialState.eventSink(ConfigureRoomEvent.SetParentSpace(parentSpace))
            assertThat(awaitItem().config.parentSpace).isEqualTo(parentSpace)

            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.AskToJoin))
            assertThat(awaitItem().config.visibilityState.joinRuleItem).isEqualTo(JoinRuleItem.PublicVisibility.AskToJoin)

            initialState.eventSink(ConfigureRoomEvent.CreateRoom)
            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)
            val stateAfterCreateRoom = awaitItem()

            // getRoomInfoFlow is called, but it contains no updates
            getRoomInfoFlowLambda.assertions().isCalledOnce()
            // So adding the child room to the parent space is never done
            addChildToSpaceResult.assertions().isNeverCalled()

            // And the operation fails
            assertThat(stateAfterCreateRoom.createRoomAction).isInstanceOf(AsyncAction.Failure::class.java)
        }
    }

    @Test
    fun `present - creating a room and adding it into a parent space works when all the data is available`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val addChildToSpaceResult = lambdaRecorder<RoomId, RoomId, Result<Unit>> { _, _ -> Result.success(Unit) }
        val spaceService = FakeSpaceService(
            editableSpacesResult = { Result.success(emptyList()) },
            addChildToSpaceResult = addChildToSpaceResult,
        )
        val roomInfoFlow = MutableStateFlow<Optional<RoomInfo>>(Optional.empty())
        val getRoomInfoFlowLambda = lambdaRecorder<RoomId, Flow<Optional<RoomInfo>>> { roomInfoFlow }
        val matrixClient = createMatrixClient(spaceService = spaceService).apply {
            this.getRoomInfoFlowLambda = getRoomInfoFlowLambda
        }
        val presenter = createConfigureRoomPresenter(
            matrixClient = matrixClient
        )
        presenter.test {
            val initialState = initialState()
            val createRoomResult = Result.success(RoomId("!createRoomResult:domain"))

            matrixClient.givenCreateRoomResult(createRoomResult)

            // Use a public parent space so AskToJoin is a valid option
            val parentSpace = aSpaceRoom(joinRule = JoinRule.Public)
            initialState.eventSink(ConfigureRoomEvent.SetParentSpace(parentSpace))
            assertThat(awaitItem().config.parentSpace).isEqualTo(parentSpace)

            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.AskToJoin))
            assertThat(awaitItem().config.visibilityState.joinRuleItem).isEqualTo(JoinRuleItem.PublicVisibility.AskToJoin)

            initialState.eventSink(ConfigureRoomEvent.CreateRoom)

            // We immediately receive the room power levels info needed for adding the child to a space
            val powerLevels = RoomPowerLevels(
                RoomPowerLevelsValues(
                    ban = 0,
                    invite = 0,
                    kick = 0,
                    eventsDefault = 0,
                    stateDefault = 0,
                    redactEvents = 0,
                    roomName = 0,
                    roomAvatar = 0,
                    roomTopic = 0,
                    spaceChild = 0,
                    beacon = 0,
                    beaconInfo = 0,
                ),
                users = persistentMapOf(),
            )
            roomInfoFlow.value = Optional.of(aRoomInfo(roomPowerLevels = powerLevels))

            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)

            val stateAfterCreateRoom = awaitItem()

            // The room info flow was read
            getRoomInfoFlowLambda.assertions().isCalledOnce()
            // Since it contained the power levels, the operation continued
            addChildToSpaceResult.assertions().isCalledOnce()

            // And the child room was created and then added to the parent space
            assertThat(stateAfterCreateRoom.createRoomAction).isInstanceOf(AsyncAction.Success::class.java)
            assertThat(stateAfterCreateRoom.createRoomAction.dataOrNull()).isEqualTo(createRoomResult.getOrNull())
        }
    }

    @Test
    fun `present - record analytics when creating room`() = runTest {
        // Leveragers: a room is always created in a space, see the tests of REQUIRES_A_SPACE_FOR_NEW_ROOMS below.
        assumeFalse(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val matrixClient = createMatrixClient()
        val analyticsService = FakeAnalyticsService()
        val presenter = createConfigureRoomPresenter(
            matrixClient = matrixClient,
            analyticsService = analyticsService
        )
        presenter.test {
            val initialState = initialState()
            val createRoomResult = Result.success(RoomId("!createRoomResult:domain"))

            matrixClient.givenCreateRoomResult(createRoomResult)

            initialState.eventSink(ConfigureRoomEvent.CreateRoom)
            skipItems(2)

            val analyticsEvent = analyticsService.capturedEvents.filterIsInstance<CreatedRoom>().firstOrNull()
            assertThat(analyticsEvent).isNotNull()
            assertThat(analyticsEvent?.isDM).isFalse()
        }
    }

    @Test
    fun `present - trigger create room with upload error and retry`() = runTest {
        // Leveragers: a room is always created in a space, see the tests of REQUIRES_A_SPACE_FOR_NEW_ROOMS below.
        assumeFalse(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val matrixClient = createMatrixClient()
        val analyticsService = FakeAnalyticsService()
        val mediaPreProcessor = FakeMediaPreProcessor()
        val dataStore = CreateRoomConfigStore(FakeRoomAliasHelper())
        val presenter = createConfigureRoomPresenter(
            dataStore = dataStore,
            mediaPreProcessor = mediaPreProcessor,
            matrixClient = matrixClient,
            analyticsService = analyticsService
        )
        presenter.test {
            val initialState = initialState()
            dataStore.setAvatarUri(Uri.parse(AN_URI_FROM_GALLERY))
            skipItems(1)
            val file = File.createTempFile("test", "jpg")
            try {
                mediaPreProcessor.givenResult(Result.success(MediaUploadInfo.Image(file, mockk(), mockk())))
                matrixClient.givenUploadMediaResult(Result.failure(AN_EXCEPTION))

                initialState.eventSink(ConfigureRoomEvent.CreateRoom)
                assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)
                val stateAfterCreateRoom = awaitItem()
                assertThat(stateAfterCreateRoom.createRoomAction).isInstanceOf(AsyncAction.Failure::class.java)
                assertThat(analyticsService.capturedEvents.filterIsInstance<CreatedRoom>()).isEmpty()

                matrixClient.givenUploadMediaResult(Result.success(AN_AVATAR_URL))
                stateAfterCreateRoom.eventSink(ConfigureRoomEvent.CreateRoom)
                assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Uninitialized::class.java)
                assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)
                assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Success::class.java)
            } finally {
                file.delete()
            }
        }
    }

    @Test
    fun `present - trigger retry and cancel actions`() = runTest {
        // Leveragers: a room is always created in a space, see the tests of REQUIRES_A_SPACE_FOR_NEW_ROOMS below.
        assumeFalse(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val fakeMatrixClient = createMatrixClient()
        val presenter = createConfigureRoomPresenter(
            matrixClient = fakeMatrixClient
        )
        presenter.test {
            val initialState = initialState()
            val createRoomResult = Result.failure<RoomId>(AN_EXCEPTION)

            fakeMatrixClient.givenCreateRoomResult(createRoomResult)

            // Create
            initialState.eventSink(ConfigureRoomEvent.CreateRoom)
            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)
            val stateAfterCreateRoom = awaitItem()
            assertThat(stateAfterCreateRoom.createRoomAction).isInstanceOf(AsyncAction.Failure::class.java)
            assertThat((stateAfterCreateRoom.createRoomAction as? AsyncAction.Failure)?.error).isEqualTo(createRoomResult.exceptionOrNull())

            // Retry
            stateAfterCreateRoom.eventSink(ConfigureRoomEvent.CreateRoom)
            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Uninitialized::class.java)
            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Loading::class.java)
            val stateAfterRetry = awaitItem()
            assertThat(stateAfterRetry.createRoomAction).isInstanceOf(AsyncAction.Failure::class.java)
            assertThat((stateAfterRetry.createRoomAction as? AsyncAction.Failure)?.error).isEqualTo(createRoomResult.exceptionOrNull())

            // Cancel
            stateAfterRetry.eventSink(ConfigureRoomEvent.CancelCreateRoom)
            assertThat(awaitItem().createRoomAction).isInstanceOf(AsyncAction.Uninitialized::class.java)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - address is invalid when format is invalid`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val aliasHelper = FakeRoomAliasHelper(
            isRoomAliasValidLambda = { false }
        )
        val presenter = createConfigureRoomPresenter(
            roomAliasHelper = aliasHelper
        )
        presenter.test {
            val initialState = initialState()
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            skipItems(1)
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("invalid address")
            advanceUntilIdle()
            consumeItemsUntilPredicate { it.roomAddressValidity == RoomAddressValidity.InvalidSymbols }.last().also { state ->
                assertThat(state.roomAddressValidity).isEqualTo(RoomAddressValidity.InvalidSymbols)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - address is not available when alias is not available`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val fakeMatrixClient = createMatrixClient(isAliasAvailable = false)
        val presenter = createConfigureRoomPresenter(
            matrixClient = fakeMatrixClient,
        )
        presenter.test {
            val initialState = initialState()
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            skipItems(1)
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("address")
            advanceUntilIdle()
            consumeItemsUntilPredicate { it.roomAddressValidity == RoomAddressValidity.NotAvailable }.last().also { state ->
                assertThat(state.roomAddressValidity).isEqualTo(RoomAddressValidity.NotAvailable)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - address is valid when alias is available and format is valid`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val fakeMatrixClient = createMatrixClient(isAliasAvailable = true)
        val presenter = createConfigureRoomPresenter(
            matrixClient = fakeMatrixClient,
        )
        presenter.test {
            val initialState = initialState()
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            skipItems(1)
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("address")
            advanceUntilIdle()
            consumeItemsUntilPredicate { it.roomAddressValidity == RoomAddressValidity.Valid }.last().also { state ->
                assertThat(state.roomAddressValidity).isEqualTo(RoomAddressValidity.Valid)
            }
        }
    }

    @Test
    fun `present - room address text field is synced with the address derived from the room name`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val roomAliasHelper = FakeRoomAliasHelper()
        val presenter = createConfigureRoomPresenter(
            dataStore = CreateRoomConfigStore(roomAliasHelper),
            roomAliasHelper = roomAliasHelper,
        )
        presenter.test {
            val initialState = initialState()
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            initialState.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            val expectedAddress = roomAliasHelper.roomAliasNameFromRoomDisplayName(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.config.visibilityState.roomAddress().getOrNull() == expectedAddress }.last().also { state ->
                assertThat(state.roomName.text.toString()).isEqualTo(A_ROOM_NAME)
                assertThat(state.roomAddress.text.toString()).isEqualTo(expectedAddress)
                assertThat(state.config.roomName).isEqualTo(A_ROOM_NAME)
                assertThat(state.config.visibilityState).isEqualTo(
                    RoomVisibilityState.Public(
                        roomAddress = RoomAddress.AutoFilled(expectedAddress),
                        joinRuleItem = JoinRuleItem.PublicVisibility.Public,
                    )
                )
            }
            // Once edited by the user, the address is not derived from the room name anymore
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("my-address")
            consumeItemsUntilPredicate { it.config.visibilityState.roomAddress().getOrNull() == "my-address" }.last().also { state ->
                assertThat(state.roomAddress.text.toString()).isEqualTo("my-address")
            }
            initialState.roomName.setTextAndPlaceCursorAtEnd("Another name")
            consumeItemsUntilPredicate { it.config.roomName == "Another name" }.last().also { state ->
                assertThat(state.roomAddress.text.toString()).isEqualTo("my-address")
                assertThat(state.config.visibilityState).isEqualTo(
                    RoomVisibilityState.Public(
                        roomAddress = RoomAddress.Edited("my-address"),
                        joinRuleItem = JoinRuleItem.PublicVisibility.Public,
                    )
                )
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - quick successive edits of the room address are not lost`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val roomAliasHelper = FakeRoomAliasHelper()
        val presenter = createConfigureRoomPresenter(
            dataStore = CreateRoomConfigStore(roomAliasHelper),
            roomAliasHelper = roomAliasHelper,
        )
        presenter.test {
            val initialState = initialState()
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            initialState.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            val expectedAddress = roomAliasHelper.roomAliasNameFromRoomDisplayName(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.config.visibilityState.roomAddress().getOrNull() == expectedAddress }
            // Several edits without any composition in between
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("a")
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("ab")
            initialState.roomAddress.setTextAndPlaceCursorAtEnd("abc")
            consumeItemsUntilPredicate { it.config.visibilityState.roomAddress().getOrNull() == "abc" }.last().also { state ->
                assertThat(state.roomAddress.text.toString()).isEqualTo("abc")
                assertThat(state.config.visibilityState).isEqualTo(
                    RoomVisibilityState.Public(
                        roomAddress = RoomAddress.Edited("abc"),
                        joinRuleItem = JoinRuleItem.PublicVisibility.Public,
                    )
                )
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - when a space is selected, the selected join rule is reset to private`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val presenter = createConfigureRoomPresenter()
        presenter.test {
            val initialState = initialState()

            // First change the join rule to public
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            assertThat(awaitItem().config.visibilityState).isInstanceOf(RoomVisibilityState.Public::class.java)

            // Then check changing the parent space resets it to private
            // (via LaunchedEffect fallback since Public is not in availableJoinRules for non-public parent)
            initialState.eventSink(ConfigureRoomEvent.SetParentSpace(aSpaceRoom()))
            skipItems(1) // Skip intermediate state
            assertThat(awaitItem().config.visibilityState).isEqualTo(RoomVisibilityState.Private(JoinRuleItem.PrivateVisibility.Private))

            // If we change the join rule back to public
            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PublicVisibility.Public))
            skipItems(1) // Skip intermediate state (Public is still invalid)
            assertThat(awaitItem().config.visibilityState).isEqualTo(RoomVisibilityState.Private(JoinRuleItem.PrivateVisibility.Private))

            // Then remove the parent space, the join rule stays private
            initialState.eventSink(ConfigureRoomEvent.SetParentSpace(null))
            assertThat(awaitItem().config.visibilityState).isEqualTo(RoomVisibilityState.Private(JoinRuleItem.PrivateVisibility.Private))
        }
    }

    @Test
    fun `present - setting a parent space for a space currently throws an error`() = runTest {
        val presenter = createConfigureRoomPresenter(isSpace = true)
        presenter.test {
            val initialState = initialState()

            initialState.eventSink(ConfigureRoomEvent.SetParentSpace(aSpaceRoom()))

            assertThat(awaitError()).isNotNull()
        }
    }

    @Test
    fun `present - creating a private room when encryption is disabled by the HS creates it unencrypted`() = runTest {
        // Leveragers: a room is always created in a space, see the tests of REQUIRES_A_SPACE_FOR_NEW_ROOMS below.
        assumeFalse(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val sessionEnterpriseService = FakeSessionEnterpriseService(
            isEncryptionDisabledResult = { true },
            arePublicRoomsDisabledResult = { false },
        )
        val createRoomLambda = lambdaRecorder<CreateRoomParameters, Result<RoomId>> { Result.success(A_ROOM_ID) }
        val matrixClient = createMatrixClient().apply {
            createRoomResult = createRoomLambda
        }
        val presenter = createConfigureRoomPresenter(
            matrixClient = matrixClient,
            sessionEnterpriseService = sessionEnterpriseService,
        )
        presenter.test {
            val initialState = initialState()

            initialState.eventSink(ConfigureRoomEvent.JoinRuleChanged(JoinRuleItem.PrivateVisibility.Private))
            initialState.eventSink(ConfigureRoomEvent.CreateRoom)

            assertThat(awaitItem().createRoomAction.isLoading()).isTrue()
            assertThat(awaitItem().createRoomAction.isSuccess()).isTrue()

            createRoomLambda.assertions().isCalledOnce().with(matching<CreateRoomParameters> { !it.isEncrypted })
        }
    }

    @Test
    fun `present - when public rooms are disabled by the HS, the public join rule is not available`() = runTest {
        // Leveragers: the access options are not offered in the simplified room creation.
        assumeFalse(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val presenter = createConfigureRoomPresenter(
            sessionEnterpriseService = FakeSessionEnterpriseService(
                isEncryptionDisabledResult = { false },
                arePublicRoomsDisabledResult = { true },
            ),
        )
        presenter.test {
            val expectedJoinRules = listOf(JoinRuleItem.PublicVisibility.AskToJoin, JoinRuleItem.PrivateVisibility.Private)
            val state = consumeItemsUntilPredicate { it.availableJoinRules == expectedJoinRules }.last()
            assertThat(state.availableJoinRules).containsExactlyElementsIn(expectedJoinRules).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - when public rooms are disabled by the HS, only the private join rule is available for a space`() = runTest {
        val presenter = createConfigureRoomPresenter(
            isSpace = true,
            sessionEnterpriseService = FakeSessionEnterpriseService(
                isEncryptionDisabledResult = { false },
                arePublicRoomsDisabledResult = { true },
            ),
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.availableJoinRules == listOf(JoinRuleItem.PrivateVisibility.Private) }.last()
            assertThat(state.config.visibilityState).isEqualTo(RoomVisibilityState.Private(JoinRuleItem.PrivateVisibility.Private))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - simplified room creation - the first space is selected and the room is open to its members`() = runTest {
        assumeTrue(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        val space = aSpaceRoom()
        val matrixClient = createMatrixClient(
            spaceService = FakeSpaceService(
                editableSpacesResult = { Result.success(listOf(space, aSpaceRoom(roomId = A_ROOM_ID))) }
            ),
        )
        createConfigureRoomPresenter(matrixClient = matrixClient).test {
            val state = consumeItemsUntilPredicate {
                it.config.visibilityState.joinRuleItem == JoinRuleItem.PrivateVisibility.Restricted(space.roomId)
            }.last()
            assertThat(state.showsAccessOptions).isFalse()
            assertThat(state.config.parentSpace).isEqualTo(space)
            assertThat(state.availableJoinRules).containsExactly(JoinRuleItem.PrivateVisibility.Restricted(space.roomId))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - simplified room creation - without a space the room is invite only`() = runTest {
        assumeTrue(LeveragersConfig.HAS_SIMPLIFIED_ROOM_CREATION)
        createConfigureRoomPresenter().test {
            val state = initialState()
            assertThat(state.showsAccessOptions).isFalse()
            assertThat(state.config.parentSpace).isNull()
            assertThat(state.availableJoinRules).containsExactly(JoinRuleItem.PrivateVisibility.Private)
            assertThat(state.config.visibilityState).isEqualTo(RoomVisibilityState.Private(JoinRuleItem.PrivateVisibility.Private))
        }
    }

    @Test
    fun `present - requires a space - create waits for the spaces and does nothing without one`() = runTest {
        assumeTrue(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val createRoomResult = lambdaRecorder<CreateRoomParameters, Result<RoomId>> { Result.success(A_ROOM_ID) }
        val matrixClient = createMatrixClient().apply { this.createRoomResult = createRoomResult }
        createConfigureRoomPresenter(matrixClient = matrixClient).test {
            val loadingState = awaitItem()
            assertThat(loadingState.requiresSpace).isTrue()
            assertThat(loadingState.isLoadingSpaces).isTrue()
            assertThat(loadingState.hasNoSpaceToCreateIn).isFalse()

            val loadedState = consumeItemsUntilPredicate { !it.isLoadingSpaces }.last()
            assertThat(loadedState.hasNoSpaceToCreateIn).isTrue()
            loadedState.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            val namedState = consumeItemsUntilPredicate { it.config.roomName == A_ROOM_NAME }.last()
            assertThat(namedState.isValid).isFalse()

            namedState.eventSink(ConfigureRoomEvent.CreateRoom)
            advanceUntilIdle()
            createRoomResult.assertions().isNeverCalled()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - requires a space - the room is added to its space after two failures`() = runTest {
        assumeTrue(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val space = aSpaceRoom()
        var attempts = 0
        val addChildToSpaceResult = lambdaRecorder<RoomId, RoomId, Result<Unit>> { _, _ ->
            attempts++
            if (attempts < 3) Result.failure(AN_EXCEPTION) else Result.success(Unit)
        }
        val matrixClient = createMatrixClient(
            spaceService = FakeSpaceService(
                editableSpacesResult = { Result.success(listOf(space)) },
                addChildToSpaceResult = addChildToSpaceResult,
            ),
        ).apply {
            getRoomInfoFlowLambda = { MutableStateFlow(Optional.of(aRoomInfo(roomPowerLevels = aRoomPowerLevels()))) }
        }
        createConfigureRoomPresenter(matrixClient = matrixClient).test {
            val state = consumeItemsUntilPredicate { it.config.parentSpace == space && !it.isLoadingSpaces }.last()
            state.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            val namedState = consumeItemsUntilPredicate { it.config.roomName == A_ROOM_NAME }.last()
            assertThat(namedState.isValid).isTrue()

            namedState.eventSink(ConfigureRoomEvent.CreateRoom)
            val finalState = consumeItemsUntilPredicate { it.createRoomAction.isSuccess() || it.createRoomAction.isFailure() }.last()
            assertThat(finalState.createRoomAction.dataOrNull()).isEqualTo(A_ROOM_ID)
            addChildToSpaceResult.assertions().isCalledExactly(3)
        }
    }

    @Test
    fun `present - requires a space - a room that can't be added to its space is left`() = runTest {
        assumeTrue(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val space = aSpaceRoom()
        val addChildToSpaceResult = lambdaRecorder<RoomId, RoomId, Result<Unit>> { _, _ -> Result.failure(AN_EXCEPTION) }
        val steps = mutableListOf<String>()
        val removeChildFromSpaceResult = lambdaRecorder<RoomId, RoomId, Result<Unit>> { _, _ ->
            steps.add("remove")
            Result.success(Unit)
        }
        val leaveRoomLambda = lambdaRecorder<Result<Unit>> {
            steps.add("leave")
            Result.success(Unit)
        }
        val matrixClient = createMatrixClient(
            spaceService = FakeSpaceService(
                editableSpacesResult = { Result.success(listOf(space)) },
                addChildToSpaceResult = addChildToSpaceResult,
                removeChildFromSpaceResult = removeChildFromSpaceResult,
            ),
        ).apply {
            // The power levels never arrive: the attempts go ahead anyway.
            getRoomInfoFlowLambda = { MutableStateFlow(Optional.empty()) }
            givenGetRoomResult(A_ROOM_ID, FakeBaseRoom(leaveRoomLambda = leaveRoomLambda))
        }
        createConfigureRoomPresenter(matrixClient = matrixClient).test {
            val state = consumeItemsUntilPredicate { it.config.parentSpace == space && !it.isLoadingSpaces }.last()
            state.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.config.roomName == A_ROOM_NAME }.last().eventSink(ConfigureRoomEvent.CreateRoom)
            val finalState = consumeItemsUntilPredicate { it.createRoomAction.isSuccess() || it.createRoomAction.isFailure() }.last()
            assertThat(finalState.createRoomAction.errorOrNull()).isInstanceOf(RoomNotAddedToSpaceException::class.java)
            addChildToSpaceResult.assertions().isCalledExactly(3)
            // A failed attempt may still have listed the room in the space: it's taken out of it before being left.
            removeChildFromSpaceResult.assertions().isCalledOnce().with(value(space.roomId), value(A_ROOM_ID))
            leaveRoomLambda.assertions().isCalledOnce()
            assertThat(steps).containsExactly("remove", "leave").inOrder()
        }
    }

    @Test
    fun `present - requires a space - spaces that couldn't be loaded can be loaded again`() = runTest {
        assumeTrue(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val space = aSpaceRoom()
        var loadCount = 0
        val matrixClient = createMatrixClient(
            spaceService = FakeSpaceService(
                editableSpacesResult = {
                    loadCount++
                    if (loadCount == 1) Result.failure(AN_EXCEPTION) else Result.success(listOf(space))
                },
            ),
        )
        createConfigureRoomPresenter(matrixClient = matrixClient).test {
            val failedState = consumeItemsUntilPredicate { !it.isLoadingSpaces }.last()
            assertThat(failedState.hasFailedToLoadSpaces).isTrue()
            assertThat(failedState.hasNoSpaceToCreateIn).isTrue()

            failedState.eventSink(ConfigureRoomEvent.ReloadSpaces)
            val loadedState = consumeItemsUntilPredicate { !it.isLoadingSpaces && it.config.parentSpace == space }.last()
            assertThat(loadedState.hasFailedToLoadSpaces).isFalse()
            assertThat(loadedState.hasNoSpaceToCreateIn).isFalse()
            assertThat(loadCount).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - agents - the main agent is chosen by default and sent with the room`() = runTest {
        val addRoomToSpaceResult = lambdaRecorder<RoomId, RoomId, AgentChoice, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        testCreationWithAgents(addRoomToSpaceResult = addRoomToSpaceResult) { state ->
            assertThat(state.agentChoice!!.choice).isEqualTo(AgentChoice.Existing("main"))
            assertThat(state.isValid).isFalse()
            state.topic.setTextAndPlaceCursorAtEnd("A topic typed before the list came")
            state.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.isValid }.last().eventSink(ConfigureRoomEvent.CreateRoom)
            assertThat(awaitCreation().createRoomAction.dataOrNull()).isEqualTo(A_ROOM_ID)
            addRoomToSpaceResult.assertions().isCalledOnce().with(value(A_SPACE_ID), value(A_ROOM_ID), value(AgentChoice.Existing("main")))
            assertThat(createdRooms.single().name).isEqualTo(A_ROOM_NAME)
            assertThat(createdRooms.single().topic).isNull()
        }
    }

    @Test
    fun `present - agents - another agent can be chosen, the room still needs a name`() = runTest {
        val addRoomToSpaceResult = lambdaRecorder<RoomId, RoomId, AgentChoice, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        testCreationWithAgents(addRoomToSpaceResult = addRoomToSpaceResult) { state ->
            state.eventSink(ConfigureRoomEvent.ChooseAgent(AgentChoice.Existing("hibiki")))
            assertThat(consumeItemsUntilPredicate { it.agentChoice?.choice == AgentChoice.Existing("hibiki") }.last().isValid).isFalse()
            state.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.isValid }.last().eventSink(ConfigureRoomEvent.CreateRoom)
            awaitCreation()
            addRoomToSpaceResult.assertions().isCalledOnce().with(value(A_SPACE_ID), value(A_ROOM_ID), value(AgentChoice.Existing("hibiki")))
        }
    }

    @Test
    fun `present - agents - the room of a new agent can go without a name`() = runTest {
        val addRoomToSpaceResult = lambdaRecorder<RoomId, RoomId, AgentChoice, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        testCreationWithAgents(addRoomToSpaceResult = addRoomToSpaceResult) { state ->
            state.eventSink(ConfigureRoomEvent.ChooseAgent(AgentChoice.New()))
            consumeItemsUntilPredicate { it.isValid }.last().eventSink(ConfigureRoomEvent.CreateRoom)
            awaitCreation()
            addRoomToSpaceResult.assertions().isCalledOnce().with(value(A_SPACE_ID), value(A_ROOM_ID), value(AgentChoice.New(isUnnamed = true)))
            assertThat(createdRooms.single().name).isEqualTo("New agent")
        }
    }

    @Test
    fun `present - agents - the room of a new agent keeps the name given`() = runTest {
        val addRoomToSpaceResult = lambdaRecorder<RoomId, RoomId, AgentChoice, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        testCreationWithAgents(addRoomToSpaceResult = addRoomToSpaceResult) { state ->
            state.eventSink(ConfigureRoomEvent.ChooseAgent(AgentChoice.New()))
            state.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.config.roomName == A_ROOM_NAME && it.isValid }.last().eventSink(ConfigureRoomEvent.CreateRoom)
            awaitCreation()
            addRoomToSpaceResult.assertions().isCalledOnce().with(value(A_SPACE_ID), value(A_ROOM_ID), value(AgentChoice.New(isUnnamed = false)))
            assertThat(createdRooms.single().name).isEqualTo(A_ROOM_NAME)
        }
    }

    @Test
    fun `present - agents - with a single agent, the room of a new one is created at once`() = runTest {
        val addRoomToSpaceResult = lambdaRecorder<RoomId, RoomId, AgentChoice, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        testCreationWithAgents(offer = anAgentOffer(others = emptyList()), addRoomToSpaceResult = addRoomToSpaceResult) { state ->
            assertThat(state.agentChoice!!.isSingleAgent).isTrue()
            state.eventSink(ConfigureRoomEvent.CreateRoomForNewAgent)
            awaitCreation()
            addRoomToSpaceResult.assertions().isCalledOnce().with(value(A_SPACE_ID), value(A_ROOM_ID), value(AgentChoice.New(isUnnamed = true)))
        }
    }

    @Test
    fun `present - agents - a room that can't be added to its space with the choice is left`() = runTest {
        val addRoomToSpaceResult = lambdaRecorder<RoomId, RoomId, AgentChoice, Result<Unit>> { _, _, _ -> Result.failure(AN_EXCEPTION) }
        val removeChildFromSpaceResult = lambdaRecorder<RoomId, RoomId, Result<Unit>> { _, _ -> Result.success(Unit) }
        val leaveRoomLambda = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val forgetResult = lambdaRecorder<RoomId, Unit> { }
        testCreationWithAgents(
            addRoomToSpaceResult = addRoomToSpaceResult,
            removeChildFromSpaceResult = removeChildFromSpaceResult,
            leaveRoomLambda = leaveRoomLambda,
            forgetResult = forgetResult,
        ) { state ->
            state.roomName.setTextAndPlaceCursorAtEnd(A_ROOM_NAME)
            consumeItemsUntilPredicate { it.isValid }.last().eventSink(ConfigureRoomEvent.CreateRoom)
            assertThat(awaitCreation().createRoomAction.errorOrNull()).isInstanceOf(RoomNotAddedToSpaceException::class.java)
            addRoomToSpaceResult.assertions().isCalledExactly(3)
            removeChildFromSpaceResult.assertions().isCalledOnce()
            leaveRoomLambda.assertions().isCalledOnce()
            forgetResult.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - agents - the list of the newly chosen space replaces the previous one`() = runTest {
        val otherSpace = aSpaceRoom(roomId = RoomId("!other:example.org"))
        testCreationWithAgents(
            spaces = listOf(aSpaceRoom(roomId = A_SPACE_ID), otherSpace),
            getOfferResult = { spaceId -> anAgentOffer().takeIf { spaceId == A_SPACE_ID } },
        ) { state ->
            state.eventSink(ConfigureRoomEvent.SetParentSpace(otherSpace))
            assertThat(consumeItemsUntilPredicate { it.config.parentSpace == otherSpace }.last().agentChoice).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private val createdRooms = mutableListOf<CreateRoomParameters>()

    private suspend fun TurbineTestContext<ConfigureRoomState>.awaitCreation(): ConfigureRoomState =
        consumeItemsUntilPredicate { it.createRoomAction.isSuccess() || it.createRoomAction.isFailure() }.last()

    /** Leveragers: a screen on which the agents are listed. `addChildToSpace` fails the test if it's called. */
    private suspend fun TestScope.testCreationWithAgents(
        offer: AgentOffer = anAgentOffer(),
        spaces: List<SpaceRoom> = listOf(aSpaceRoom(roomId = A_SPACE_ID)),
        getOfferResult: (RoomId) -> AgentOffer? = { offer },
        addRoomToSpaceResult: (RoomId, RoomId, AgentChoice) -> Result<Unit> = { _, _, _ -> lambdaError() },
        removeChildFromSpaceResult: (RoomId, RoomId) -> Result<Unit> = { _, _ -> lambdaError() },
        leaveRoomLambda: () -> Result<Unit> = { lambdaError() },
        forgetResult: (RoomId) -> Unit = { lambdaError() },
        validate: suspend TurbineTestContext<ConfigureRoomState>.(ConfigureRoomState) -> Unit,
    ) {
        assumeTrue(LeveragersConfig.REQUIRES_A_SPACE_FOR_NEW_ROOMS)
        val fakeClient = createMatrixClient(
            spaceService = FakeSpaceService(
                editableSpacesResult = { Result.success(spaces) },
                removeChildFromSpaceResult = removeChildFromSpaceResult,
            ),
        ).apply {
            getRoomInfoFlowLambda = { MutableStateFlow(Optional.of(aRoomInfo(roomPowerLevels = aRoomPowerLevels()))) }
            givenGetRoomResult(A_ROOM_ID, FakeBaseRoom(leaveRoomLambda = leaveRoomLambda))
        }
        val matrixClient = object : MatrixClient by fakeClient {
            override suspend fun createRoom(createRoomParams: CreateRoomParameters): Result<RoomId> {
                createdRooms.add(createRoomParams)
                return Result.success(A_ROOM_ID)
            }
        }
        createConfigureRoomPresenter(
            matrixClient = matrixClient,
            roomAgentService = FakeRoomAgentService(
                getOfferResult = getOfferResult,
                addRoomToSpaceResult = addRoomToSpaceResult,
                forgetResult = forgetResult,
                createdRoomIds = setOf(A_ROOM_ID),
            ),
        ).test {
            validate(consumeItemsUntilPredicate { it.agentChoice != null && !it.isLoadingSpaces }.last())
        }
    }

    private fun aRoomPowerLevels() = RoomPowerLevels(
        RoomPowerLevelsValues(
            ban = 0,
            invite = 0,
            kick = 0,
            eventsDefault = 0,
            stateDefault = 0,
            redactEvents = 0,
            roomName = 0,
            roomAvatar = 0,
            roomTopic = 0,
            spaceChild = 0,
            beacon = 0,
            beaconInfo = 0,
        ),
        users = persistentMapOf(),
    )

    private suspend fun TurbineTestContext<ConfigureRoomState>.initialState(): ConfigureRoomState {
        skipItems(1)
        return awaitItem()
    }

    private fun createMatrixClient(
        isAliasAvailable: Boolean = true,
        spaceService: FakeSpaceService = FakeSpaceService(
            editableSpacesResult = { Result.success(emptyList()) }
        ),
    ) = FakeMatrixClient(
        userIdServerNameLambda = { "matrix.org" },
        resolveRoomAliasResult = {
            val resolvedRoomAlias = if (isAliasAvailable) {
                Optional.empty()
            } else {
                Optional.of(ResolvedRoomAlias(A_ROOM_ID, emptyList()))
            }
            Result.success(resolvedRoomAlias)
        },
        spaceService = spaceService,
    )

    private fun createConfigureRoomPresenter(
        isSpace: Boolean = false,
        initialParenSpaceId: RoomId? = null,
        roomAliasHelper: RoomAliasHelper = FakeRoomAliasHelper(),
        dataStore: CreateRoomConfigStore = CreateRoomConfigStore(roomAliasHelper),
        matrixClient: MatrixClient = createMatrixClient(),
        pickerProvider: PickerProvider = FakePickerProvider(),
        mediaPreProcessor: MediaPreProcessor = FakeMediaPreProcessor(),
        outgoingFiles: OutgoingFiles = OutgoingFiles(temporaryFolder.root),
        temporaryUriDeleter: TemporaryUriDeleter = FakeTemporaryUriDeleter {},
        analyticsService: AnalyticsService = FakeAnalyticsService(),
        permissionsPresenter: PermissionsPresenter = FakePermissionsPresenter(),
        isKnockFeatureEnabled: Boolean = true,
        mediaOptimizationConfigProvider: FakeMediaOptimizationConfigProvider = FakeMediaOptimizationConfigProvider(),
        sessionEnterpriseService: FakeSessionEnterpriseService = FakeSessionEnterpriseService(
            isEncryptionDisabledResult = { false },
            arePublicRoomsDisabledResult = { false },
        ),
        roomAgentService: RoomAgentService = FakeRoomAgentService(),
    ) = ConfigureRoomPresenter(
        isSpace = isSpace,
        initialParentSpaceId = initialParenSpaceId,
        dataStore = dataStore,
        matrixClient = matrixClient,
        mediaPickerProvider = pickerProvider,
        mediaPreProcessor = mediaPreProcessor,
        outgoingFiles = outgoingFiles,
        temporaryUriDeleter = temporaryUriDeleter,
        analyticsService = analyticsService,
        permissionsPresenterFactory = FakePermissionsPresenterFactory(permissionsPresenter),
        roomAliasHelper = roomAliasHelper,
        featureFlagService = FakeFeatureFlagService(
            mapOf(FeatureFlags.Knock.key to isKnockFeatureEnabled)
        ),
        mediaOptimizationConfigProvider = mediaOptimizationConfigProvider,
        sessionEnterpriseService = sessionEnterpriseService,
        roomAgentService = roomAgentService,
        stringProvider = FakeStringProvider(defaultResult = "New agent"),
    )
}
