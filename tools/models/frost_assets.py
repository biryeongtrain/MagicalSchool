"""Convert the supplied Animated Java models to self-contained BetterModel assets."""

import argparse
import json
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/magicalschool/models"
AXES = ("x", "y", "z")
CUBE = ("name", "uuid", "type", "box_uv", "from", "to", "origin", "rotation", "inflate", "faces", "uv_offset")
GROUP = ("name", "uuid", "origin", "rotation")
TEXTURE = ("name", "uuid", "width", "height", "uv_width", "uv_height", "source")


def fields(obj, names):
    return {key: obj[key] for key in names if key in obj}


def convert(blueprint, name):
    model = {
        "meta": {"format_version": "5.0", "model_format": "free", "box_uv": False},
        "name": name,
        "resolution": blueprint["resolution"],
        "elements": [fields(cube, CUBE) for cube in blueprint["elements"] if cube["type"] == "cube"],
        "groups": [],
        "outliner": [],
        "textures": [fields(texture, TEXTURE) for texture in blueprint["textures"]],
        "animations": [],
    }

    cubes = {cube["uuid"] for cube in model["elements"]}

    def outline(node):
        if isinstance(node, str):
            return node if node in cubes else None
        group = fields(node, GROUP)
        model["groups"].append(group)
        children = [outline(child) for child in node["children"]]
        return {"uuid": group["uuid"], "children": [child for child in children if child is not None]}

    model["outliner"] = [outline(node) for node in blueprint["outliner"]]
    bones = {group["uuid"] for group in model["groups"]}
    for source in blueprint["animations"]:
        animation = fields(source, ("uuid", "name", "loop", "length", "snapping"))
        animation["animators"] = {}
        for bone, animator in source["animators"].items():
            if bone not in bones:
                continue
            keys = []
            for source_key in animator["keyframes"]:
                if source_key["channel"] in {"position", "rotation", "scale"}:
                    key = fields(source_key, ("uuid", "channel", "time", "interpolation"))
                    key["data_points"] = [{axis: str(float(point[axis])) for axis in AXES}
                                          for point in source_key["data_points"]]
                    keys.append(key)
            animation["animators"][bone] = {"name": animator["name"], "type": "bone", "keyframes": keys}
        model["animations"].append(animation)
    return model


def penguin_cast(model):
    # A short lean back and flipper spread, followed by a forward beak snap.
    poses = {
        "torso": [(0, (0, 0, 0)), (.62, (-12, 0, 0)), (.94, (23, 0, 0)), (1.25, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (.62, (-14, 0, 0)), (.94, (17, 0, 0)), (1.25, (0, 0, 0))],
        "wing_r": [(0, (0, 0, 3)), (.65, (-16, 0, 49)), (.94, (14, 0, 26)), (1.25, (0, 0, 3))],
        "wing_l": [(0, (0, 0, -3)), (.65, (-16, 0, -49)), (.94, (14, 0, -26)), (1.25, (0, 0, -3))],
    }
    animators = {}
    for bone in model["groups"]:
        name = bone["name"]
        if name in poses:
            animators[bone["uuid"]] = {
                "name": name, "type": "bone",
                "keyframes": [
                    {"uuid": str(uuid5(NAMESPACE_URL, f"magicalschool/penguin/cast/{name}/{time}")),
                     "channel": "rotation", "time": time, "interpolation": "catmullrom",
                     "data_points": [dict(zip(AXES, map(str, point)))]}
                    for time, point in poses[name]
                ],
            }
    model["animations"].append({"name": "cast", "loop": "once", "length": 1.25, "animators": animators,
                                "uuid": str(uuid5(NAMESPACE_URL, "magicalschool/penguin/cast"))})


def iceologer_cast(model):
    # The converted rig faces -Z. Pitch the casting hands forward from the hanging pose.
    for animation in model["animations"]:
        if animation["name"] in ("summon_floating", "summon_spikes"):
            for bone in animation["animators"].values():
                if bone["name"] in ("left_arm", "right_arm"):
                    for frame in bone["keyframes"]:
                        if frame["channel"] == "rotation":
                            for point in frame["data_points"]:
                                point["x"] = str(-float(point["x"]))


def flying_shard(spike):
    name = "magicalschool_ice_shard"
    root = spike["outliner"][0]
    core = {child for child in root["children"] if isinstance(child, str)}
    cubes = []
    for original in spike["elements"]:
        if original["uuid"] in core and original["name"] != "flat":
            cube = dict(original)
            for key in ("from", "to", "origin"):
                x, y, z = cube[key]
                cube[key] = [x, y + 25, z]
            cubes.append(cube)
    return {**spike, "name": name, "elements": cubes, "animations": [],
            "groups": [{"uuid": root["uuid"], "name": "shard", "origin": [0, 0, 0]}],
            "outliner": [{"uuid": root["uuid"], "children": [cube["uuid"] for cube in cubes]}]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, help="Directory with the three original .ajblueprint files")
    args = parser.parse_args()
    models = {}
    for name in ("ice_spike", "ice_spike_small", "penguin", "ice_cluster", "iceologer"):
        original = json.loads((args.directory / f"{name}.ajblueprint").read_text())
        models[name] = convert(original, f"magicalschool_{name}")
    penguin_cast(models["penguin"])
    iceologer_cast(models["iceologer"])
    models["ice_shard"] = flying_shard(models["ice_spike"])
    OUT.mkdir(parents=True, exist_ok=True)
    for model in models.values():
        (OUT / f'{model["name"]}.bbmodel').write_text(json.dumps(model, separators=(",", ":")) + "\n")


if __name__ == "__main__":
    main()
