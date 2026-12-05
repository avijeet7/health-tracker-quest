"""Builds the 3D trainer models for the Quest app from Mixamo FBX downloads.

Each Mixamo character is one folder of FBX files and becomes one GLB: the mesh once, each FBX's
animation as a named clip, matte materials, textures downsized to keep the APK small. The app lists
every GLB in trainers/ and lets the user pick one.

The FBX inputs and the GLB outputs are NOT part of this public repo (Mixamo's license allows
shipping them inside the app, not redistributing the files). Default locations:
    input:  G:/Projects/health-tracker/mixamo/<Character>/*.fbx   (one folder per character)
    output: G:/Projects/health-tracker/quest-assets/trainers/<character>.glb

Run with Blender (portable build in G:/Apps/Blender):
    G:/Apps/Blender/blender.exe --background --factory-startup --python tools/build_trainer_glb.py
    # optional: -- <mixamo dir> <output dir>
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
    "Boxing.fbx": "shadow-boxing",
}
# Files whose name starts with one of these become that clip (None: not used by the app, skipped).
# Files that map to the same clip play one after the other, in file name order: Mixamo's left
# then right "Kneeing Soccerball" make one alternating high-knees loop.
PREFIXES = {
    "Kneeing Soccerball": "high-knees",
    "Start Plank": None,
}
MAX_TEXTURE_PX = 1024
# Mixamo's FBX units come out ~2x too big; scale the character to a normal standing height (m).
TARGET_HEIGHT_M = 1.78

# Mixamo's materials drive Metallic/Roughness/Specular from a gloss map, which makes the character
# look like shiny plastic under the headset's lighting. Skin and cloth are matte: fixed values.
MATTE_ROUGHNESS = 0.8
MATTE_SPECULAR = 0.2

args = sys.argv[sys.argv.index("--") + 1 :] if "--" in sys.argv else []
mixamo_dir = args[0] if len(args) > 0 else "G:/Projects/health-tracker/mixamo"
out_dir = args[1] if len(args) > 1 else "G:/Projects/health-tracker/quest-assets/trainers"


def import_fbx(path):
    before = set(bpy.data.objects)
    bpy.ops.import_scene.fbx(filepath=path, use_anim=True, automatic_bone_orientation=False)
    new = [o for o in bpy.data.objects if o not in before]
    arm = next(o for o in new if o.type == "ARMATURE")
    return arm, new


def clip_name(fname):
    if fname in RENAMED:
        return RENAMED[fname]
    for prefix, clip in PREFIXES.items():
        if fname.startswith(prefix):
            return clip
    return "-".join(os.path.splitext(fname)[0].lower().split())


def make_matte():
    for mat in bpy.data.materials:
        if not mat.node_tree:
            continue
        for node in mat.node_tree.nodes:
            if node.type != "BSDF_PRINCIPLED":
                continue
            for name, value in (
                ("Metallic", 0.0),
                ("Roughness", MATTE_ROUGHNESS),
                ("Specular IOR Level", MATTE_SPECULAR),
            ):
                socket = node.inputs.get(name)
                if socket is None:
                    continue
                for link in list(socket.links):
                    mat.node_tree.links.remove(link)
                socket.default_value = value


def build(src_dir, out_path):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    fbx_files = sorted(f for f in os.listdir(src_dir) if f.lower().endswith(".fbx"))
    if "Idle.fbx" not in fbx_files:
        print(f"skipping {src_dir}: no Idle.fbx")
        return
    fbx_files.remove("Idle.fbx")
    clips = {"idle": ["Idle.fbx"]}
    for f in fbx_files:
        clip = clip_name(f)
        if clip is None:
            print(f"skipping {f}: not used by the app")
            continue
        clips.setdefault(clip, []).append(f)

    main_arm = None
    actions = {}  # clip -> its actions, played in sequence
    for i, (clip, fname) in enumerate((c, f) for c, files in clips.items() for f in files):
        path = os.path.join(src_dir, fname)
        arm, objs = import_fbx(path)
        action = arm.animation_data.action
        action.name = clip
        action.use_fake_user = True
        actions.setdefault(clip, []).append(action)
        if i == 0:
            main_arm = arm
        else:
            # Keep only the animation; the character comes from the first file.
            for o in objs:
                bpy.data.objects.remove(o, do_unlink=True)
        print(f"imported {fname} as clip '{clip}' ({int(action.frame_range[1] - action.frame_range[0])} frames)")

    # Measure the standing height in the idle pose (posed vertices, world space) and scale to fit.
    scene = bpy.context.scene
    scene.frame_set(int(actions["idle"][0].frame_range[0]))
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
    for clip, clip_actions in actions.items():
        track = ad.nla_tracks.new()
        track.name = clip
        start = int(clip_actions[0].frame_range[0])
        for n, action in enumerate(clip_actions):
            strip = track.strips.new(f"{clip}-{n}", start, action)
            if slot is not None and hasattr(strip, "action_slot") and action.slots:
                strip.action_slot = action.slots[0]
            start = int(strip.frame_end)
        track.mute = True

    # Matte materials first, so the gloss textures they no longer use are purged below.
    make_matte()

    # Remove meshes/materials/images left over from the skipped imports and gloss maps, then shrink textures.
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


def model_id(folder):
    return "-".join(folder.lower().split())


characters = sorted(
    d for d in os.listdir(mixamo_dir) if os.path.isfile(os.path.join(mixamo_dir, d, "Idle.fbx"))
)
if not characters:
    sys.exit(f"No character folders with an Idle.fbx in {mixamo_dir}")
for character in characters:
    print(f"=== {character}")
    build(os.path.join(mixamo_dir, character), os.path.join(out_dir, model_id(character) + ".glb"))
