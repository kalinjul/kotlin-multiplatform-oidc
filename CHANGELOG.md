# Changelog

## Unreleased

### Breaking changes

- Removed the `preferencesFactory` constructor parameter from `WebCodeAuthFlowFactory`,
  `JvmCodeAuthFlowFactory` and `IosCodeAuthFlowFactory`. This fixes the Kotlin 2.5
  compiler warning when calling the constructors without a direct dependency on
  `oidc-preferences`. Remove any explicit `preferencesFactory` argument and recompile
  against the new version, even if you used the default value. You can drop the
  `oidc-preferences` dependency if you added it only to work around
  [#201](https://github.com/kalinjul/kotlin-multiplatform-oidc/issues/201).
  [PR #202](https://github.com/kalinjul/kotlin-multiplatform-oidc/pull/202)
