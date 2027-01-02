package org.publicvalue.multiplatform.oidc

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.publicvalue.multiplatform.oidc.flows.continueLogin
import org.publicvalue.multiplatform.oidc.types.remote.ErrorResponse
import kotlin.io.encoding.Base64
import kotlin.test.*

class OAuthProtocolTest {
    private val redirect = "app://callback"
    private val tokenEndpoint = "https://issuer.example/token"

    private fun protocolTest(
        body: () -> String = { """{"access_token":"access","token_type":"Bearer","refresh_token":"new","extra":true}""" },
        oidc: Boolean = false,
        status: HttpStatusCode = HttpStatusCode.OK,
        test: suspend MockEngine.(OpenIdConnectClient) -> Unit
    ) = runTest {
        val engine = MockEngine {
            respond(body(), status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val http = HttpClient(engine) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                })
            }
        }
        val config = OpenIdConnectClientConfig(
            endpoints = Endpoints(
                authorizationEndpoint = "https://issuer.example/authorize",
                tokenEndpoint = tokenEndpoint
            ),
            clientId = "public-client",
            redirectUri = redirect,
            scope = if (oidc) "openid" else "read write",
            disableNonce = !oidc
        )
        try {
            engine.test(DefaultOpenIdConnectClient(http, config))
        } finally {
            http.close()
            engine.close()
        }
    }

    private suspend fun MockEngine.tokenForm(): Parameters {
        val request = requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals(tokenEndpoint, request.url.toString())
        assertEquals(ContentType.Application.FormUrlEncoded, request.body.contentType?.withoutParameters())
        val form = parseQueryString(request.body.toByteArray().decodeToString())
        assertEquals("public-client", form["client_id"])
        assertFalse("client_secret" in form)
        return form
    }

    @Test
    fun authorizationCodeWithS256() = protocolTest { client ->
        val request = client.createAuthorizationCodeRequest()
        val query = request.url.parameters
        assertEquals("code", query["response_type"])
        assertEquals("public-client", query["client_id"])
        assertEquals("read write", query["scope"])
        assertEquals(redirect, query["redirect_uri"])
        assertTrue(request.state.isNotBlank())
        assertEquals(request.state, query["state"])
        assertEquals("S256", query["code_challenge_method"])
        assertFalse("code_verifier" in query)

        val response = client.continueLogin(
            request, Url("$redirect?code=a%2Bb%26c%3D&state=${request.state}&unknown=1")
        )
        assertEquals("access", response.access_token)
        val form = tokenForm()
        assertEquals("authorization_code", form["grant_type"])
        assertEquals("a+b&c=", form["code"])
        assertEquals(redirect, form["redirect_uri"])
        val verifier = assertNotNull(form["code_verifier"])
        assertTrue(verifier.matches(Regex("[A-Za-z0-9._~-]{43,128}")))
        assertEquals(verifier.s256().encodeForPKCE(), query["code_challenge"])
    }

    @Test
    fun freshStateAndVerifierPerRequest() = protocolTest { client ->
        val first = client.createAuthorizationCodeRequest()
        val second = client.createAuthorizationCodeRequest()
        assertNotEquals(first.state, second.state)
        assertNotEquals(first.pkce.codeVerifier, second.pkce.codeVerifier)
    }

    @Test
    fun rejectsMissingState() = protocolTest { client ->
        assertFailsWith<OpenIdConnectException.AuthenticationFailure> {
            client.continueLogin(client.createAuthorizationCodeRequest(), Url("$redirect?code=test"))
        }
        assertTrue(requestHistory.isEmpty())
    }

    @Test
    fun rejectsWrongState() = protocolTest { client ->
        assertFailsWith<OpenIdConnectException.AuthenticationFailure> {
            client.continueLogin(client.createAuthorizationCodeRequest(), Url("$redirect?code=test&state=wrong"))
        }
        assertTrue(requestHistory.isEmpty())
    }

    @Test
    fun refreshWithReplacementToken() = protocolTest { client ->
        val response = client.refreshToken("old+&=")
        val form = tokenForm()
        assertEquals("refresh_token", form["grant_type"])
        assertEquals("old+&=", form["refresh_token"])
        assertEquals("new", response.refresh_token)
    }

    @Test
    fun invalidGrant() = protocolTest(
        body = { """{"error":"invalid_grant","error_description":"Expired"}""" },
        status = HttpStatusCode.BadRequest
    ) { client ->
        val failure = assertFailsWith<OpenIdConnectException.UnsuccessfulTokenRequest> {
            client.refreshToken("expired")
        }
        assertEquals(HttpStatusCode.BadRequest, failure.statusCode)
        assertEquals(ErrorResponse.Error.invalid_grant, failure.errorResponse?.error)
        assertEquals("Expired", failure.errorResponse?.error_description)
    }

    private fun rejectedTokenResponse(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        protocolTest(body = { body }, status = status) { client ->
            val failure = assertFailsWith<OpenIdConnectException.UnsuccessfulTokenRequest> {
                client.exchangeToken(client.createAuthorizationCodeRequest(), "test")
            }
            assertEquals(status, failure.statusCode)
            assertNull(failure.errorResponse)
        }

    @Test
    fun rejectsMalformedJson() = rejectedTokenResponse("{")

    @Test
    fun rejectsMissingAccessToken() = rejectedTokenResponse("""{"token_type":"Bearer"}""")

    @Test
    fun rejectsNonJsonErrorBody() = rejectedTokenResponse("Bad gateway", HttpStatusCode.BadGateway)

    private fun authorizationError(error: String) = protocolTest { client ->
        val request = client.createAuthorizationCodeRequest()
        val failure = assertFailsWith<OpenIdConnectException.AuthenticationFailure> {
            client.continueLogin(request, Url("$redirect?error=$error&state=${request.state}"))
        }
        assertEquals(error, failure.message)
        assertTrue(requestHistory.isEmpty())
    }

    @Test
    fun rejectsAccessDenied() = authorizationError("access_denied")

    @Test
    fun rejectsInvalidScope() = authorizationError("invalid_scope")

    // Only the claims are under test. The mock ID token has no signature.
    private fun nonceTest(matches: Boolean, returnedNonce: (String) -> String?): TestResult {
        var response = ""
        return protocolTest(oidc = true, body = { response }) { client ->
            val request = client.createAuthorizationCodeRequest()
            val nonce = assertNotNull(request.url.parameters["nonce"])
            assertTrue(nonce.isNotBlank())
            val claims = returnedNonce(nonce)?.let { """{"nonce":"$it"}""" } ?: "{}"
            val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            val header = base64.encode("""{"alg":"none"}""".encodeToByteArray())
            val payload = base64.encode(claims.encodeToByteArray())
            response = """{"access_token":"access","token_type":"Bearer","id_token":"$header.$payload."}"""
            val callback = Url("$redirect?code=test&state=${request.state}")
            if (matches) {
                assertEquals("access", client.continueLogin(request, callback).access_token)
            } else {
                val failure = assertFailsWith<OpenIdConnectException.AuthenticationFailure> {
                    client.continueLogin(request, callback)
                }
                assertEquals("Invalid nonce", failure.message)
            }
            assertEquals(1, requestHistory.size)
        }
    }

    @Test
    fun rejectsMissingNonce() = nonceTest(matches = false) { null }

    @Test
    fun rejectsWrongNonce() = nonceTest(matches = false) { "wrong" }

    @Test
    fun acceptsMatchingNonce() = nonceTest(matches = true) { it }
}
