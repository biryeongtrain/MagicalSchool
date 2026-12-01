"""Build Andlist's Blockbench rig from the BetterModel 3.5.1 MIT player rig."""
import argparse
import base64
import json
import uuid
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parents[2]
OUT = HERE / "src/main/resources/magicalschool/skins/magicalschool_andlist.bbmodel"

BONES = {
    "root": "player_root", "hip": "phip_hip", "chest": "pc_chest", "head": "h_ph_head",
    "right": "pra_right_arm", "rf": "prfa_right_forearm", "left": "pla_left_arm",
    "lf": "plfa_left_forearm", "rleg": "prl_right_leg", "lleg": "pll_left_leg",
    "rshin": "prfl_right_foreleg", "lshin": "plfl_left_foreleg",
}
ARM_UV = {"right": ((40, 16), (40, 32)), "rf": ((40, 16), (40, 32)),
          "left": ((32, 48), (48, 48)), "lf": ((32, 48), (48, 48))}

# The skin faces local -Z. Positive shoulder and elbow X bring a hanging arm forward.
REST = {"right": (4, 0, 3), "left": (4, 0, -3), "rf": (6, 0, 0), "lf": (6, 0, 0)}
# Fraction of the warning, then the authored pose on each side of its arc.
WINDUP = {"wave": 1.30, "pillars": 1.80, "ring": 1.60, "wall": 2.00, "blades": 1.20,
          "cross": 1.90, "fracture": 2.20, "shower": 1.90}
