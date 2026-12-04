# Research: tools to use with Avatar Poser

Researched 2026-12-04. Avatar Poser's contract is simple — **GLB/glTF in,
BVH motion in, pose JSON + PNG out** — so every tool below is judged by how
cleanly it feeds that contract (or a future native version of the app).
Prices/licenses were checked against the sources cited at the end; they
change, so re-check before buying anything.

## Shortlist (start here)

1. **Blender** — the hub. Converts `.blend`/FBX/OBJ to GLB, imports BVH
   natively, retargets with the free Rokoko add-on or Auto-Rig Pro. Free.
2. **Mixamo** — fastest free source of rigged humanoids + a big motion
   library. Export FBX → Blender → GLB for Avatar Poser; BVH-shaped motion
   via Blender. Free with an Adobe ID.
3. **glTF Transform** — shrink/optimise GLBs before putting them on a phone.
   Free, MIT.
4. **Rokoko Studio (Basic)** — cheapest clean path from video/suit mocap to
   real BVH files Avatar Poser can load directly. Free Starter is FBX-only;
   BVH export starts on Basic (~$10/mo billed annually).
5. **AccuRIG** — free auto-rigging for humanoid meshes Mixamo rejects, with
   finger rigs. Windows, FBX/USD out → Blender → GLB.
6. **SceneView (Filament)** — the leading candidate if Avatar Poser ever
   goes native: Compose + Filament + glTF on Android, Apache 2.0.

## Tool by tool

### Blender — authoring hub & the `.blend` answer
- **What:** Full 3D DCC: modelling, Rigify rigging, animation, and the
  official glTF exporter. Natively imports BVH (File → Import → Motion
  Capture (.bvh)) and FBX; the free Rokoko Studio Live plug-in adds
  retargeting (with Mixamo/UE presets) and live mocap streaming; Auto-Rig
  Pro (~$40–50, paid add-on) adds stronger rigging + Remap retargeting.
- **Pairs with Avatar Poser:** It *is* the `.blend` route — open `.blend`,
  File → Export → glTF 2.0 (.glb), load in the app. Also: import BVH,
  retarget/clean it, export an animated GLB whose clip plays in-app; or
  export BVH for the app's own retargeter. A future server build could run
  Blender headless (`blender -b file.blend --python export_glb.py`) to
  convert `.blend` uploads automatically — the only honest way to "load"
  `.blend`.
- **Cost/license:** Free, GPL. Your exported models/animations are yours.

### Mixamo (Adobe) — free rigs + motion library
- **What:** Web auto-rigger for bipedal humanoids (upload FBX/OBJ/ZIP) plus
  a large royalty-free motion-capture animation library.
- **Pairs:** Rig a mesh → download FBX with a clip → Blender → GLB into
  Avatar Poser. Or download clips, convert to BVH in Blender, and use the
  app's BVH loader so one motion file can drive *any* rig in the app.
  Bone names (`mixamorig:`) are the naming scheme the app's presets and
  BVH role-matching are tuned for.
- **Cost/license:** Free with an Adobe ID (no Creative Cloud subscription);
  content is royalty-free for personal/commercial projects, but may not be
  redistributed as standalone assets. Humanoids only; no GLB upload.

### AccuRIG (Reallusion) — free auto-rigging, better hands
- **What:** Standalone auto-rigger: place/adjust joint guides on an A/T-pose
  humanoid (FBX/OBJ in), get a skeleton + skin weights, including a hand rig
  with selectable finger count. Pairs with the ActorCore motion store.
- **Pairs:** Rig → export FBX → Blender → GLB → Avatar Poser. Useful when
  Mixamo fails (stylised proportions, scans) or fingers matter (Bento-style
  hands, sign language, instruments).
- **Cost/license:** Free download (Reallusion account; Windows). No skin
  weight editing in the free version; some ActorCore motions are paid.

### Rokoko Studio + Rokoko Blender plug-in — mocap in, BVH out
- **What:** Records motion from Rokoko Smartsuit/Smartgloves/face capture,
  or from ordinary video (Vision AI); cleanup filters, retargeting, live
  streaming (including into Blender via the free plug-in).
