# Development roadmap

## Phase 1 — Android editor foundation
- [x] Compose-based editor shell
- [x] OpenGL ES viewport and touch orbit camera (initial cube preview)
- [x] Cube, UV sphere and cylinder triangle meshes
- [x] Scene object list and selection
- [x] Gesture-based move, rotate and scale for the selected object
- [x] Independent X/Y/Z object scaling with visible RGB scale handles
- [x] Basic RGB translation gizmo and X/Y/Z constrained move tools
- [x] RGB rotation rings and X/Y/Z constrained rotation tools
- [x] Two-finger pinch zoom and pan camera gestures
- [x] Ground grid and RGB world axes in the viewport
- [x] Standard isometric, front, back, left, right and top camera presets

See [REFERENCE_PROJECTS.md](REFERENCE_PROJECTS.md) for reviewed open-source projects and license-aware adaptation notes.

## Phase 2 — Modeling
- [x] Renderer-independent mesh data model with stable vertex/face IDs
- [x] Mesh edge and adjacency topology extraction
- [x] Connect viewport scene objects to persistent editable primitive topology
- [x] Screen-space vertex and edge picking with ray-cast face picking
- [x] Visible vertex marker, selected edge line and selected face outline overlays
- [x] Multi-select objects from the scene list or viewport, with group move/rotate/scale and transform undo/redo
- [x] Connect mesh operations to editor controls, viewport mesh rebuild and geometry undo/redo
- [x] Replace fan triangulation with winding-aware ear clipping for concave polygon faces (unit tests added)
- [x] Multi-select vertices, edges and faces with viewport highlighting
- [x] Merge selected vertices and delete selected faces with orphan-vertex cleanup
- [x] Core non-destructive mesh algorithms: face extrude, face inset, manifold edge bevel and vertex merge (unit tests added)
- [x] Selected-vertex deletion with dependent-face removal and orphan-vertex cleanup (unit tests added)
- [x] Adjustable Extrude distance, Inset amount and Bevel amount in the editor UI
- [x] Undo / redo history for object move, rotation and scale gestures (50-step limit; mesh edits and scene structure excluded)

## Phase 3 — Game asset pipeline
- [x] Per-object base color, metallic and roughness presets with project save/load and independent GLB PBR materials
- [ ] Texture image slots and UV mapping (per-face-corner UV persistence and automatic planar UV island generation are implemented; manual UV editing, texture preview and GLB texture/UV export remain)
- [x] Versioned JSON project codec with mesh topology and transform round-trip tests
- [x] Android document-picker workflow for saving and opening editable scene projects
- [ ] Collision helpers
- [x] Binary glTF 2.0 (.glb) export with triangulated geometry, flat normals, per-object PBR materials and preserved object transforms
- [ ] Import exported GLB into Godot and validate materials, orientation and scale in-engine (manual validation still pending; see [GODOT_IMPORT.md](GODOT_IMPORT.md))
- [x] Reject non-finite vertex coordinates and object transforms during GLB export

## Phase 4 — Advanced tools
- [ ] Skeleton and animation timeline
- [ ] AI text-to-3D provider integration
- [ ] Mesh simplification and mobile optimization