CHARGES = {
    "wave": [
        (.16, {"root": (0, -14, -5), "right": (23, -5, 25), "rf": (37, 0, 14),
               "left": (-15, 0, -17), "head": (-2, 10, 4), "shift": (-.65, -.25, 0)}),
        (.47, {"root": (0, -23, -6), "chest": (-8, -18, 2), "right": (111, -12, 29),
               "rf": (57, 0, 8), "left": (8, 3, -25), "head": (1, 30, 4), "shift": (-1, .6, 0)}),
        (.79, {"root": (0, -15, 1), "chest": (-5, -24, -5), "right": (82, -31, 17),
               "rf": (42, 0, 12), "left": (-18, 4, -23), "head": (-7, 30, 2), "rleg": (-6, 0, 0),
               "shift": (-.7, .85, 0)}),
        (1, {"root": (0, -9, 1), "chest": (-4, -18, -4), "right": (83, -26, 13),
             "rf": (25, 0, 7), "left": (-12, 4, -23), "head": (-4, 22, 1), "shift": (-.5, 1, 0)}),
    ],
    "pillars": [
        (.16, {"root": (3, 3, 0), "chest": (11, 0, 2), "head": (14, -1, 0),
               "right": (30, 11, 19), "left": (34, -12, -20), "rf": (13, 0, 3), "lf": (17, 0, -4),
               "rleg": (-9, 0, 3), "rshin": (15, 0, 0), "shift": (0, -.85, 0)}),
        (.46, {"root": (-4, 5, 1), "right": (72, 0, 71), "left": (75, 0, -65),
               "rf": (33, 0, 5), "lf": (28, 0, -5), "head": (-10, -5, 0), "shift": (0, .75, 0)}),
        (.78, {"root": (-6, -4, -2), "chest": (-3, 0, 1), "right": (143, -12, 19),
               "left": (130, 11, -24), "rf": (34, 0, 5), "lf": (38, 0, -5), "head": (-17, 4, 0),
               "lleg": (9, 0, -6), "lshin": (18, 0, 0), "shift": (0, 2.3, 0)}),
        (1, {"root": (-5, -6, -2), "chest": (-2, 0, 0), "right": (143, -7, 13),
             "left": (138, 8, -17), "rf": (24, 0, 6), "lf": (28, 0, -7), "head": (-12, 6, 1),
             "lleg": (8, 0, -5), "lshin": (16, 0, 0), "shift": (0, 2.7, 0)}),
    ],
    "ring": [
        (.17, {"root": (0, -18, -4), "chest": (5, -10, -5), "head": (9, 22, 1),
               "right": (36, 18, -12), "rf": (55, 0, 18), "left": (32, -10, -17), "lf": (40, 0, -8),
               "lleg": (6, 0, -7), "shift": (-.7, .2, 0)}),
        (.44, {"root": (0, -25, 1), "chest": (-7, -12, 5), "head": (-7, 30, 4),
               "right": (125, -10, 39), "rf": (41, 0, 1), "left": (-7, -6, -34),
               "rleg": (10, 0, 6), "rshin": (9, 0, 0), "shift": (-.95, 1.75, 0)}),
        (.75, {"root": (-3, 15, 3), "chest": (-6, 16, -4), "head": (-8, -23, -4),
               "right": (90, 9, 68), "rf": (27, 0, 5), "left": (137, 14, -24), "lf": (37, 0, -6),
               "rleg": (8, 0, 6), "lleg": (-5, 0, -5), "shift": (.55, 2.55, 0)}),
        (1, {"root": (-3, 19, 2), "chest": (-1, 10, -4), "head": (-6, -24, -4),
             "right": (77, 6, 64), "rf": (17, 0, 5), "left": (108, 11, -51), "lf": (24, 0, -6),
             "rleg": (6, 0, 6), "lleg": (-4, 0, -5), "shift": (.85, 2.65, 0)}),
    ],
    "wall": [
        (.15, {"root": (0, 21, -3), "chest": (0, 18, -4), "head": (6, -32, 2),
               "right": (32, -13, 29), "left": (19, -14, -22), "rf": (57, 0, 7), "lf": (37, 0, -7),
               "shift": (.7, 0, -.6)}),
        (.45, {"root": (-3, 5, 2), "chest": (-6, 7, 2), "head": (-4, -11, -2),
               "right": (61, -10, 70), "left": (40, 10, -62), "rf": (64, 0, 12), "lf": (59, 0, -12),
               "lleg": (10, 0, -7), "lshin": (13, 0, 0), "shift": (.5, .8, -.85)}),
        (.74, {"root": (-4, -12, 0), "chest": (-7, -10, 2), "head": (-6, 18, 0),
               "right": (50, -7, 45), "left": (58, 12, -41), "rf": (69, 0, 18), "lf": (62, 0, -9),
               "lleg": (9, 0, -5), "shift": (0, 1.35, -1.15)}),
        (1, {"root": (-2, -7, 0), "chest": (2, -7, 0), "head": (1, 12, 0),
             "right": (59, -13, 28), "left": (62, 10, -33), "rf": (63, 0, 12), "lf": (65, 0, -9),
             "rleg": (-7, 0, 5), "shift": (-.1, 1.5, -.75)}),
    ],
    "blades": [
        (.19, {"root": (0, 15, 4), "head": (2, -13, -2), "right": (29, -13, 59),
               "left": (45, 10, -61), "rf": (25, 0, 5), "lf": (28, 0, -4), "shift": (.65, .1, 0)}),
        (.49, {"root": (-6, -16, -6), "chest": (9, -11, 0), "head": (8, 24, 1),
               "right": (62, 24, -20), "left": (71, -16, 17), "rf": (65, 0, -24), "lf": (60, 0, 25),
               "rleg": (8, 0, 4), "lleg": (-5, 0, -8), "shift": (-.55, 1.5, 0)}),
        (.78, {"root": (-7, -23, -2), "chest": (6, -10, 0), "head": (-7, 28, 0),
               "right": (81, 17, -12), "left": (66, -17, 8), "rf": (53, 0, -23), "lf": (57, 0, 18),
               "lleg": (9, 0, -5), "lshin": (9, 0, 0), "shift": (-.25, 2.25, 0)}),
        (1, {"root": (-5, -13, -1), "chest": (2, -8, 0), "head": (-4, 18, 0),
             "right": (80, 15, 4), "left": (63, -13, -6), "rf": (38, 0, -19), "lf": (42, 0, 16),
             "lleg": (9, 0, -5), "shift": (0, 2.6, 0)}),
    ],
}
RELEASES = {
    "wave": [
        (0, {"root": (3, 15, -2), "chest": (11, 21, -4), "head": (-1, -24, 3),
             "right": (100, 24, 9), "rf": (4, 0, 1), "left": (-23, 0, -27), "shift": (.65, 1.15, .65)}),
        (.23, {"root": (0, 28, 1), "right": (63, 28, 53), "rf": (19, 0, 7), "left": (-9, 0, -35),
                "head": (2, -23, -1), "shift": (1.35, .9, .7)}),
    ],
    "pillars": [
        (0, {"root": (1, -1, 0), "chest": (2, 0, 0), "head": (-16, 1, 0),
             "right": (157, -5, 9), "left": (156, 5, -9), "rf": (3, 0, 0), "lf": (3, 0, 0),
             "lleg": (8, 0, -4), "shift": (0, 3.4, 0)}),
        (.26, {"root": (-5, 5, 0), "right": (104, -1, 71), "left": (112, 5, -78),
                "rf": (17, 0, 5), "lf": (12, 0, -10), "head": (-5, -4, 0), "shift": (0, 2.2, 0)}),
    ],
    "ring": [
        (0, {"root": (0, 23, 1), "chest": (-6, 11, -2), "head": (-8, -26, -2),
             "right": (57, 4, 79), "left": (56, -6, -80), "rf": (11, 0, 7), "lf": (12, 0, -17),
             "rleg": (8, 0, 5), "lleg": (-7, 0, -6), "shift": (1.1, 2.9, 0)}),
        (.29, {"root": (0, -6, -3), "chest": (-5, -12, 2), "head": (2, 12, 4),
                "right": (-2, -6, 53), "left": (23, 5, -74), "rf": (20, 0, 7), "lf": (24, 0, -14),
                "rleg": (5, 0, 4), "shift": (.4, 1.85, 0)}),
    ],
    "wall": [
        (0, {"root": (7, 7, 0), "chest": (11, 4, 0), "head": (-3, -11, 0), "right": (93, -13, 16),
             "left": (96, 12, -16), "rf": (4, 0, 3), "lf": (4, 0, -3), "rleg": (-12, 0, 6),
             "shift": (-.1, 2, 1.15)}),
        (.33, {"root": (0, 15, 2), "chest": (6, 11, -1), "head": (3, -22, -3), "right": (65, -5, 37),
                "left": (75, 9, -36), "rf": (15, 0, 6), "lf": (23, 0, -4), "shift": (.4, 1.5, .9)}),
    ],
    "blades": [
        (0, {"root": (-4, 11, 0), "chest": (-5, 14, 0), "head": (-3, -18, 1), "right": (42, -30, 79),
             "left": (47, 22, -64), "rf": (5, 0, 9), "lf": (8, 0, -13), "lleg": (10, 0, -7),
             "shift": (.3, 3, .2)}),
        (.29, {"root": (-3, 25, 3), "chest": (-3, 15, -2), "head": (1, -31, -3), "right": (16, -10, 69),
                "left": (16, 10, -55), "rf": (18, 0, 7), "lf": (21, 0, -8), "shift": (.9, 2.2, .3)}),
    ],
}
CHARGES.update({
    "cross": [(.24, {"root": (0, -18, -5), "right": (49, 12, 41), "left": (44, -9, -40),
                      "rf": (20, 0, 6), "lf": (25, 0, -9), "head": (0, 16, 2), "shift": (-.5, .15, 0)}),
              (.56, {"root": (0, 10, 3), "right": (105, 22, -26), "left": (91, -27, 25),
                      "rf": (39, 1, -13), "lf": (47, -2, 16), "head": (-6, -16, 0), "shift": (.4, 1.6, 0)}),
              (1, {"root": (-7, 0, 0), "right": (88, 13, -19), "left": (94, -16, 21),
                   "rf": (48, 0, -17), "lf": (42, 0, 16), "shift": (0, 2, 0)})],
    "fracture": [(.23, {"root": (0, 14, 5), "head": (3, -13, 0), "right": (66, 0, 29),
                         "left": (21, 0, -55), "rf": (37, -10, 3), "lf": (24, 8, -8), "shift": (.7, .7, 0)}),
                 (.58, {"root": (-4, -28, -4), "head": (-8, 31, 1), "right": (139, 6, 25),
                         "left": (78, 13, -55), "rf": (29, 0, -8), "lf": (33, 0, 8), "shift": (-.7, 2.6, 0)}),
                 (1, {"root": (-2, -11, -1), "chest": (6, 0, -5), "right": (99, 22, 62),
                      "left": (112, -13, -60), "rf": (32, 7, -5), "lf": (32, -7, 3), "shift": (0, 3.5, 0)})],
    "shower": [(.21, {"right": (35, 8, 27), "left": (31, -9, -22), "rf": (54, 0, 5),
                       "lf": (43, 0, -9), "head": (16, 0, 3), "chest": (9, 1, 0), "shift": (0, -.5, 0)}),
               (.62, {"root": (-2, 17, 5), "right": (116, 11, 31), "left": (123, -10, -24),
                       "rf": (42, 0, 9), "lf": (41, 0, -10), "head": (-18, -19, 0), "shift": (0, 2, 0)}),
               (1, {"root": (-6, 2, 0), "right": (148, 9, 14), "left": (149, -7, -13),
                    "rf": (16, 3, 3), "lf": (17, 0, -5), "head": (-15, 7, 0), "shift": (0, 2.8, 0)})],
})
RELEASES.update({
    "cross": [(0, {"root": (7, 0, -1), "chest": (8, 0, 1), "right": (80, -17, 74), "left": (85, 18, -75),
                    "rf": (4, 0, 7), "lf": (4, 0, -7), "shift": (0, 2.2, .5)}),
              (.25, {"root": (2, 13, 2), "right": (63, -7, 67), "left": (64, 5, -61),
                      "rf": (11, 0, 9), "lf": (16, 0, -8), "shift": (.4, 1.25, 0)})],
    "fracture": [(0, {"root": (3, 18, 5), "head": (-6, -21, -4), "right": (54, -8, 83), "left": (60, 11, -82),
                       "rf": (8, -3, 6), "lf": (9, 3, -7), "lleg": (9, 0, -5), "shift": (0, 3.2, 0)}),
                 (.3, {"root": (4, 24, 4), "right": (36, -14, 73), "left": (44, 14, -66),
                        "rf": (17, -6, 9), "lf": (21, 5, -5), "shift": (.7, 1.4, 0)})],
    "shower": [(0, {"root": (11, 0, 0), "right": (94, 12, 58), "left": (91, -11, -54),
                     "rf": (6, 0, 8), "lf": (7, 0, -9), "head": (8, 0, 0), "shift": (0, 2, .35)}),
               (.38, {"root": (3, -13, 0), "right": (47, 6, 53), "left": (55, -7, -54),
                       "rf": (24, 0, 12), "lf": (17, 0, -9), "head": (4, 14, -2), "shift": (0, .5, 0)})],
})
RELEASE_LENGTH = {"wave": .75, "pillars": .9, "ring": 1.0, "wall": .95, "blades": .9,
                  "cross": .85, "fracture": 1.1, "shower": .95}
