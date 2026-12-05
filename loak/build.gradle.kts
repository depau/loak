import com.google.devtools.ksp.gradle.KspAATask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
	alias(libs.plugins.kotlinMultiplatform)
	alias(libs.plugins.kotlinMultiplatformLibrary)
	alias(libs.plugins.kotlin.serialization)
	alias(libs.plugins.composeMultiplatform)
	alias(libs.plugins.composeCompiler)
	alias(libs.plugins.valkyrie)
	alias(libs.plugins.ksp)
	alias(libs.plugins.androidx.room3)
	alias(libs.plugins.sentryKmp)
}

sentryKmp {
	autoInstall {
		// Sentry Cocoa comes from the Swift package in iosApp.xcodeproj
		apple.provider = io.sentry.kotlin.multiplatform.gradle.AppleDependencyProvider.NONE
	}
}

configurations.all {
	// remove material 2
	exclude(group = "org.jetbrains.compose.material", module = "material")
	exclude(group = "androidx.compose.material", module = "material")
	// cache SNAPSHOT dependencies for less time, default 24h
	resolutionStrategy.cacheChangingModulesFor(1, "hours")
}

// keep the Compose resources Res class in a stable package independent of
// project/module naming (used by eu.depau.loak.generated.resources imports)
compose.resources {
	packageOfResClass = "eu.depau.loak.generated.resources"
	// loakDesktop's menu bar uses the app's strings
	publicResClass = true
}

valkyrie {
	packageName = "eu.depau.loak.icons"
	generateAtSync = true
	outputDirectory = layout.buildDirectory.dir("generated/sources/valkyrie")

	iconPack {
		name = "Icons"
		targetSourceSet = "commonMain"

		nested {
			name = "Brand"
			sourceFolder = "brand"
		}

		nested {
			name = "Outlined"
			sourceFolder = "outlined"
		}

		nested {
			name = "Filled"
			sourceFolder = "filled"
		}
	}
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
	dependsOn("generateValkyrieImageVector")
	dependsOn(generateBuildInfo)
}

// no idea why ksp tasks depend on valkyrie
tasks.withType<KspAATask>().configureEach {
	dependsOn("generateValkyrieImageVector")
	dependsOn(generateBuildInfo)
}

// The build's identity, baked in as commonMain constants: the version and channel CI sets
// (see LoakVersion.kt), and the exact commit, so Sentry events (`options.dist`) trace back to
// a source commit even for nightlies and dev builds. A checkout without a HEAD
// (shallow/pristine archive) falls back to the short GitHub SHA.
// The same identity is also written as version.json for the web build (:webApp copies it
// next to index.html), which a running page fetches to notice a newer deployment.
val generateBuildInfo = tasks.register("generateBuildInfo") {
	val outDir = layout.buildDirectory.dir("generated/buildInfo/commonMain/kotlin/eu/depau/loak/di")
	val jsonFile = layout.buildDirectory.file("generated/buildInfo/version.json")
	val projDir = rootProject.projectDir
	val version = loakVersion
	val channel = loakChannel
	inputs.property("commit", providers.environmentVariable("GITHUB_SHA").orElse("unknown"))
	inputs.property("version", version)
	inputs.property("channel", channel)
	outputs.dir(outDir)
	outputs.file(jsonFile)
	// make the constants visible to commonMain compilations; like the iOS
	// workaround below, the generated source set has to be wired explicitly.
	kotlin.sourceSets["commonMain"].kotlin.srcDir(layout.buildDirectory.dir("generated/buildInfo/commonMain/kotlin"))

	doLast {
		val sha = resolveBuildCommit(projDir)

		outDir.get().asFile.mkdirs()
		outDir.get().file("BuildInfo.kt").asFile.writeText(
			"""
package eu.depau.loak.di

/** Baked-in short git SHA (or "unknown") for Sentry build attribution. */
internal const val SENTRY_BUILD_COMMIT: String = "$sha"

/** The app version, CalVer `YY.M.N` (1.0.0 for local builds). */
internal const val LOAK_VERSION: String = "$version"

/** `stable`, `nightly` or `dev`. */
internal const val LOAK_CHANNEL: String = "$channel"

/** The app's name on this channel: "Lo'ak", "Lo'ak Nightly" or "Lo'ak Dev". */
val LOAK_APP_NAME: String = when (LOAK_CHANNEL) {
	"nightly" -> "Lo'ak Nightly"
	"dev" -> "Lo'ak Dev"
	else -> "Lo'ak"
}
"""
		)
		jsonFile.get().asFile.writeText(
			"""{"commit":"$sha","version":"$version","channel":"$channel"}""" + "\n"
		)
	}
}

tasks.matching { it.name.startsWith("compileKotlinIos") }.configureEach {
	// “truly horrifying workaround” for a crash in SearchScreen.kt
	// https://youtrack.jetbrains.com/issue/KT-84055/Reference-to-lambda-in-lambda-in-function-TextField-can-not-be-evaluated#focus=Comments-27-13188532.0-0
	val tmp = layout.buildDirectory.dir("generated/iosWorkaround/commonMain/kotlin").get()
	kotlin.sourceSets["commonMain"].kotlin.srcDir(tmp)

	doFirst {
		tmp.asFile.mkdirs()
		tmp.file("TextFieldDecorator.kt").asFile.writeText(
			"""
package androidx.compose.foundation.text.input

import androidx.compose.runtime.Composable

public fun interface TextFieldDecorator {
    @Suppress("ComposableLambdaParameterNaming")
    @Composable
    public fun Decoration(innerTextField: @Composable () -> Unit)
}
"""
		)
	}
	doLast {
		tmp.asFile.deleteRecursively()
	}
}

