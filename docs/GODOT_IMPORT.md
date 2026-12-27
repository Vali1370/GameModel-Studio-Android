# Importing GameModel Studio GLB files into Godot

This guide covers a manual import check in Godot 4. It does not claim that the project has been opened or visually validated by an automated Godot test.

## Import

1. Export a `.glb` file from GameModel Studio.
2. Open the target Godot 4 project.
3. Copy the GLB into the project directory (for example, `res://models/`). Keep the file inside the project so Godot can import it.
4. Wait for the import process to finish. The GLB should appear in the FileSystem dock.
5. Open the GLB from the FileSystem dock to inspect its imported scene, or drag it into an open 3D scene.
6. Run the scene and compare the model against the original viewport.

## Validation checklist

- **Geometry:** inspect every face, especially concave faces after triangulation; check for missing or inverted triangles.
- **Orientation:** check that the model's up direction and front direction match the target scene. Rotate the node in Godot if the receiving project uses a different convention.
- **Scale:** compare the object's dimensions with a known Godot unit. Adjust the node scale or the source model if necessary.
- **Transforms:** check each object's translation, rotation and scale independently.
- **Normals:** inspect flat-shaded edges and look for unexpected dark or inside-out faces.
- **Multiple objects:** verify that each exported scene object appears as a separate node and can be selected independently.

## Current exporter scope and limitations

- Output is binary glTF 2.0 (`.glb`).
- Each renderable source object becomes a mesh and a node.
- Polygon faces are triangulated; generated triangle normals are flat-shaded.
- Object translation, rotation and scale are written to the glTF node.
- Each exported object receives its own PBR material using its saved base color, metallic and roughness values. Per-face material assignment, texture images and UV mapping are not exported yet.
- Collision shapes, skeletons, animations and cameras are not exported.
- Objects without renderable triangles are skipped. Export fails if no renderable mesh remains.
- Non-finite vertex coordinates and object transform values are rejected before writing the file.

## Reporting an import problem

When reporting a problem, include the GameModel Studio project file if possible, the exported GLB, the Godot version, and a screenshot showing the imported model and its transform values. State whether the issue is geometry, orientation, scale, normals or material appearance.


## UV mapping status

The Android editor can generate automatic planar UV islands for every polygon face. Each face is projected along its dominant normal axis and normalized independently into the 0–1 UV square. UV coordinates are stored per face corner in the editable project format, so adjacent faces can later use different coordinates at seams. The current GLB exporter does not yet write UV vertex attributes or image textures; use the editable JSON project to preserve this UV data until GLB UV export is implemented.