POSE_RATE = 40


def uid(value):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "magicalschool/andlist/" + value))


def bezier_track(key_times, poses):
    """Convert the authored poses to monotone cubic Bezier segments and bake at 25 ms."""
    def tangent(k, axis):
        if k == 0 or k == len(poses) - 1:
            return 0
        left = (poses[k][axis] - poses[k - 1][axis]) / (key_times[k] - key_times[k - 1])
        right = (poses[k + 1][axis] - poses[k][axis]) / (key_times[k + 1] - key_times[k])
        return 2 * left * right / (left + right) if left * right > 0 else 0

    sample = 0
    for k, (start, end) in enumerate(zip(key_times, key_times[1:])):
        duration = end - start
        controls = []
        for axis in range(3):
            first, last = poses[k][axis], poses[k + 1][axis]
            controls.append((first, first + tangent(k, axis) * duration / 3,
                             last - tangent(k + 1, axis) * duration / 3, last))
        while sample / POSE_RATE < end - 1e-8:
            t = max(0, (sample / POSE_RATE - start) / duration)
            inv = 1 - t
            yield sample / POSE_RATE, tuple(
                inv ** 3 * a + 3 * inv ** 2 * t * b + 3 * inv * t ** 2 * c + t ** 3 * d
                for a, b, c, d in controls)
            sample += 1
    yield key_times[-1], poses[-1]


