import org.gradle.api.Project

// The build's version, set by CI from .github/scripts/version.sh (CalVer YY.M.N). Local
// builds are 1.0.0 on the dev channel: below every release, and a version jpackage takes
// (macOS refuses a 0 major).

/** The app version, `YY.M.N`. */
val Project.loakVersion: String get() = env("LOAK_VERSION") ?: "1.0.0"

/** The integer build number: Android versionCode, iOS CFBundleVersion. */
val Project.loakVersionCode: Int get() = env("LOAK_VERSION_CODE")?.toInt() ?: 1

/** `stable`, `nightly` or `dev`. */
val Project.loakChannel: String get() = env("LOAK_CHANNEL") ?: "dev"

private fun Project.env(name: String): String? =
	providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
