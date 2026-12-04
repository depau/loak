import dev.nucleusframework.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
	alias(libs.plugins.kotlinMultiplatform)
	alias(libs.plugins.composeMultiplatform)
	alias(libs.plugins.composeCompiler)
	alias(libs.plugins.nucleus)
}

// The version the Nucleus updater compares with its release manifests, and the installers'
// version: CalVer YY.M.N from CI (LoakVersion.kt), numeric as jpackage and the installer
// formats require. Which updater a build uses comes from its channel (LOAK_CHANNEL).

// Nightly and dev builds install next to the stable app: their own package name (and so
// installer identity, launcher and WM_CLASS) and macOS bundle ID. Nucleus derives the Linux
// deb/rpm package name by lowercasing it (its linux.packageName is never used), so the
// hyphen is what makes it loak-nightly.
val variantSuffix = when (loakChannel) {
	"nightly" -> "Nightly"
	"dev" -> "Dev"
	else -> ""
}
val desktopPackageName = if (variantSuffix.isEmpty()) "Loak" else "Loak-$variantSuffix"
val desktopBundleSuffix = if (variantSuffix.isEmpty()) "" else ".${loakChannel}"
val iconSuffix = if (loakChannel == "stable") "" else "-preview"

kotlin {
	jvm("desktop") {
		compilerOptions {
			jvmTarget.set(JvmTarget.JVM_21)
		}
	}

	sourceSets {
		val desktopMain by getting {
			dependencies {
				implementation(project(":loak"))
				implementation(compose.runtime)
				implementation(compose.foundation)
				implementation(compose.desktop.currentOs)
				implementation(compose.material3)
				implementation(libs.koin.core)
				implementation(libs.ktor.client.okhttp)
				implementation(libs.kotlinx.coroutines.swing)
				implementation(libs.nucleus.application)
				implementation(libs.nucleus.updater.runtime)
				implementation(libs.nucleus.decorated.window.tao)
				implementation(libs.nucleus.menu.macos)
				implementation(libs.cmp.resources)
				implementation(libs.androidx.navigation3.ui) // the back input for trackpad swipes
			}
		}
		val desktopTest by getting {
			dependencies {
				implementation(kotlin("test"))
				implementation(project(":loakUiTest"))
				implementation(libs.nucleus.rodio) // to tell whether the machine has audio output
				implementation(libs.androidx.room3.runtime)
				implementation(libs.bundles.androidx.lifecycle)
				implementation(libs.cmp.ui.test)
				implementation(libs.cmp.ui.test.junit4)
				implementation(libs.cmp.material3.windowSize)
				implementation(libs.ktor.client.mock)
				implementation(libs.kotlinx.coroutines.test)
				implementation(libs.subsonicKotlin)
				implementation(libs.kotlinx.serialization.json)
				implementation(libs.androidx.navigation3.ui)
				implementation(libs.multiplatformSettings)
				implementation(libs.materialKolor) // the palette styles the Appearance tests pick
			}
		}
	}
}

tasks.named<Test>("desktopTest") {
	// the UI flows run the real app, which keeps settings and databases under the
	// user's home: give the test JVM a throwaway one so tests never touch real data
	val home = layout.buildDirectory.dir("test-home").get().asFile
	doFirst { home.deleteRecursively(); home.mkdirs() }
	systemProperty("user.home", home.absolutePath)
	systemProperty("loak.uitest.failures", layout.buildDirectory.dir("ui-test-failures").get().asFile.absolutePath)
	// runDesktopComposeUiTest wraps each flow in a runTest that takes no timeout, so the 60 s
	// default would cut the large-library flows short; the JUnit Timeout rules govern instead
	systemProperty("kotlinx.coroutines.test.default_timeout", "600s")
	usesNavidrome(this)
	usesLargeNavidrome(this)
}