def clip(groups, name, loop, frames):
    animators = {}
    times = [time for time, _ in frames]
    for alias, bone in BONES.items():
        keys = []
        channels = [("rotation", alias, REST.get(alias, (0, 0, 0)))]
        if alias == "root":
            channels.append(("position", "shift", (0, 0, 0)))
        for channel, key, default in channels:
            if key not in REST and not any(key in pose for _, pose in frames):
                continue
            poses = [pose.get(key, default) for _, pose in frames]
            track = list(bezier_track(times, poses)) if len(set(poses)) > 1 else [(0, poses[0])]
            for i, (time, values) in enumerate(track):
                keys.append({"channel": channel, "data_points": [dict(zip("xyz", (str(round(v, 4)) for v in values)))],
                             "uuid": uid(f"{name}/{alias}/{channel}/{i}"), "time": round(time, 4),
                             "color": -1, "interpolation": "linear"})
        if keys:
            animators[groups[bone]["uuid"]] = {"name": groups[bone]["name"], "type": "bone", "rotation_global": False,
                                               "quaternion_interpolation": False, "keyframes": keys}
    return {"uuid": uid(name), "name": name, "loop": loop, "override": False,
            "length": frames[-1][0], "snapping": POSE_RATE, "selected": False, "group_name": "",
            "anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "",
            "animators": animators}


