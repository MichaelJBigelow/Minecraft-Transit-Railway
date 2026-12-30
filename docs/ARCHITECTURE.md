# Architecture

> A high-level view of how Minecraft Transit Railway is structured. For coding conventions,
> see [CODE_STYLES.md](CODE_STYLES.md). For endpoint details, see [API.md](API.md).

## Repository layout

| Module      | Purpose                                                                                                                                                |
|-------------|--------------------------------------------------------------------------------------------------------------------------------------------------------|
| `src/main/` | The mod: gameplay objects, packets, rendering, servlets, registry abstractions and resources. NeoForge bootstrap code is in `org.mtr.neoforge`.          |
| `src/test/` | Java tests.                                                                                                                                            |
| `buildSrc/` | Build utilities, schema generator integration, translation/resource preparation tasks, and import-fix utilities used during build.                     |
| `website/`  | Angular web application and generated TypeScript entities used for map and data views.                                                                 |
| `docs/`     | Project documentation for architecture, build flow, runtime, API surface, and schema generation.                                                       |

## Target version

The code targets Minecraft 26.4.1 on NeoForge 26.4.1.5-beta only, set in `gradle.properties`, and uses the
game's own names. For build commands, see [BUILD.md](BUILD.md).

## Runtime model

MTR runtime behaviour is split into three cooperating layers:

1. **Minecraft loader/runtime layer** (`org.mtr.neoforge`)
   - Initialises the mod.
   - Delegates gameplay logic into the rest of the mod.

2. **Mod layer** (the rest of `org.mtr`)
   - Owns blocks, items, entities, packets, rendering support, and player-world interactions.
   - Bridges selected requests to the transport backend via message passing.
   - Hosts local servlet endpoints used by in-game tools such as the resource pack creator.

3. **Transport backend integration** (`org.mtr:transport-simulation-core` dependency)
   - Handles simulation-heavy logic and data processing.
   - Exchanges operation messages with the shared mod layer.

For a detailed breakdown of client-side resource loading, async model parsing,
render-thread GPU upload, and frame render-queue draining, see
[RENDERING_PIPELINE.md](RENDERING_PIPELINE.md).

## Message and data flow

- Player/client interactions trigger handlers in the mod.
- Packet flows route Minecraft client/server requests via classes in `common/src/main/java/org/mtr/packet/`.
- Operation responses are post-processed in `common/src/main/java/org/mtr/servlet/MinecraftOperationProcessor.java` and fan out to players as needed.
- Persistent Minecraft-only settings are stored in `common/src/main/java/org/mtr/data/PersistentStateData.java`.

## Resource and schema flow

- Authoring schemas live under `buildSrc/src/main/resources/schema/`.
- Build tasks generate Java and TypeScript model classes from schema definitions.
- Generated Java code lands in `common/src/main/java/org/mtr/generated/`.
- Generated TypeScript code lands in `website/src/app/entity/generated/`.

See [SCHEMA.md](SCHEMA.md) for the regeneration workflow and guardrails.

## HTTP/servlet surface inside the mod

Servlet handlers for local tooling live in `common/src/main/java/org/mtr/servlet/`, including:

- `ClientServlet`
- `ResourcePackCreatorOperationServlet`
- `ResourcePackCreatorUploadServlet`

The endpoint matrix and method/path behaviour are documented in [API.md](API.md).

## Extension points

- Keep NeoForge hooks in `org.mtr.neoforge` and the `org.mtr.registry` classes, away from the gameplay code.
- For new wire formats or content models, update schema definitions first, then regenerate classes.
- Keep Minecraft-only concerns in the mod, and simulation-core-only concerns in the backend dependency.
