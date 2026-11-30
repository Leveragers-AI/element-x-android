/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.login.impl.screens.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.appconfig.FrontDoorConfig
import io.element.android.appconfig.LeveragersConfig
import io.element.android.appconfig.OnBoardingConfig
import io.element.android.features.enterprise.api.EnterpriseService
import io.element.android.features.login.api.LoginParams
import io.element.android.features.login.impl.accesscontrol.DefaultAccountProviderAccessControl
import io.element.android.features.login.impl.accountprovider.AccountProviderDataSource
import io.element.android.features.login.impl.frontdoor.FrontDoorLookup
import io.element.android.features.login.impl.frontdoor.FrontDoorResult
import io.element.android.features.login.impl.frontdoor.LastEmailStore
import io.element.android.features.login.impl.login.LoginModeEvent
import io.element.android.features.login.impl.login.LoginModeState
import io.element.android.features.rageshake.api.RageshakeFeatureAvailability
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.core.meta.BuildType
import io.element.android.libraries.matrix.api.accountprovider.AccountProvider
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.ui.utils.MultipleTapToUnlock
import kotlinx.coroutines.launch
import timber.log.Timber

@AssistedInject
class OnBoardingPresenter(
    @Assisted private val params: OnBoardingNode.Params,
    private val buildMeta: BuildMeta,
    private val enterpriseService: EnterpriseService,
    private val defaultAccountProviderAccessControl: DefaultAccountProviderAccessControl,
    private val rageshakeFeatureAvailability: RageshakeFeatureAvailability,
    private val loginModePresenter: Presenter<LoginModeState>,
    private val onBoardingLogoResIdProvider: OnBoardingLogoResIdProvider,
    private val sessionStore: SessionStore,
    private val accountProviderDataSource: AccountProviderDataSource,
    private val frontDoorLookup: FrontDoorLookup,
    private val lastEmailStore: LastEmailStore,
) : Presenter<OnBoardingState> {
    @AssistedFactory
    interface Factory {
        fun create(
            params: OnBoardingNode.Params,
        ): OnBoardingPresenter
    }

    private val multipleTapToUnlock = MultipleTapToUnlock()

    @Composable
    override fun present(): OnBoardingState {
        val localCoroutineScope = rememberCoroutineScope()
        val canConnectToAnyAccountProvider = remember {
            enterpriseService.canConnectToAnyAccountProvider()
        }
        val forcedAccountProvider = remember {
            // If accountProviderAllowList() returns a singleton list, and the user is not free to use another
            // account provider, this is the default account provider.
            // In this case, the user can sign in using this homeserver, or use QrCode login
            if (canConnectToAnyAccountProvider) {
                null
            } else {
                enterpriseService.accountProviderAllowList().singleOrNull()
            }
        }
        val mustChooseAccountProvider = remember {
            !canConnectToAnyAccountProvider && enterpriseService.accountProviderAllowList().size > 1
        }
        val linkAccountProvider by produceState<AccountProvider?>(initialValue = null) {
            // Account provider from the link, if allowed by the enterprise service
            value = params.accountProvider
                ?.let { AccountProvider.Generic(it) }
                ?.takeIf {
                    try {
                        defaultAccountProviderAccessControl.assertIsAllowedToConnectToAccountProvider(it)
                        true
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to check account provider from link, assuming not allowed")
                        false
                    }
                }
        }
        val defaultAccountProvider = remember(linkAccountProvider) {
            // If there is a forced account provider, this is the default account provider
            // Else use the account provider passed in the params if any and if allowed
            forcedAccountProvider ?: linkAccountProvider
        }
        val canLoginWithQrCode by produceState(initialValue = false, linkAccountProvider) {
            value = linkAccountProvider == null
        }
        val canReportBug by remember { rageshakeFeatureAvailability.isAvailable() }.collectAsState(false)
        var showReportBug by rememberSaveable { mutableStateOf(false) }
        val onBoardingLogoResId = remember {
            onBoardingLogoResIdProvider.get()
        }
        val isAddingAccount by produceState(initialValue = false) {
            // We are adding an account if there is at least one session already stored
            value = sessionStore.numberOfSessions() > 0
        }

        val loginModeState = loginModePresenter.present()

        // Leveragers: the email field (LeveragersConfig.SIGNS_IN_WITH_EMAIL), pre-filled with the last address sent.
        var email by rememberSaveable { mutableStateOf("") }
        var emailError by remember { mutableStateOf<EmailSignInError?>(null) }
        var isLookingUp by remember { mutableStateOf(false) }
        if (LeveragersConfig.SIGNS_IN_WITH_EMAIL) {
            LaunchedEffect(Unit) {
                val lastEmail = lastEmailStore.get()
                if (lastEmail != null && email.isEmpty()) {
                    email = lastEmail
                }
            }
        }

        // Leveragers: the front door gives the chat server of the address, then sign-in starts as from a sign-in
        // link (LoginParams): on that server, with the address as login hint. An input without "@" is a username:
        // the pro server, without a login hint (the chat page asks for the username). Never the pro server on a
        // failure.
        fun submitEmail() = localCoroutineScope.launch {
            isLookingUp = true
            emailError = null
            val trimmedEmail = email.trim()
            val loginParams = when (val result = frontDoorLookup.lookup(trimmedEmail)) {
                is FrontDoorResult.Server -> LoginParams(accountProvider = result.serverName, loginHint = trimmedEmail)
                FrontDoorResult.Username -> LoginParams(accountProvider = FrontDoorConfig.PRO_SERVER, loginHint = null)
                FrontDoorResult.InvalidEmail -> {
                    emailError = EmailSignInError.InvalidEmail
                    null
                }
                FrontDoorResult.Unreachable -> {
                    emailError = EmailSignInError.FrontDoorUnreachable
                    null
                }
            }
            if (loginParams != null) {
                val accountProvider = AccountProvider.Generic(loginParams.accountProvider)
                if (enterpriseService.isAllowedToConnectToAccountProvider(accountProvider)) {
                    lastEmailStore.set(trimmedEmail)
                    accountProviderDataSource.setAccountProvider(accountProvider)
                    loginModeState.eventSink(
                        LoginModeEvent.Submit(
                            isAccountCreation = false,
                            homeserverUrl = accountProvider.serverNameOrBaseUrl(),
                            resolvedHomeserverUrl = null,
                            loginHint = loginParams.loginHint,
                        )
                    )
                } else {
                    emailError = EmailSignInError.FrontDoorUnreachable
                }
            }
            isLookingUp = false
        }

        fun handleEvent(event: OnBoardingEvent) {
            when (event) {
                is OnBoardingEvent.OnSignIn -> localCoroutineScope.launch {
                    // Ensure that the current account provider is set
                    accountProviderDataSource.setAccountProvider(event.defaultAccountProvider)
                    loginModeState.eventSink(
                        LoginModeEvent.Submit(
                            isAccountCreation = false,
                            homeserverUrl = event.defaultAccountProvider.serverNameOrBaseUrl(),
                            resolvedHomeserverUrl = null,
                            loginHint = params.loginHint?.takeIf { forcedAccountProvider == null },
                        )
                    )
                }
                OnBoardingEvent.ClearError -> loginModeState.eventSink(LoginModeEvent.ClearError)
                is OnBoardingEvent.SetEmail -> {
                    email = event.email
                    emailError = null
                }
                OnBoardingEvent.SubmitEmail -> if (!isLookingUp) {
                    submitEmail()
                }
                OnBoardingEvent.OnVersionClick -> {
                    if (canReportBug) {
                        if (multipleTapToUnlock.unlock(localCoroutineScope)) {
                            showReportBug = true
                        }
                    }
                }
            }
        }

        // Leveragers: open the sign-in page by itself, once, when no account is signed in yet.
        var hasOpenedSignInAutomatically by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (LeveragersConfig.OPENS_SIGN_IN_AUTOMATICALLY &&
                !hasOpenedSignInAutomatically &&
                forcedAccountProvider != null &&
                sessionStore.numberOfSessions() == 0
            ) {
                hasOpenedSignInAutomatically = true
                handleEvent(OnBoardingEvent.OnSignIn(forcedAccountProvider))
            }
        }

        return OnBoardingState(
            isAddingAccount = isAddingAccount,
            showBackButton = params.showBackButton,
            showDeveloperSettings = buildMeta.buildType != BuildType.RELEASE,
            productionApplicationName = buildMeta.productionApplicationName,
            defaultAccountProvider = defaultAccountProvider,
            mustChooseAccountProvider = mustChooseAccountProvider,
            canLoginWithQrCode = canLoginWithQrCode && OnBoardingConfig.CAN_LOGIN_WITH_QR_CODE,
            canCreateAccount = defaultAccountProvider == null && canConnectToAnyAccountProvider && OnBoardingConfig.CAN_CREATE_ACCOUNT,
            canReportBug = canReportBug && showReportBug,
            loginModeState = loginModeState,
            version = buildMeta.versionName,
            onBoardingLogoResId = onBoardingLogoResId,
            emailSignIn = if (LeveragersConfig.SIGNS_IN_WITH_EMAIL) {
                EmailSignInState(
                    email = email,
                    error = emailError,
                    isLookingUp = isLookingUp,
                )
            } else {
                null
            },
            eventSink = ::handleEvent,
        )
    }
}