def build(jar):
    with zipfile.ZipFile(jar) as models:
        model = json.loads(models.read("steve.bbmodel"))
    model["name"] = "magicalschool_andlist"
    model["model_identifier"] = "magicalschool_andlist"
    groups = {group["name"]: group for group in model["groups"]}
    discarded = {g["uuid"] for name, g in groups.items()
                 if name in ("shadow", "tag_name", "cape_cape", "pri_right_item", "pli_left_item")}
    elements = {e["uuid"]: e for e in model["elements"] if e["name"] in ("skin", "hat")}
    arm_groups = {groups[BONES[arm]]["uuid"]: arm for arm in ARM_UV}

    def prune(node):
        children = []
        arm = arm_groups.get(node["uuid"])
        for child in node["children"]:
            if isinstance(child, dict):
                if child["uuid"] not in discarded:
                    children.append(prune(child))
            elif child in elements:
                if arm is not None:
                    slim_arm(elements[child], arm)
                children.append(child)
        return dict(node, children=children)

    model["outliner"] = [prune(node) for node in model["outliner"]]
    model["elements"] = list(elements.values())
    model["groups"] = [g for g in model["groups"] if g["uuid"] not in discarded]
    for arm in ARM_UV:
        groups[BONES[arm]]["origin"][0] *= 0.9
    for group in model["groups"]:
        # Keep the BetterModel PLAYER skeleton and bakes while using this NPC's local, fixed skin.
        # Named player-UV tags would substitute textures intended for a live platform player.
        group["name"] = "andlist_" + group["name"].split("_")[-1] + "_" + group["uuid"][:6]
    skin = (OUT.parent / "andlist.png").read_bytes()
    model["textures"][0].update(name="magicalschool_andlist_skin.png", path="", relative_path="",
                               source="data:image/png;base64," + base64.b64encode(skin).decode())

    pose_shield = {"right": (71, -4, 43), "left": (71, 4, -43), "rf": (53, 0, -15),
                   "lf": (53, 0, 15), "head": (-11, 0, 0), "chest": (-11, 0, 0)}
    animations = [
        clip(groups, "idle", "loop", [(0, REST), (1.2, {"chest": (-2, -2, 0), "head": (1, 3, 0)}),
                                      (2.4, {"chest": (1, 2, 0), "head": (-1, -2, 0)}), (3.6, REST)]),
        clip(groups, "intro", "once", [(0, {"head": (18, -12, 2), "left": (21, 0, -14)}),
              (.45, {"head": (-4, 0, -3), "left": (49, 8, -14), "lf": (42, 0, -6), "chest": (-4, 6, 3)}),
              (.9, {"head": (0, 0, -3), "left": (32, 7, -10), "lf": (35, 0, -6)}), (1.45, REST)]),
        clip(groups, "shield", "hold", [(0, REST), (.25, {"chest": (11, 0, 0), "right": (31, 0, 25),
              "left": (31, 0, -25)}), (.6, pose_shield)]),
        clip(groups, "shield_break", "once", [(0, pose_shield), (.16, {"chest": (20, -18, 12),
              "head": (18, 0, 10), "right": (-29, 0, 47), "left": (-20, 0, -47), "rleg": (-11, 0, 5),
              "shift": (-1.2, .65, -1.1)}),
              (.42, {"chest": (11, -6, -5), "head": (14, 8, 4), "left": (25, 0, -14),
                     "lf": (32, 0, 5), "shift": (-.65, -.55, -.75)}), (.9, REST)]),
        clip(groups, "blades_return", "once", [(0, REST), (.23, {"right": (55, -9, 46), "left": (50, 8, -56),
              "rf": (25, 0, 11), "lf": (21, 0, -11), "chest": (-4, 7, 0), "shift": (0, 1.05, 0)}),
              (.56, {"right": (78, 13, 12), "left": (75, -11, -13), "rf": (50, 0, 9), "lf": (43, 0, -8),
                     "head": (-6, 5, 0), "shift": (0, .85, 0)}), (.85, REST)]),
        clip(groups, "defeat", "hold", [(0, REST), (.2, {"chest": (-16, 13, 0), "right": (-20, 0, 35)}),
              (.55, {"root": (11, 0, -12), "hip": (23, 0, 5), "head": (28, 0, -10),
                     "rleg": (-34, 0, 0), "rshin": (47, 0, 0), "left": (33, 0, -16)}),
              (1.35, {"root": (74, 4, -13), "hip": (12, 0, 1), "head": (8, -4, 2),
                      "right": (-15, 0, 19), "left": (-19, 0, -17), "rleg": (-17, 0, 0), "rshin": (24, 0, 0)})]),
        clip(groups, "celebrate", "once", [
            (0, REST),
            (.16, {"chest": (10, -5, -3), "head": (-4, 5, 2), "right": (30, 0, 24), "left": (37, 0, -24),
                   "rf": (35, 0, 8), "lf": (30, 0, -8), "rleg": (26, 0, 1), "lleg": (22, 0, 0),
                   "rshin": (-36, 0, 0), "lshin": (-34, 0, 0), "shift": (0, -1.25, 0)}),
            (.33, {"chest": (-4, 6, 4), "right": (145, -12, 35), "left": (152, 7, -29),
                   "rf": (17, 0, 5), "lf": (13, 0, -6), "head": (-10, -5, -5), "shift": (.6, 5.1, 0)}),
            (.48, {"root": (1, 5, 4), "chest": (-6, 4, 2), "right": (165, -7, 24), "left": (155, 5, -34),
                   "rf": (14, 0, 6), "lf": (20, 0, -4), "head": (-6, -6, -5), "rleg": (14, 0, 2),
                   "lleg": (29, 3, -3), "rshin": (-22, 0, 0), "lshin": (-36, 0, 0), "shift": (1.35, 8.7, 0)}),
            (.70, {"chest": (7, 6, 3), "right": (102, -8, 56), "left": (110, 10, -51),
                   "rleg": (10, 0, 0), "lleg": (8, 0, 0), "rshin": (-13, 0, 0), "lshin": (-12, 0, 0),
                   "head": (6, -8, 1), "shift": (2.0, .1, 0)}),
            (.83, {"chest": (13, 1, 1), "right": (52, 7, 29), "left": (51, -8, -33),
                   "rf": (26, 0, 6), "lf": (28, 0, -6), "head": (6, -6, -2), "rleg": (22, 0, 0),
                   "lleg": (25, 0, 0), "rshin": (-34, 0, 0), "lshin": (-37, 0, 0), "shift": (1.7, -1.35, 0)}),
            (1.04, {"root": (-2, -8, -4), "chest": (-7, -4, -2), "right": (158, -6, 28),
                    "left": (166, 8, -25), "rf": (15, 0, 3), "lf": (10, 0, -4),
                    "head": (-11, 8, 5), "shift": (.25, 6.5, -.45)}),
            (1.22, {"root": (-3, -9, -5), "chest": (-7, -5, -2), "right": (169, -8, 23),
                    "left": (164, 3, -27), "rf": (13, 0, 4), "lf": (15, 0, -5), "head": (-12, 11, 5),
                    "rleg": (27, 3, 4), "lleg": (17, 0, -2), "rshin": (-40, 0, 0), "lshin": (-22, 0, 0),
                    "shift": (-1.15, 11.2, -.85)}),
            (1.48, {"chest": (5, -4, -3), "right": (102, -8, 49), "left": (100, 9, -52),
                    "head": (5, 8, 4), "rleg": (10, 0, 0), "lleg": (10, 0, 0),
                    "rshin": (-15, 0, 0), "lshin": (-14, 0, 0), "shift": (-1.75, .05, -.85)}),
            (1.61, {"chest": (11, -2, -2), "right": (63, -3, 38), "left": (55, 5, -35), "rf": (30, 0, 8),
                    "lf": (23, 0, -7), "rleg": (22, 0, 0), "lleg": (23, 0, 0),
                    "rshin": (-34, 0, 0), "lshin": (-34, 0, 0), "shift": (-1.75, -1.25, -.85)}),
            (1.88, {"chest": (-2, -9, 3), "right": (94, -13, 42), "rf": (40, 0, 22),
                    "left": (11, 0, -16), "head": (-4, 8, -3), "shift": (-1.75, 0, -.85)}),
            (2.08, {"chest": (-2, -6, 3), "right": (100, -14, 47), "rf": (46, 0, -13),
                    "head": (-5, 7, -3), "shift": (-1.75, 0, -.85)}),
            (2.29, {"chest": (-2, -4, 3), "right": (102, -11, 44), "rf": (44, 0, 24),
                    "head": (-4, 5, -2), "shift": (-1.75, 0, -.85)}),
            (2.53, {"right": (65, -6, 34), "rf": (35, 0, 3), "head": (2, 2, 0), "shift": (-1.4, 0, -.7)}),
            (3.10, REST),
        ]),
    ]
    for name, anchors in CHARGES.items():
        length = WINDUP[name]
        animations += [
            clip(groups, name + "_raise", "hold", [(0, REST), *((length * t, pose) for t, pose in anchors)]),
            clip(groups, name + "_release", "once", [*RELEASES[name], (RELEASE_LENGTH[name], REST)]),
        ]
    model["animations"] = animations
    return model


def slim_arm(element, arm):
    if arm in ("right", "rf"):
        element["to"][0] -= .9375
    else:
        element["from"][0] += .9375
    u, base_v = ARM_UV[arm][element["name"] == "hat"]
    v = base_v + 4 + (6 if arm in ("rf", "lf") else 0)
    uvs = {"east": [u, v, u + 4, v + 6], "north": [u + 4, v, u + 7, v + 6],
           "west": [u + 7, v, u + 11, v + 6], "south": [u + 11, v, u + 14, v + 6],
           "up": [u + 7, v, u + 4, v - 4], "down": [u + 10, v + 6, u + 7, v + 10]}
    for face, uv in uvs.items():
        element["faces"][face]["uv"] = uv


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("core", type=Path, help="BetterModel 3.5.1 core jar")
    args = parser.parse_args()
    OUT.write_text(json.dumps(build(args.core), separators=(",", ":"), ensure_ascii=False) + "\n")
