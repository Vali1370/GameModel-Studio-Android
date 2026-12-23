# GameModel Studio Android

An Android-first 3D asset creation workspace for game developers, with a workflow focused on Godot.

## Current foundation
- Native Android app using Kotlin and Jetpack Compose.
- Initial editor layout for scene hierarchy, transform tools, and asset properties.
- OpenGL ES viewport with cube, UV sphere, and cylinder primitives.
- Touch orbit, transform gestures, two-finger pinch zoom, and two-finger pan.
- Open-source reference review and license-aware adaptation notes in `docs/REFERENCE_PROJECTS.md`.
- Project architecture reserved for mesh editing, materials, animation, AI-assisted generation, and glTF export.

## Planned milestones
1. Android project shell and interactive 3D viewport.
2. Primitive creation, scene selection, object transforms, and camera navigation.
3. Mesh editing, materials, and scene serialization.
4. GLB/glTF export and Godot import validation.
5. Animation/rigging workflow.
6. Optional AI text-to-3D integration through a configurable remote provider.

## Open-source references

See [docs/REFERENCE_PROJECTS.md](docs/REFERENCE_PROJECTS.md) for reviewed Android modeling/viewer projects, relevant ideas, license notes, and the planned adaptation strategy.

## Build
Open this repository in a recent Android Studio release and run the `app` configuration. Android Studio can generate the Gradle wrapper if it is not present.

## Important
AI generation is an integration point, not an offline model bundled into this starter. A production text-to-3D service requires a provider endpoint and credentials configured by the user. Never commit API keys.