// Nucleus native libraries rebuilt with Lo'ak's patches (nucleus/), built on first use (needs
// cargo) and swapped into Nucleus' jars for the app, its packages and its UI tests alike.
val nucleusRodio by tasks.registering(BuildPatchedNative::class) {
	// the bridge decodes ahead of the output's real-time thread, which otherwise blocked on disk
	// and network reads and dropped a cycle (a click) each time one took too long
	source = GitSource(
		"https://github.com/NucleusFramework/AudioKt.git",
		"v${libs.versions.nucleus.rodio.get()}",
		fileTree("nucleus/audiokt"),
		path = "rodio/src/main/native",
		tests = true,
	)
	library = "nucleus_rodio"
	// rodio's resampler restarted on every decoded packet, clicking at each one whenever the
	// song's rate isn't the output's (a 44.1 kHz song on a 48 kHz device); v0.21.1 is the
	// version AudioKt's Cargo.lock pins
	patchedCrates.put(
		"rodio",
		GitSource(
			"https://github.com/RustAudio/rodio.git",
			"v0.21.1",
			fileTree("nucleus/rodio"),
			tests = true,
		),
	)
	outputDir = layout.buildDirectory.dir("nucleus-natives/rodio")
}
// touchpad scroll phases on Wayland, which the trackpad swipes need
val nucleusTao = if (HostPlatform.current.isLinux) {
	tasks.register<BuildPatchedNative>("nucleusTao") {
		source = GitSource(
			"https://github.com/NucleusFramework/Nucleus.git",
			"v${libs.versions.nucleus.asProvider().get()}",
			fileTree("nucleus/tao"),
			path = "decorated-window-tao/src/main/native",
		)
		library = "nucleus_tao"
		outputDir = layout.buildDirectory.dir("nucleus-natives/tao")
	}
} else {
	null
}
swapNucleusNatives(
	files(listOfNotNull(nucleusRodio, nucleusTao)),
	"desktopRuntimeClasspath",
	"desktopTestRuntimeClasspath",
)

nucleus.application {
	mainClass = "eu.depau.loak.desktopapp.MainKt"
	jvmArgs("-Dnucleus.app.version=$loakVersion")
	if (loakChannel != "stable") jvmArgs("-Dnucleus.app.id=eu.depau.loak.$loakChannel")

	nativeDistributions {
		// one package task per format (packageDmg, packageAppImage, ...); electron-builder
		// builds them, on a Node.js the plugin downloads
		targetFormats(
			TargetFormat.Dmg,
			TargetFormat.Zip,
			TargetFormat.Msi,
			TargetFormat.Exe,
			TargetFormat.Deb,
			TargetFormat.Rpm,
			TargetFormat.AppImage
		)
		packageName = desktopPackageName
		packageVersion = loakVersion
		description = "Lo'ak — a modern Subsonic music client"
		// electron-builder refuses a .deb without these
		homepage = "https://github.com/loakapp/loak"
		vendor = "Davide Depau"
		// jlink builds a minimal per-OS runtime bundle; GraalVM native-image
		// is a DESIGN_CHANGES backlog item. Kept lean: includeAllModules
		// would balloon the runtime to ~166 MB.
		modules(
			"java.desktop",
			"java.sql",
			"java.naming",
			"java.logging",
			"jdk.unsupported",
			"java.management"
		)

		linux {
			// freedesktop needs the AudioVideo main category next to Audio
			appCategory = "AudioVideo;Audio"
			debMaintainer = "Davide Depau <davide@depau.eu>"
			if (variantSuffix.isNotEmpty()) {
				appImage { desktopEntries = mapOf("Name" to "Loak $variantSuffix") }
			}
			// the jpackage launcher is named after packageName, which sets the X11 WM_CLASS
			startupWMClass = desktopPackageName
			// the 256px rendering of icons/macos/AppIcon.icns (iconutil -c iconset); Linux
			// desktops don't shape app icons, so it carries its own rounded square
			iconFile.set(project.file("icons/loak$iconSuffix.png"))
		}
		windows {
			iconFile.set(project.file("icons/loak$iconSuffix.ico"))
			menuGroup = if (variantSuffix.isEmpty()) "Lo'ak" else "Lo'ak $variantSuffix"
			if (variantSuffix.isNotEmpty()) {
				nsis { shortcutName = "Loak $variantSuffix" }
				msi { shortcutName = "Loak $variantSuffix" }
			}
		}
		macOS {
			bundleID = "eu.depau.loak.desktopapp$desktopBundleSuffix"
			// Stable uses the layered Icon Composer asset on macOS 26+; preview uses its ICNS.
			iconFile.set(project.file(if (iconSuffix.isEmpty()) "icons/macos/AppIcon.icns" else "icons/macos/AppIconPreview.icns"))
			if (iconSuffix.isEmpty()) layeredIconDir.set(rootProject.layout.projectDirectory.dir("iosApp/iosApp/AppIcon.icon"))
		}
	}
}
