import org.apache.tools.ant.filters.ReplaceTokens
import org.mtr.BuildTools
import org.mtr.core.Generator
import org.mtr.core.WebserverSetup

plugins {
	id("net.neoforged.moddev") version "2.0.152"
	id("io.freefair.lombok") version "9.5.0"
	id("com.gradleup.shadow") version "9.6.1"
}

val minecraftVersion = property("minecraft.version") as String

base.archivesName = property("mod.id") as String
version = "${property("mod.version")}+${minecraftVersion}-neoforge"

repositories {
	// Transport Simulation Core can be built from source and published locally, which is the only
	// route that works without GitHub credentials. Restricted to that single module so every other
	// dependency keeps resolving from its canonical remote instead of a stale local artifact.
	//
	// UniversalCraft has no official NeoForge build for Minecraft 26.4, so that one is also built from
	// its published source and installed locally.
	mavenLocal {
		content {
			includeModule("org.mtr", "transport-simulation-core")
			includeModule("gg.essential", "universalcraft-26.4-neoforge")
		}
	}
	mavenCentral()
	maven { url = uri("https://repo.codemc.org/repository/maven-public") } // Occlusion Culling
	maven { url = uri("https://repo.essential.gg/repository/maven-public") } // Elementa and UniversalCraft
	maven { url = uri("https://maven.fabricmc.net/") } // Fabric Language Kotlin
	// GitHub Packages demands an access token even though Transport Simulation Core is a public
	// repository, so this repository is only declared once a token is actually available. Gradle
	// rejects a null password while configuring the project, which would otherwise abort every
	// credential-less build before it reached the locally published copy above.
	val githubPackagesToken = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
	if (githubPackagesToken != null) {
		maven {
			url = uri("https://maven.pkg.github.com/Minecraft-Transit-Railway/Transport-Simulation-Core")
			credentials {
				username = providers.gradleProperty("gpr.user").orNull ?: "github-actions"
				password = githubPackagesToken
			}
		}
	}
}

val buildTools = BuildTools(project.rootDir)
// Minecraft 26.1 runs on Java 25, not 26: its version manifest pins the java-runtime-epsilon
// component to major version 25. Targeting 26 would emit class files the game's own runtime
// refuses to load, and the mismatch would only surface at launch rather than during the build.
val requiredJava = JavaVersion.VERSION_25

configurations {
	create("shadowBundle") {
		isCanBeResolved = true
		isCanBeConsumed = false
	}

	// The game's own libraries reach the runtime classpath through ModDev's bucket rather than
	// through runtimeOnly, so the tests never saw them and anything touching Netty could not run.
	// Wired as the bucket appears, because the plugin creates it after this script has run.
	matching { it.name == "modDevRuntimeDependencies" }.configureEach {
		getByName("testRuntimeClasspath").extendsFrom(this)
	}
}

java {
	withSourcesJar()
	targetCompatibility = requiredJava
	sourceCompatibility = requiredJava
}

fun DependencyHandlerScope.implementationAndShadow(notation: Any) {
	implementation(notation)
	add("shadowBundle", notation)
}

dependencies {
	implementationAndShadow("org.mtr:transport-simulation-core:1.0.2")
	// Occlusion Culling has only ever published snapshots, so this coordinate stays mutable even
	// though the version is fixed. Nothing newer than 0.0.8 exists to move to.
	implementationAndShadow("com.logisticscraft:occlusionculling:0.0.8-SNAPSHOT")
	implementationAndShadow("gg.essential:elementa:${property("dependency.elementa")}")
	implementationAndShadow("gg.essential:universalcraft-26.4-neoforge:${property("dependency.universal_craft")}")
	implementationAndShadow("org.jetbrains.kotlin:kotlin-stdlib:2.4.10")
	implementation("org.jspecify:jspecify:1.0.0")

	testImplementation("org.junit.jupiter:junit-jupiter-api:5.14.4")
	testImplementation("org.junit.platform:junit-platform-launcher:1.14.4")
	testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.14.4")
}

// UniversalCraft is under the LGPL and this mod ships a modified build of it, so its source has to be
// offered to everyone who gets the mod file. The source travels inside the file.
val universalCraftSource = configurations.detachedConfiguration(
	dependencies.create("gg.essential:universalcraft-26.4-neoforge:${property("dependency.universal_craft")}:sources")
).apply { isTransitive = false }

neoForge {
	version = property("dependency.neoforge") as String

	// The client and the server each get their own game directory.
	runs {
		register("client") {
			client()
			gameDirectory = rootProject.file("run/${minecraftVersion}-client")
		}
		register("server") {
			server()
			programArgument("--nogui")
			gameDirectory = rootProject.file("run/${minecraftVersion}-server")
		}
	}

	mods {
		register(property("mod.id") as String) {
			sourceSet(sourceSets["main"])
		}
	}

	sourceSets["main"].resources.srcDir("src/main/generated")
}

