"""Builds the 3D trainer model for the Quest app from Mixamo FBX downloads.

Combines one Mixamo character with several animations into a single GLB: the mesh once, each FBX's
animation as a named clip, textures downsized to keep the APK small.

The FBX inputs and the GLB output are NOT part of this public repo (Mixamo's license allows shipping
them inside the app, not redistributing the files). Default locations:
    input:  G:/Projects/health-tracker/mixamo/*.fbx
    output: G:/Projects/health-tracker/quest-assets/trainer.glb

Run with Blender (portable build in G:/Apps/Blender):
    G:/Apps/Blender/blender.exe --background --factory-startup --python tools/build_trainer_glb.py
    # optional: -- <mixamo dir> <output.glb>
"""

import os
import sys

import bpy

# Every *.fbx in the input folder becomes a clip named after the file in lower case with dashes
# ("High Knees.fbx" -> "high-knees"), except these older downloads that keep their app names.
# Idle.fbx is required: it provides the mesh. Other files may be downloaded "Without Skin".
RENAMED = {
    "Air Squat.fbx": "squat",
    "Push Up.fbx": "push-up",
    # Mixamo's names for the closest matches to the app's exercises:
    "Bicycle Crunch.fbx": "crunch",
    "Punch Combo.fbx": "shadow-boxing",
    "Quick Steps.fbx": "skaters",
    "Jogging.fbx": "jog-in-place",
    "Arm Stretching.fbx": "arm-circles",
}
MAX_TEXTURE_PX = 1024
# Mixamo's FBX units come out ~2x too big; scale the character to a normal standing height (m).
TARGET_HEIGHT_M = 1.78

args = sys.argv[sys.argv.index("--") + 1 :] if "--" in sys.argv else []
src_dir = args[0] if len(args) > 0 else "G:/Projects/health-tracker/mixamo"
out_path = args[1] if len(args) > 1 else "G:/Projects/health-tracker/quest-assets/trainer.glb"

bpy.ops.wm.read_factory_settings(use_empty=True)


def import_fbx(path):
    before = set(bpy.data.objects)
    bpy.ops.import_scene.fbx(filepath=path, use_anim=True, automatic_bone_orientation=False)
    new = [o for o in bpy.data.objects if o not in before]
    arm = next(o for o in new if o.type == "ARMATURE")
    return arm, new


def clip_name(fname):
    return RENAMED.get(fname) or "-".join(os.path.splitext(fname)[0].lower().split())


fbx_files = sorted(f for f in os.listdir(src_dir) if f.lower().endswith(".fbx"))
if "Idle.fbx" not in fbx_files:
    sys.exit(f"Idle.fbx is missing from {src_dir}")
fbx_files.remove("Idle.fbx")
CLIPS = {"idle": "Idle.fbx", **{clip_name(f): f for f in fbx_files}}

main_arm = None
actions = {}
for i, (clip, fname) in enumerate(CLIPS.items()):
    path = os.path.join(src_dir, fname)
    arm, objs = import_fbx(path)
    action = arm.animation_data.action
    action.name = clip
    action.use_fake_user = True
    actions[clip] = action
    if i == 0:
        main_arm = arm
    else:
        # Keep only the animation; the character comes from the first file.
        for o in objs:
            bpy.data.objects.remove(o, do_unlink=True)
    print(f"imported {fname} as clip '{clip}' ({int(action.frame_range[1] - action.frame_range[0])} frames)")

# Measure the standing height in the idle pose (posed vertices, world space) and scale to fit.
scene = bpy.context.scene
scene.frame_set(int(actions["idle"].frame_range[0]))
dg = bpy.context.evaluated_depsgraph_get()
zs = []
for o in bpy.data.objects:
    if o.type == "MESH" and o.find_armature() == main_arm:
        e = o.evaluated_get(dg)
        me = e.to_mesh()
        zs += [(e.matrix_world @ v.co).z for v in me.vertices]
        e.to_mesh_clear()
height = max(zs) - min(zs)
factor = TARGET_HEIGHT_M / height
main_arm.scale = main_arm.scale * factor
print(f"height {height:.2f} m -> {TARGET_HEIGHT_M} m (scale x{factor:.3f})")

# One NLA track per clip so the glTF exporter writes each as its own named animation.
ad = main_arm.animation_data
slot = ad.action_slot if hasattr(ad, "action_slot") else None
ad.action = None
for clip, action in actions.items():
    track = ad.nla_tracks.new()
    track.name = clip
    strip = track.strips.new(clip, int(action.frame_range[0]), action)
    if slot is not None and hasattr(strip, "action_slot") and action.slots:
        strip.action_slot = action.slots[0]
    track.mute = True

# Remove meshes/materials/images left over from the skipped imports, then shrink textures.
bpy.ops.outliner.orphans_purge(do_recursive=True)
for img in bpy.data.images:
    w, h = img.size
    if max(w, h) > MAX_TEXTURE_PX:
        f = MAX_TEXTURE_PX / max(w, h)
        img.scale(max(1, int(w * f)), max(1, int(h * f)))
        print(f"texture {img.name}: {w}x{h} -> {img.size[0]}x{img.size[1]}")

os.makedirs(os.path.dirname(out_path), exist_ok=True)
bpy.ops.export_scene.gltf(
    filepath=out_path,
    export_format="GLB",
    export_animations=True,
    export_animation_mode="NLA_TRACKS",
    export_image_format="JPEG",
    export_image_quality=85,
    export_yup=True,
    export_apply=False,
)
print(f"wrote {out_path} ({os.path.getsize(out_path) / 1e6:.1f} MB)")
