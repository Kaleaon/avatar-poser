# Avatar Poser

Pose any rigged 3D model on your phone. Avatar Poser is the Android version
of the 3D Model Poser web app: a small Kotlin shell hosting a three.js poser
page in a WebView, with native Android file picking and Downloads saving.

## Features

- Load a rigged **GLB / glTF** model (file picker or drag-and-drop in the web app)
- **Drag bones in 3D** — tap a glowing joint and drag to bend it; Shift/two-finger drag twists
- **Bone list + X/Y/Z rotation sliders** for precise posing
- **Preset poses** — Bind/T-Pose, A-Pose, Wave hello, Walking, Running, Sitting, Superhero
  (matched to bones by role, so Mixamo/Rigify-style names work)
- **BVH motion** — load a `.bvh`, it is retargeted onto the loaded rig by bone
  name, then body-part role/side; play, pause and scrub, then tweak any frame
- Play built-in animation clips that ship inside a GLB
- **Export** the current pose as **JSON** and a **PNG snapshot** (saved to the
  device Downloads folder via the native bridge); re-import pose JSON later
- A built-in procedural demo figure, so the app is posable before you load anything

## Formats

| Direction | Format | Notes |
|---|---|---|
| In | GLB / glTF | Rigged models, with or without baked animation clips |
| In | BVH | Motion capture; retargeted onto the current rig |
| In | Pose JSON | Poses previously exported from Avatar Poser |
| Out | Pose JSON | Per-bone quaternions, keyed by bone name |
| Out | PNG | Snapshot of the current view |
| Via Blender | .blend | **No app or web page can read `.blend` natively.** Open it in Blender, File → Export → glTF 2.0 (.glb), then load the .glb. The app shows these steps when you pick a .blend file. A server-side headless-Blender converter is a future option — see RESEARCH.md. |

## How it works

- `app/src/main/java/app/avatarposer/MainActivity.kt` — plain `Activity`
  (no AndroidX), WebView setup, file-chooser plumbing, and the
  `AvatarPoser` JavaScript bridge that writes exports to Downloads
  (MediaStore on Android 10+).
- `app/src/main/assets/poser.html` — the whole poser: three.js scene,
  GLTFLoader, BVHLoader + retargeting, presets, export. It loads three.js
  from the unpkg CDN, so the first launch needs internet; the APK itself
  stays small.

## Bug reporting

Fully hands-off, same system as the rest of the family: crashes, native
errors, WebView console errors, and page JS errors are captured by
`BugReporter.kt`, redacted (passwords / tokens / keys stripped at capture
time), queued on disk first, and POSTed silently in the background to
`https://bug-report-endpoint.kalaeon.workers.dev/report`. A report leaves
the on-device queue only when the server accepts it; offline reports go
out at the next launch. The page's **Report bug** button files a manual
report the same way. No mail composer, no tap-to-send, no account.

The ingest key reaches the app as `BuildConfig.BUG_REPORT_KEY`: CI fills
it from the repo's `BUG_REPORT_KEY` GitHub Actions secret (set 2026-12-04,
verified in the repo's secrets list). It is a write-only key for this one
endpoint. Builds without it (forks, local dev) queue reports on-device
and never crash over it.

## Building

CI is the supported build path: push to `main` and the
**Build APK** GitHub Actions workflow builds debug and (unsigned) release
APKs and uploads them as workflow artifacts.

Locally (needs JDK 17 + Gradle 8.9 + Android SDK 34):

```sh
gradle :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Companion tools

See [RESEARCH.md](RESEARCH.md) for the researched tool chain around Avatar
Poser — Blender, Mixamo, AccuRIG, Rokoko, Cascadeur, UniVRM/VRM, Bento rigs
for Second Life / VRChat, glTF Transform, and the native-renderer options
(SceneView/Filament, Babylon.js) for a future version.

## License

MIT — see [LICENSE](LICENSE).
