# OAuth and OpenID Connect protocol test coverage

[OAuthProtocolTest](oidc-core/src/commonTest/kotlin/org/publicvalue/multiplatform/oidc/OAuthProtocolTest.kt) exercises a public client with a fixed redirect URI and S256 PKCE. Ktor MockEngine records outgoing requests and returns scripted responses. The fixture uses an injected JSON client with unknown fields enabled and enables nonces only for the OpenID Connect tests.

Each row describes specific assertions, not full coverage of the cited section.

| Specification | Client behavior checked | Test |
| --- | --- | --- |
| [RFC 6749 §4.1.1](https://www.rfc-editor.org/rfc/rfc6749#section-4.1.1) | Authorization URL carries response type code, client ID, space-separated scopes, redirect URI and nonempty state | `authorizationCodeWithS256` |
| [RFC 6749 §4.1.2](https://www.rfc-editor.org/rfc/rfc6749#section-4.1.2) | Matching state permits exchange, unknown callback fields are ignored and reserved characters in the code survive the round trip | `authorizationCodeWithS256` |
| [RFC 6749 §10.12](https://www.rfc-editor.org/rfc/rfc6749#section-10.12) | Two requests have distinct states. Missing or incorrect state fails before any HTTP request | `freshStateAndVerifierPerRequest`, `rejectsMissingState`, `rejectsWrongState` |
| [RFC 6749 §4.1.3](https://www.rfc-editor.org/rfc/rfc6749#section-4.1.3) | Single form POST to the token endpoint with grant type, code, same redirect URI and public client ID, without a client secret field | `authorizationCodeWithS256` |
| [RFC 6749 §5.1](https://www.rfc-editor.org/rfc/rfc6749#section-5.1) | Reads the access token despite an unknown JSON field | `authorizationCodeWithS256` |
| [RFC 6749 §5.2](https://www.rfc-editor.org/rfc/rfc6749#section-5.2) | Preserves HTTP 400, invalid_grant and its description | `invalidGrant` |
| [RFC 6749 §6](https://www.rfc-editor.org/rfc/rfc6749#section-6) | Form POST carries refresh grant and original token including reserved characters. Response exposes the replacement token | `refreshWithReplacementToken` |
| [RFC 7636 §§4.1–4.5](https://www.rfc-editor.org/rfc/rfc7636#section-4.1) | Distinct verifiers, allowed length and alphabet, S256 challenge matches submitted verifier, no verifier query parameter | `freshStateAndVerifierPerRequest`, `authorizationCodeWithS256` |
| [RFC 7636 Appendix B](https://www.rfc-editor.org/rfc/rfc7636#appendix-B) | Known S256 digest and base64url challenge | [PKCETest.testExamples]($(git ls-files '*PKCETest.kt')) |
| [RFC 6749 §4.1.2.1](https://www.rfc-editor.org/rfc/rfc6749#section-4.1.2.1) | Redirect errors preserve the error code in the authentication failure and prevent any token request | `rejectsAccessDenied`, `rejectsInvalidScope` |
| [RFC 6749 §5.1](https://www.rfc-editor.org/rfc/rfc6749#section-5.1) | Rejects HTTP 200 responses with truncated JSON or no access_token | `rejectsMalformedJson`, `rejectsMissingAccessToken` |
| [RFC 6749 §5.2](https://www.rfc-editor.org/rfc/rfc6749#section-5.2) (robustness) | Preserves HTTP 502 without reporting a structured OAuth error when the gateway body is not JSON | `rejectsNonJsonErrorBody` |
| [OpenID Connect Core §3.1.3.7](https://openid.net/specs/openid-connect-core-1_0.html#IDTokenValidation) | Sends a nonempty nonce with openid scope. After one token exchange, rejects a missing or different nonce claim and accepts the matching value | `rejectsMissingNonce`, `rejectsWrongNonce`, `acceptsMatchingNonce` |

## Running locally

From the repository root, run `./gradlew :oidc-core:jvmTest :oidc-crypto:jvmTest`. Both suites live in commonTest and require no live provider.

## Remaining gaps

The tests do not establish randomness quality, provider enforcement of PKCE, browser redirect handling or persistence of rotated tokens. The nonce tests use unsigned mock ID tokens to isolate claim comparison. Signature, issuer, audience and expiration validation remain outside this matrix, as do confidential clients and revocation.
