package org.publicvalue.multiplatform.oidc.appsupport

import kotlinx.browser.window
import org.publicvalue.multiplatform.oidc.ExperimentalOpenIdConnect
import org.publicvalue.multiplatform.oidc.OpenIdConnectClient
import org.publicvalue.multiplatform.oidc.flows.CodeAuthFlowFactory
import org.publicvalue.multiplatform.oidc.flows.EndSessionFlow
import org.publicvalue.multiplatform.oidc.preferences.Preferences
import org.publicvalue.multiplatform.oidc.preferences.PreferencesFactory

@ExperimentalOpenIdConnect
class WebCodeAuthFlowFactory(
    private val windowTarget: String = "",
    private val windowFeatures: String = "width=1000,height=800,resizable=yes,scrollbars=yes",
    private val redirectOrigin: String = window.location.origin,
) : CodeAuthFlowFactory {
    private val preferencesFactory = PreferencesFactory()

    override fun createAuthFlow(client: OpenIdConnectClient): PlatformCodeAuthFlow {
        val preferences = preferencesFactory.create()
        val webFlow = createWebFlow(preferences)
        return PlatformCodeAuthFlow(
            client = client,
            preferences = preferences,
            webFlow = webFlow
        )
    }

    override fun createEndSessionFlow(client: OpenIdConnectClient): EndSessionFlow {
        val preferences = preferencesFactory.create()
        val webFlow = createWebFlow(preferences)
        return PlatformEndSessionFlow(
            client = client,
            preferences = preferences,
            webFlow = webFlow
        )
    }
    private fun createWebFlow(preferences: Preferences): WebPopupFlow {
        return WebPopupFlow(windowTarget, windowFeatures, redirectOrigin, preferences)
    }
}