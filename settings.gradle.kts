pluginManagement {
	repositories {
		maven("https://maven.fabricmc.net/") { name = "Fabric" }
		maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
		maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
		mavenCentral()
		gradlePluginPortal()
	}
}

plugins {
	id("dev.kikugie.stonecutter") version "0.9.6"
	id("dev.kikugie.loom-back-compat") version "0.4"
	id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

stonecutter {
	create(rootProject) {
		// See https://stonecutter.kikugie.dev/wiki/start/#choosing-minecraft-versions
		versions("1.21", "1.21.1", "1.21.2", "1.21.9", "1.21.10")
		version("26.1.x", "26.1")
		version("26.2.x", "26.2")
		vcsVersion = "26.2.x"
	}
}

rootProject.name = "chestatlas"
