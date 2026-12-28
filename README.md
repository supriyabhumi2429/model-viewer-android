# 3D Model Viewer – Android (Infusory L1 screening task)

Single-Activity Kotlin app that shows several `.glb` models on one screen. Each model lives in its own draggable, resizable container with three buttons: **⟳ interaction mode**, **🏷 part labels** and **✕ close**.

- **Signed APK:** https://github.com/supriyabhumi2429/model-viewer-android/releases/tag/v1.0
- **Video walkthrough:** _add link_

## Features
- **Add model** button lists the 5 bundled models (read from `assets/models`).
- Any number of models on screen at once (tested with all 5).
- **Normal mode:** one-finger drag moves the container; pinch resizes it and the 3D content scales to fit (no stretching, aspect ratio kept).
- **Interaction mode (⟳, orange border):** one-finger drag rotates the model (orbit camera), pinch zooms. The container does not move or resize.
- The two modes never mix: every gesture goes through a single `when (mode)` decision.
- **Labels (🏷):** hidden on load; text comes from `extras.prop` in the glb JSON chunk, anchored to the node’s world position, with a connector line. Labels follow the part while rotating and zooming.
- **Close (✕):** removes the container and destroys the model’s Filament asset, scene, view and camera.
- Touching a container brings it to the front (UI and 3D draw order stay in sync).

## Build & run
- Android Studio (stable), Kotlin, minSdk 24.
- Open the project, let Gradle sync, run on a device.
- Release APK: `./gradlew assembleRelease` with a signing config (the published APK is signed).

## 3D library: Filament (gltfio)
I used Google’s Filament directly instead of a wrapper such as SceneView, because the main requirement is performance on low-end devices and I needed control over how many GPU surfaces exist. Filament lets me use **one Engine, one SurfaceView, one SwapChain** and render each model as a separate **View with its own viewport**. A wrapper would typically create one surface per model.

## Architecture
- `MainActivity` – single Activity, model picker, creates/removes containers.
- `render/FilamentRenderer` – owns the Engine, Renderer, SwapChain, lights and the render loop; loads models.
- `render/ModelSlot` – one model: Scene, Camera, View (viewport), orbit camera, label projection, `destroy()`.
- `ui/ModelContainerView` – Android view over the 3D surface: border, buttons, gestures, keeps the viewport in sync.
- `labels/GlbLabelParser` – reads the glb header and JSON chunk, collects nodes with `extras.prop`.
- `labels/LabelOverlayView` – draws dots, connector lines and text.

## Performance optimisations
1. **Single surface, single engine:** all models share one SurfaceView/SwapChain; each model is a Filament View with a viewport. Moving a container only changes a rectangle.
2. **Render on demand:** a frame is drawn only when something changes (gesture, load, close, resize). When nothing moves the GPU is idle, which avoids battery drain, heat and thermal throttling.
3. **75 % render scale** (`DynamicResolutionOptions`, min = max = 0.75) and a **low-quality HDR colour buffer**: about 44 % fewer pixels for weak GPUs. Labels and buttons are Android views, so they stay sharp.
4. **Cheap lighting:** one directional light plus a spherical-harmonics-only indirect light, shared by all models; no shadows, no anti-aliasing, no dithering.
5. **Async loading:** file read and label parsing on a background thread; textures decode on Filament worker threads (`ResourceLoader.asyncBeginLoad`), so the UI never freezes. The Add button shows “Loading…” and blocks double taps.
6. **Memory:** after upload, `releaseSourceData()` and `evictResourceData()` drop CPU copies of the glb. Close destroys every Filament object of that model.
7. **No allocations in `onDraw`** for labels (reused Paint, RectF and arrays). Labels redraw only when the camera or container size changes, not during drags.
8. **Viewport/projection updates only when changed**, and dragging uses `translationX/Y` (no layout pass).
9. **ARM-only native libraries** (`armeabi-v7a`, `arm64-v8a`): APK 36 MB → 25 MB.

## Trade-offs
- 75 % render scale: slightly softer 3D image in exchange for GPU headroom.
- No post-processing effects (AA, shadows, SSAO).
- Orbit camera instead of rotating the model: label anchors keep fixed world positions, so labels only need re-projection.
- R8 optimisation is disabled for release (see below); APK size is controlled with ABI filters instead.

## Problems found and fixed
- **Release-only crash:** “Add model” crashed with `IllegalAccessError` in the release APK. R8’s package-scoped optimisation made a kotlin-stdlib class inaccessible. Debug builds were fine because R8 does not run there. I disabled that optimisation and always test the exact signed APK.
- **Ghost image after closing the last model:** Filament does not present a frame if no View is rendered, so the old frame stayed. An empty full-screen background View is now rendered first every frame.
- **Kotlin metadata mismatch:** Filament 1.81 pulled kotlin-stdlib 2.4 while the toolchain was Kotlin 2.2; aligned the Kotlin version.

## Known limitations
- During very fast drags the 3D can lag the container border by about one frame, because the SurfaceView and the Android UI are composited separately.
- Labels can overlap in small containers (e.g. microscope has 12); enlarging the box helps. No collision avoidance yet.
- `solarsystem.glb` contains a node labelled “Bronchial tree”, which looks like a copy-paste error in the asset. The app shows labels exactly as authored.
- Rotating the device recreates the Activity and clears loaded models.

## Testing and profiling
- **Device:** vivo I2018, Android 13, ~8 GB RAM. No 2–3 GB device was available, so the optimisations above target low-end GPUs by design rather than by measurement on such a device.
- Tested with all 5 models: add, drag, resize, rotate, zoom, labels, close, bring to front.
- `dumpsys meminfo`: total PSS stayed around 100–115 MB with 0 or 5 models. On this device Filament’s GPU allocations are not reported in PSS, so this number does not show texture/mesh memory. Resource release is guaranteed in code (`ModelSlot.destroy()`) and checked visually (no ghost image, repeated add/close works).
- `dumpsys gfxinfo` reported UI frames for the debug build but no data for the release build on this ROM.

## What I would improve with more time
- Test on a real 2–3 GB device and profile with Perfetto / GPU Inspector.
- Label collision avoidance and occlusion (hide labels behind the model).
- Share one loaded asset between duplicate models (instancing).
- Compressed textures (KTX2/Basis) to cut GPU memory and load time.
- Keep models across rotation (ViewModel or `configChanges`).
- Re-enable R8 with proper keep rules to shrink the APK further.