- **Pairs:** Export **BVH** → load straight into Avatar Poser and retarget
  onto any rig. Or stream into Blender, bake onto a character, export GLB.
  Text-to-motion in Rokoko Create is a fast way to prototype a pose clip.
- **Cost/license:** Starter free forever (FBX export, 30 s/mo Vision AI).
  **BVH export needs Basic** (~$10/mo billed annually / $12 monthly);
  Plus (~$20/mo annual) adds livestreaming; Pro (~$50/mo annual) adds face
  capture + CSV. Hardware (suit/gloves) is a separate purchase.

### Cascadeur — physics-aware keyframe posing/animation
- **What:** Desktop character animation built around AI AutoPosing (drag a
  few control points, the network infers the body) and AutoPhysics
  (centre-of-mass/ballistic cleanup), plus video mocap and mocap unbaking.
- **Pairs:** Pose/animate a rigged character properly on desktop, export
  FBX/glTF (paid tiers), convert to GLB for Avatar Poser — or bake motion
  to BVH via Blender for the app's retargeter. Good "big sibling" for
  poses that need to look physically right (jumps, falls, fights).
- **Cost/license:** Free tier is non-commercial and exports only `.casc`.
  Indie ~$19/mo or $96/yr (FBX/DAE/USD/glTF export, <$100k revenue);
  Pro ~$49/mo or $396/yr.

### DeepMotion (honourable mention) — video → motion in the browser
- **What:** Cloud video mocap (Animate 3D) with FBX/BVH/glTF export.
- **Pairs:** Phone video → BVH → Avatar Poser, no suit and no desktop.
- **Cost/license:** Freemium with monthly credits; paid tiers for volume
  and commercial use. (Surfaced in the Cascadeur comparisons cited below.)

### VRChat / Second Life Bento rig tools — avatar ecosystems
- **What:** VRChat avatars are Unity projects uploaded with the VRChat SDK
  (VRM files do *not* load in VRChat directly). Second Life's Bento
  skeleton extends the classic SL rig with finger, face, tail and wing
  bones; Blender tooling such as Avastar (paid) targets it, and the SL
  wiki documents the Bento bone set.
- **Pairs:** A Bento-rigged or VRChat-rigged character exported as GLB
  poses in Avatar Poser like any other rig — the app's role-matcher covers
  the standard humanoid bones; extra Bento bones (fingers, tail, wings)
  appear in the bone list and are slider/drag posable even though presets
  only drive the core body. Pose JSON can serve as a reference pose sheet
  when building matching animations in Blender for upload to SL/VRChat.
- **Cost/license:** VRChat SDK free (VRChat account + Unity); Avastar is a
  paid Blender add-on; Bento itself is Linden Lab's open skeleton spec.

### UniVRM / VRM — standardised humanoid avatars
- **What:** VRM is a glTF-2.0-based avatar format (humanoid bone map,
  expressions, spring bones, licence metadata). UniVRM is the MIT-licensed
  Unity implementation for importing/exporting VRM 0.x and 1.0 and glTF.
- **Pairs:** A `.vrm` *is* a GLB with extra extensions — rename a copy to
  `.glb` and Avatar Poser can pose the mesh/skeleton today (expressions and
  spring bones are ignored). UniVRM in Unity is the route to author or fix
  VRM metadata. A natural future feature: read VRM's humanoid bone map for
  perfect BVH retargeting instead of name heuristics.
- **Cost/license:** Free, MIT (UniVRM); VRM spec is royalty-free.

### three.js (current engine) vs Babylon.js — web runtimes
- **What:** three.js (MIT) is a lean WebGL rendering library with add-on
  loaders — GLTFLoader and BVHLoader are exactly what Avatar Poser's page
  is built on. Babylon.js (Apache 2.0) is a fuller engine with official
  tooling (inspector, node material editor, physics) and a strong glTF
  loader, including skeleton/animation support and a VRM loader ecosystem.
- **Pairs:** Staying on three.js keeps the Android APK tiny and the web and
  Android posers identical. Babylon is the fallback if the poser outgrows
  three.js add-ons (e.g. needing its inspector or WebGPU path).
- **Cost/license:** Both free/open-source; no paid tiers.

### SceneView + Filament — the future native Android renderer
- **What:** SceneView is a declarative 3D/AR library for Jetpack Compose
  built on Google's Filament PBR renderer + ARCore; it loads glTF/GLB
  models with animations. Apache 2.0, actively released (4.x).
