# Build

> How to set up, build, and validate Minecraft Transit Railway from source.

## Prerequisites

| Tool        | Version / notes                                                                                                                     |
|-------------|-------------------------------------------------------------------------------------------------------------------------------------|
| JDK         | **25** required to run the Gradle build. Minecraft 26.4.1 runs on it as well.      |
| Node.js     | Current LTS recommended for `website/` development tasks.                                                                           |
| npm         | Bundled with Node.js.                                                                                                               |
| Gradle      | Use the wrapper scripts in this repo (`gradlew` / `gradlew.bat`).                                                                   |

### Transport Simulation Core

The build resolves two artefacts from the [Transport Simulation Core](https://github.com/Minecraft-Transit-Railway/Transport-Simulation-Core)
project: `org.mtr:transport-simulation-core` for the mod itself, and
`org.mtr:transport-simulation-core-build-tools` for the schema generator used by `buildSrc`.

Both dependencies remain pinned to `1.0.2`. On 2026-11-01, comparison against upstream
commit `c3847cbd571143ae684233a2b37f6df07839afec` found no changes to the installed
hand-written core sources, build tools, or schemas. The newer commits update Gradle and
Angular dependencies only. Rebuilding the same version can still change bundled Java
libraries because upstream uses dynamic dependency versions; validate a replacement
artifact separately rather than assuming the version number guarantees identical contents.

The build registers expanded mod metadata as resource-task inputs, so changing
`mod.version` regenerates the embedded version even in an incremental build.

Both are published to GitHub Packages, which requires an access token for reads **even though the
repository is public**. There are two options.

#### Option 1: build it from source (no credentials)

Clone the project and publish both artefacts to your local Maven repository. The project name has to
be lowercased first, because the published artefact ids are lowercase while the Gradle project name
is not:

```powershell
git clone https://github.com/Minecraft-Transit-Railway/Transport-Simulation-Core.git
cd Transport-Simulation-Core
echo 'rootProject.name = "transport-simulation-core"' > settings.gradle.kts
echo 'rootProject.name = "transport-simulation-core-build-tools"' > buildSrc/settings.gradle.kts
.\gradlew.bat publishToMavenLocal -x test
cd buildSrc; ..\gradlew.bat publishToMavenLocal
```

The build prefers these local copies. The lookup is restricted to those two modules, so every other
dependency still resolves from its canonical remote rather than a stale local artefact.

#### Option 2: use a personal access token

Create a GitHub [personal access token (classic)](https://github.com/settings/tokens) with at least
the `read:packages` scope, then add it to your Gradle user-home properties file:

`C:\Users\<you>\.gradle\gradle.properties`

```properties
gpr.user=<your-github-username>
gpr.key=<your-personal-access-token>
```

Gradle also accepts the `GITHUB_TOKEN` environment variable. The GitHub Packages repository is only
declared when one of these is present, so a checkout without credentials falls back to Option 1
instead of failing during configuration.

### UniversalCraft

`gg.essential:universalcraft-26.4-neoforge:555+mtr.1` has to be in the local Maven repository. Upstream
publishes version 555 for Minecraft 26.4 on Fabric only, so the NeoForge build is made from the sources of
that release (`universalcraft-26.4-fabric:555:sources`) with one change: the
`@Suppress("UNNECESSARY_SAFE_CALL")` line in `UMinecraft.kt` is switched on. Without it the build stops
with `Could not find gg.essential:universalcraft-26.4-neoforge`. Switch to upstream's own NeoForge build
once there is one.

UniversalCraft is licensed under the LGPL-3.0. Anyone who distributes a mod file that contains this build
must also offer its source, so the build puts the `sources` jar from the local Maven repository into the mod
file. Install that jar together with the main one, and keep it in step with the code it was built from.

### Licence notices

The build copies `LICENSE` and the `licenses/` folder into the mod file. When a bundled library or font
changes, update `licenses/THIRD_PARTY_NOTICES.md`. After rebuilding the website, copy
`website/dist/website/3rdpartylicenses.txt` to `licenses/website.txt`.

## First-time setup

From the repository root:

```powershell
.\gradlew.bat setupFiles
.\gradlew.bat setupWebsiteFiles
```

What these tasks do:

- `setupFiles`
	- Creates tokenised source/resource files from templates.
	- Pulls translation and supporting build assets where configured.
	- Generates Java schema classes and updates relocated imports.
	- Runs webserver setup support used by the mod.
- `setupWebsiteFiles`
	- Generates TypeScript entities into `website/src/app/entity/generated/`.

## Build outputs

```powershell
.\gradlew.bat buildAndCollect
```

This builds the mod, runs the tests and writes `build/release/MTR-neoforge-<mod.version>+<minecraft.version>.jar`.
The versions come from `gradle.properties`.

To start the game or a server from the source tree, use `runClient` or `runServer`.

## Website development

From `website/`:

```powershell
npm install
npm run start
```

Build frontend assets:

```powershell
npm run build
```

## Test and verification

Run the Java tests:

```powershell
.\gradlew.bat test
```

If you only changed docs or comments, a full build is optional, but a quick `test` run is still recommended before release branches.

## Common failures

- **`Dependency requires at least JVM runtime version ...`**
	- Gradle is running on an older Java. Point `JAVA_HOME` to a JDK 25 installation.
- **Generated files missing after checkout**
	- Re-run `setupFiles` and `setupWebsiteFiles`.
- **Website model type errors after schema edits**
	- Re-run `setupWebsiteFiles` and rebuild the website.

## Related docs

- Runtime usage and packaging: [RUNNING.md](RUNNING.md)
- Endpoint details: [API.md](API.md)
- Schema generation details: [SCHEMA.md](SCHEMA.md)
