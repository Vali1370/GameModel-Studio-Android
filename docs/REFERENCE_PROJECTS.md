# Open-source reference projects

This document records public projects reviewed as technical references for GameModel Studio.
The goal is to learn proven interaction patterns and architecture, not to copy code blindly.
Before reusing any source file, dependency, model, icon, or asset, preserve its license and notices
and verify the exact upstream license/version.

## Reviewed projects

### 1. SculptGL for Android
- Repository: https://github.com/freneticphonetic/SculptGL
- License shown by GitHub: MIT
- Relevant ideas: mobile-first sculpting controls, brush radius/intensity, symmetry,
  undo/redo gestures, grid and wireframe overlays, primitive generation, OBJ/STL export.
- Planned adaptation: vertex-based editable mesh data, selection modes, undo/redo command stack,
  and touch gesture conventions.
- Caution: this is a small repository/port; review implementation and upstream SculptGL provenance
  before importing any code.

### 2. Android 3D Model Viewer by The3Deer
- Repository: https://github.com/the3deer/android-3D-model-viewer
- Repository license: MIT; its README also identifies third-party components with their own
  licenses (including JglTF MIT, ufbx MIT, and Earcut ISC).
- Relevant ideas: separate app and engine modules, touch camera controls, ray-cast selection,
  bounding boxes, wireframe/skeleton visualization, multiple model formats, and OpenGL ES 2/3
  compatibility.
- Planned adaptation: keep rendering/model data separated from Compose UI, add ray-based object
  picking, and later add glTF/GLB import/export.
- Caution: clone with submodules only after reviewing the engine submodule and all bundled licenses.

### 3. Mesh Editor by peer2p
- Repository: https://github.com/peer2p/mesheditor
- License shown in project listing: Apache-2.0
- Relevant ideas: touch-friendly mesh editing workflow, topology operations, sculpting,
  retopology/optimization, GLB/GLTF/OBJ/STL/PLY workflows, and optional bring-your-own AI.
- Planned adaptation: use its feature taxonomy to guide the modeling roadmap and asset pipeline.
- Caution: it is a TypeScript/Babylon.js web/desktop project, not a drop-in Android Kotlin engine.

### 4. Strata:3D
- Repository: https://github.com/damzenquis/Strata-3D
- Relevant ideas: fast mobile mesh inspection, large model handling, multi-format import,
  solid/edge/wireframe display, standard camera views, and pinch/orbit/pan interactions.
- Planned adaptation: viewport navigation, wireframe/edge display, model statistics and import UX.
- Caution: verify the current license file before reusing code or assets.

### 5. Whisk3D Editor and Whisk3D Core
- Editor repository: https://github.com/Dante-Leoncini/Whisk3D-Editor
- Core repository: https://github.com/Dante-Leoncini/Whisk3D-Core
- License: MIT (confirmed in the editor repository's LICENSE.md and the Core repository listing).
- Relevant ideas: distinct Object/Edit modes; vertex, edge and face selection; transform gizmos; loop cut,
  proportional editing, snapping and X-Ray; wireframe/normal display; a lightweight cross-platform
  rendering abstraction; import/export of glTF/GLB; and an open project container.
- Format note: the documented .w3d project is a ZIP container with a JSON scene, Lua scripts,
  textures/audio and glTF/GLB model assets. This is a useful future direction for a portable
  GameModel Studio project package; it is not implemented here.
- Planned adaptation: adopt the editor workflow in small Android-friendly steps, starting with
  visible component selection, then transform gizmos, undo/redo, and glTF/GLB interchange.
- Caution: Whisk3D is a C++ application and its Core is a separate rendering abstraction. Do not
  transplant the full engine into this Kotlin/OpenGL ES app as a quick patch. Preserve MIT notices
  if any source is later reused, and review third-party dependency licenses independently.

## Architecture decisions for GameModel Studio

1. Keep the editor UI (Jetpack Compose) separate from the renderer and mesh/topology model.
2. Replace renderer-only vertex buffers with a persistent mesh representation:
   vertices, normals, faces/indices, UVs, material slots, and stable element IDs.
3. Build selection and editing against that mesh representation (vertex/edge/face), not against
   draw-call buffers.
4. Add undo/redo as reversible mesh commands before implementing destructive topology tools.
5. Prefer a documented, maintained glTF/GLB pipeline for Godot handoff; keep OBJ/STL as optional
   interchange formats.
6. Treat AI as an optional provider interface. Keep local editing usable without network access,
   and never embed private API keys in the APK.

## Implementation order informed by the references

- [x] OpenGL ES preview and basic primitives
- [x] Single-finger orbit / transform gesture foundation
- [x] Two-finger pinch zoom and pan
- [ ] Ground grid, axes, wireframe and standard camera presets
- [ ] Persistent indexed mesh data and topology tests
- [ ] Vertex / edge / face selection
- [ ] Undo / redo command stack
- [ ] Extrude, inset, bevel and merge
- [ ] OBJ / STL import-export, then GLB / glTF pipeline