- **Pairs:** This is the migration path if WebView performance or offline
  three.js bundling becomes a problem: same GLB assets, native Compose UI,
  Filament rendering (the same engine family Joe's Linkpoint viewers use),
  plus an AR mode ("see your posed avatar in the room") that WebView can't
  do well. Bone-level posing would need custom work on top of Filament's
  skinning — the main reason it is a *future* option, not today's build.
- **Cost/license:** Free, Apache 2.0.

### glTF Transform (+ gltfpack / meshoptimizer) — asset dieting
- **What:** glTF Transform is an MIT-licensed SDK/CLI for reading, editing
  and optimising glTF: prune, dedup, Draco/Meshopt compression, texture
  resize/WebP/KTX2. gltfpack (meshoptimizer, MIT) does similar optimisation
  in one command.
- **Pairs:** Run models through it *before* the phone: smaller GLBs load
  faster and OOM less in a WebView. Example:
  `npx @gltf-transform/cli optimize in.glb out.glb --compress meshopt --texture-compress webp`
  Careful: keep `--simplify` off (or gentle) on rigged characters unless
  you have checked the skinning afterwards.
- **Cost/license:** Free, MIT.

### Also worth knowing
- **Mesh2Motion** — free/open-source (MIT code) browser auto-rigger +
  animation library in the Mixamo mould, with quadruped/creature skeletons
  (fox, horse, dragon…) and GLB/FBX export. The creature angle makes it
  interesting for non-humanoid avatars Avatar Poser can already pose.
- **Auto-Rig Pro (Blender add-on, ~$40–50)** — the paid step up for
  rigging + BVH/FBX retargeting inside Blender.
- **ThreeD Pose Tracker / EasyMocap** — phone/video pose capture that can
  export BVH; a cheap way to feed the app's BVH loader.

## Recommended pipeline (putting it together)

```text
Mesh (any source)
  → rig it:      Mixamo (free, humanoid) | AccuRIG (free, fingers) | Blender/Rigify
  → convert:     Blender → GLB   (this is also the whole .blend story)
  → slim it:     glTF Transform (meshopt + webp textures)
  → pose it:     Avatar Poser (drag bones, sliders, presets)
  → animate it:  BVH from Rokoko / DeepMotion / CMU-style libraries → Avatar Poser retargeter
                 or bake in Blender/Cascadeur → animated GLB
  → share it:    pose JSON + PNG out of Avatar Poser; GLB onward to
                 Second Life / VRChat (via Blender/Unity + UniVRM as needed)
```

## Sources (checked 2026-12-04)

- Rokoko pricing (Starter free/FBX; Basic $10/mo annual adds BVH):
  https://www.rokoko.com/pricing
- Cascadeur plans (Free `.casc`-only; Indie $19/mo or $96/yr; Pro $49/mo or $396/yr):
  https://useaiforx.com/tool/cascadeur/
- AccuRIG (free, FBX/USD export, hand rigs) and Mesh2Motion (open source, GLB/FBX):
  https://starterloot.com/guides/how-to-rig-an-ai-3d-model-for-free/
- Mixamo (free with Adobe ID, humanoids, FBX/OBJ upload, royalty-free content):
  https://voyager.so/blog/mixamo-alternative
- Blender BVH import + Rokoko/Auto-Rig Pro retargeting add-ons:
  https://mocaponline.com/blogs/mocap-news/blender-animation-addons-guide
- SceneView (Compose + Filament + ARCore, Apache 2.0, glTF):
  https://github.com/SceneView/sceneview
- UniVRM (MIT, VRM 0.x/1.0 + glTF import/export in Unity):
  https://univrm.com/what-is-univrm/
- VRM format (glTF-based; a .vrm renamed to .glb opens as a plain model; VRChat needs its Unity SDK):
  https://streamskins.net/what-is-a-vrm-model/
- glTF Transform (MIT SDK/CLI for glTF optimisation):
  https://raw.githubusercontent.com/donmccurdy/glTF-Transform/main/README.md
- Babylon.js (Apache 2.0) vs three.js (MIT) licences and glTF support:
  https://gmi.software/blog/babylonjs-vs-threejs