tasks {
	processResources {
		val properties = mapOf(
			"mod_id" to project.property("mod.id"),
			"mod_name" to project.property("mod.name"),
			"mod_description" to project.property("mod.description"),
			"mod_license" to project.property("mod.license"),
			"mod_author" to project.property("mod.author"),
			"mod_version" to project.property("mod.version"),
			"mod_homepage" to project.property("mod.homepage"),
			"mod_sources" to project.property("mod.sources"),
			"mod_issues" to project.property("mod.issues"),
			"minecraft_version" to minecraftVersion,
		)
		inputs.properties(properties)

		filesMatching("META-INF/neoforge.mods.toml") {
			expand(properties)
		}

		// Added here rather than in shadowJar so that this LICENSE is the one kept at the top of the jar.
		// Occlusion Culling has a file of the same name; its notice is in THIRD_PARTY_NOTICES.md.
		from("LICENSE")
		from("licenses") { into("META-INF/licenses") }
		from(universalCraftSource) {
			into("META-INF/licenses")
			rename { "universalcraft-source.zip" }
		}
	}

	test {
		useJUnitPlatform()
		testLogging { showStandardStreams = true }
	}

	javadoc {
		// Suppress "missing" doclint only (generated classes don't need javadoc)
		(options as StandardJavadocDocletOptions).addStringOption("Xdoclint:all,-missing", "-quiet")
	}

	shadowJar {
		configurations = listOf(project.configurations["shadowBundle"])
		minimize()
		relocate("com.logisticscraft", "org.mtr.libraries.com.logisticscraft")
		relocate("de.javagl", "org.mtr.libraries.de.javagl")
		relocate("gg.essential", "org.mtr.libraries.gg.essential")
		relocate("kotlin.", "org.mtr.libraries.kotlin")
		relocate("org.jetbrains", "org.mtr.libraries.org.jetbrains")

		// Transport Simulation Core ships its own relocated copy of log4j and slf4j, minimised down to
		// what it actually calls, but the service files that register the implementations travel with
		// it and still name classes that the minimisation took out. Seven of the nine registrations in
		// the jar point at nothing.
		//
		// That was harmless until 26.1: NeoForge now builds a module descriptor from the mod jar and
		// refuses one whose declared services it cannot resolve, so the game does not reach the main
		// menu. The registrations are dropped here rather than the classes put back, because they could
		// never have worked, and because this mod logs through the game's own log4j, which it reaches
		// under the unrelocated name. The one registration that does resolve, Jetty's field encoder, is
		// left alone.
		exclude("META-INF/services/javax.annotation.processing.Processor")
		exclude("META-INF/services/org.mtr.libraries.org.apache.logging.*")
		exclude("META-INF/services/org.mtr.libraries.org.slf4j.*")
	}

	withType<JavaCompile>().configureEach {
		options.compilerArgs.addAll(
			listOf(
				"-Xlint:all",
				"-Xlint:-serial",     // No Java serialization
				"-Xlint:-processing", // Lombok annotation processor noise
				"-Xlint:-this-escape" // Safe: schema constructor pattern
			)
		)
	}

	register<Copy>("buildAndCollect") {
		description = "Builds the mod and collects the JAR and sources JAR into the build/libs directory with versioned naming."
		group = "build"
		outputs.upToDateWhen { false }
		from(shadowJar.map { it.archiveFile })
		into(rootProject.layout.buildDirectory.file("release"))
		rename("${project.property("mod.id")}-([^-]+)-([^-]+)-([a-z]+)-all\\.jar", "${project.property("mod.id").toString().uppercase()}-$3-$1-$2.jar")
		dependsOn("build")
	}

	register("setupWebsiteFiles") {
		description = "Generates TypeScript files for the website based on the resource schema."
		Generator.generateTypeScript(project, "schema/resource", "website/src/app/entity/generated")
	}

	register("setupFiles") {
		description = "Sets up necessary files for the mod, including generating Java classes from templates and processing translations."

		copy {
			outputs.upToDateWhen { false }
			from("src/main/KeysTemplate.java")
			into("src/main/java/org/mtr")
			filter<ReplaceTokens>(mapOf("tokens" to mapOf("version" to "${project.property("mod.version")}+${minecraftVersion}", "debug" to "${project.property("debug")}")))
			rename("(.+)Template.java", "$1.java")
		}

		buildTools.downloadTranslations(project.property("key.crowdin").toString())
		buildTools.generateTranslations()
		buildTools.copyVehicleTemplates()
		buildTools.getPatreonList(project.property("key.patreon").toString())
		buildTools.setupObjLibrary()
		Generator.generateJava(project, "schema/config", "generated/config", "config")
		Generator.generateJava(project, "schema/resource", "generated/resource", "core.data", "resource")
		Generator.generateJava(project, "schema/legacy", "legacy/generated/resource")
		WebserverSetup.setup(project.rootDir, "", "")
		buildTools.fixImports("generated/config")
		buildTools.fixImports("generated/resource")
		buildTools.fixImports("legacy/generated/resource")
	}
}