kotlin {
	// The Kotlin API iosApp's Swift calls. Exporting every public declaration instead made
	// the release link bridge ~2,400 classes into ObjC and keep all their code alive.
	val objcEntryPoints = file("objc-entry-points.txt")
	listOf(
		iosArm64(),
		iosSimulatorArm64()
	).forEach { target ->
		target.binaries.framework {
			baseName = "ComposeApp"
			isStatic = true
			binaryOption("objcExportEntryPointsPath", objcEntryPoints.absolutePath)
			linkTaskProvider.configure { inputs.file(objcEntryPoints) }
			// This optimisation only drops initializer calls it proves redundant, yet took
			// 50-125 s of a ~7 min release link.
			freeCompilerArgs += "-Xdisable-phases=RemoveRedundantCallsToStaticInitializersPhase"
		}
	}

	wasmJs {
		browser()
	}

	jvm("desktop") {
		compilerOptions {
			jvmTarget.set(JvmTarget.JVM_21)
		}
	}

	android {
		namespace = "eu.depau.loak"
		compileSdk = libs.versions.android.compileSdk.get().toInt()
		minSdk = libs.versions.android.minSdk.get().toInt()

		withHostTest {
			// run commonTest (and Android JVM unit tests) during :loak:testDebugUnitTest
		}

		androidResources.enable = true

		compilerOptions {
			jvmTarget.set(JvmTarget.JVM_21)
		}

		packaging {
			resources {
				excludes += "/okhttp3/**"
				excludes += "/*.properties"
				excludes += "/org/antlr/**"
				excludes += "/com/android/tools/smali/**"
				excludes += "/org/eclipse/jgit/**"
				excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
				excludes += "/org/bouncycastle/**"
				excludes += "/META-INF/{AL2.0,LGPL2.1}"
			}
		}

		buildToolsVersion = "37.0.0"
	}

	sourceSets {
		commonMain.dependencies {
			implementation(libs.bundles.cmp)
			implementation(libs.bundles.ktor)
			implementation(libs.bundles.coil)
			implementation(libs.bundles.cmpThirdParty)
			implementation(libs.bundles.androidx.lifecycle)
			implementation(libs.bundles.room)
			implementation(libs.bundles.koin)

			implementation(libs.androidx.navigation3.ui)
			implementation(libs.kotlinx.datetime)
			implementation(libs.kotlinx.serialization.json)
			implementation(libs.kotlinx.collections.immutable)

			implementation(libs.subsonicKotlin)
			implementation(libs.sentryKmp)
			implementation(libs.cryptography.provider)
			implementation(libs.cryptography.random)
			implementation(libs.qrcode)
		}

		commonTest.dependencies {
			implementation(kotlin("test"))
			implementation(libs.kotlinx.coroutines.test)
			implementation(libs.ktor.client.mock)
		}

		androidMain.dependencies {
			implementation(libs.bundles.ktor.android)
			implementation(libs.bundles.androidx.android)
			implementation(libs.bundles.media3)
			implementation(libs.androidx.work)
			implementation(libs.androidx.sqlite.bundled)
			implementation(libs.coil.gif)
			implementation(libs.kmpalette.core)
			implementation(libs.zxing.embedded)
		}

		iosMain.dependencies {
			implementation(libs.bundles.ktor.ios)
			implementation(libs.androidx.sqlite.bundled)
			implementation(libs.coil.gif)
			implementation(libs.kmpalette.core)
		}

		wasmJsMain.dependencies {
			implementation(libs.androidx.sqlite.web.wasm.js)
			implementation(libs.kotlinx.browser)
			implementation(npm("@sentry/browser", libs.versions.sentryBrowser.get()))
			implementation(npm("jsqr", libs.versions.jsqr.get()))
		}

		val desktopMain by getting {
			dependencies {
				implementation(libs.sqlite.jdbc)
				implementation(libs.kmpalette.core)
				implementation(libs.mp3spi)
				implementation(libs.nucleus.rodio)
				implementation(libs.nucleus.updater.runtime)
				implementation(libs.nucleus.media.control)
				implementation(libs.nucleus.system.color)
				implementation(libs.jna)
				// JVM HttpClient engine so the startup graph (AudioMuse et al.) can
				// be exercised by desktopTest without Android's OkHttp.
				implementation(libs.ktor.client.okhttp)
			}
		}
	}

	compilerOptions {
		freeCompilerArgs.addAll("-Xexpect-actual-classes", "-Xexplicit-backing-fields")
		// material3 1.12 still marks these experimental (1.13 stabilised most of them)
		optIn.addAll(
			"androidx.compose.material3.ExperimentalMaterial3Api",
			"androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
		)
	}
}

room3 {
	schemaDirectory("$projectDir/schemas")
}

dependencies {
	add("kspAndroid", libs.androidx.room3.compiler)
	add("kspIosSimulatorArm64", libs.androidx.room3.compiler)
	add("kspIosArm64", libs.androidx.room3.compiler)
	add("kspWasmJs", libs.androidx.room3.compiler)
	add("kspDesktop", libs.androidx.room3.compiler)

	add("kspCommonMainMetadata", libs.androidx.room3.compiler)
}
