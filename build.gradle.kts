plugins {
	// This plugin applies the correct loom variant based on the Minecraft version
	id("dev.kikugie.loom-back-compat")
}

// DO NOT set group = ...!
version = "${property("mod.version")}+${sc.current.version}"
base.archivesName = property("mod.id") as String

val requiredJava: JavaVersion =
	if (sc.current.parsed >= "26.1") JavaVersion.VERSION_25 else JavaVersion.VERSION_21

// Used for publishing metadata (Modrinth/CurseForge compatible releases)
val compatibleVersions: List<String> = sc.properties.rawOrNull("mod", "mc_releases")
	?.asList().orEmpty().map { it.toString() }

// Minecraft ships unobfuscated from 26.1 onwards, so the class tweaker must target the
// "official" namespace there instead of "named". This has two independent consumers that
// both need it: Loom's own accessWidenerPath (dev-time classpath widening) below, AND the
// chestatlas.ct copy that processResources bundles into the mod jar itself, which is what
// Fabric Loader actually reads at runtime per fabric.mod.json's "accessWidener" entry -
// missing the second one crashes on launch with a namespace mismatch even though the build
// succeeds, since compiling never exercises Loader's runtime read of the packaged resource.
val classTweakerNamespace = if (sc.current.parsed >= "26.1") "official" else "named"

loom {
	splitEnvironmentSourceSets()

	fabricModJsonPath = rootProject.file("src/main/resources/fabric.mod.json")

	val processedClassTweaker = layout.buildDirectory.file("processed.ct").get().asFile
	processedClassTweaker.parentFile.mkdirs()
	processedClassTweaker.writeText(
		rootProject.file("src/main/resources/chestatlas.ct").readText()
			.replaceFirst(Regex("""classTweaker(\s+)v2(\s+)\S+"""), "classTweaker$1v2$2$classTweakerNamespace")
	)
	accessWidenerPath = processedClassTweaker

	mods {
		create("chestatlas") {
			sourceSet(sourceSets["main"])
			sourceSet(sourceSets["client"])
		}
	}

	runConfigs.all {
		preferGradleTask = true
		generateRunConfig = true
		runDirectory = rootProject.file("run") // Shares the run directory between versions
	}
}

dependencies {
	minecraft("com.mojang:minecraft:${sc.current.version}")
	// Applies Mojang Mappings on obfuscated versions, and is a no-op on unobfuscated ones
	loomx.applyMojangMappings()

	// Use `mod{dependency type}` even on 26.1+ - loom-back-compat converts them
	modImplementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
	modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"] as String}")
}

java {
	withSourcesJar()
	targetCompatibility = requiredJava
	sourceCompatibility = requiredJava

	toolchain {
		vendor = JvmVendorSpec.ADOPTIUM
		languageVersion = JavaLanguageVersion.of(requiredJava.majorVersion)
	}
}

tasks {
	processResources {
		fun MutableMap<String, String>.register(key: String, property: String) {
			val value: String = sc.properties[property]
			inputs.property(key, value)
			set(key, value)
		}

		val props = buildMap {
			register("id", "mod.id")
			register("name", "mod.name")
			register("version", "mod.version")
			register("minecraft", "mod.mc_compat")
			register("java", "mod.java_compat")
		}

		filesMatching("fabric.mod.json") { expand(props) }

		inputs.property("classTweakerNamespace", classTweakerNamespace)
		filesMatching("chestatlas.ct") {
			filter { line -> line.replaceFirst(Regex("""classTweaker(\s+)v2(\s+)\S+"""), "classTweaker$1v2$2$classTweakerNamespace") }
		}
	}

	register<Copy>("buildAndCollect") {
		group = "build"
		description = "Builds mod jars and copies results to `build/libs/{mod version}/`"

		inputs.property("version", project.property("mod.version"))
		from(loomx.modJar.flatMap { it.archiveFile }, loomx.modSourcesJar.flatMap { it.archiveFile })
		into(rootProject.layout.buildDirectory.file("libs/${project.property("mod.version")}"))
	}
}
