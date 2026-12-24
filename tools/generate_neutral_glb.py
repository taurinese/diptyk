#!/usr/bin/env python3
"""Generate the original neutral .glb assets bundled by dip/tyk.

Every mesh written here is built from scratch by this script (axis-aligned box
primitives, hand-written glTF 2.0) so nothing is derived from commercial
hardware CAD, scans, photos or any other third-party asset. The generator is
committed next to the assets it produces so the provenance stays auditable.

Two families are emitted:

* ``models/consoles/generic_*.glb`` — unbranded placeholder hardware used for
  systems where no original model exists. They carry a ``generic_*`` file name
  and no manufacturer silhouette, so a reader can never mistake them for a
  modelled real console.
* ``models/case_*.glb`` — game case shells. They follow the renderer contract
  shared with the existing case assets: a ``CaseShell`` node (plain plastic)
  and a ``CoverFront`` node whose material is named ``CoverArtwork`` so
  FilamentShelfRenderer can bind the live cover texture onto it.

Usage: python3 tools/generate_neutral_glb.py [--check]
"""

from __future__ import annotations

import argparse
import json
import struct
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[1]
MODELS_DIR = REPO_ROOT / "app" / "src" / "main" / "assets" / "models"

GENERATOR = "dip/tyk neutral asset generator"


def _sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def _cross(a, b):
    return (
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )


def _dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def _box_quads(cx, cy, cz, sx, sy, sz):
    """Axis-aligned box as six quads, each paired with its outward normal."""
    hx, hy, hz = sx / 2.0, sy / 2.0, sz / 2.0
    x0, x1 = cx - hx, cx + hx
    y0, y1 = cy - hy, cy + hy
    z0, z1 = cz - hz, cz + hz
    return [
        (((x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)), (0.0, 0.0, 1.0)),
        (((x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)), (0.0, 0.0, -1.0)),
        (((x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)), (1.0, 0.0, 0.0)),
        (((x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)), (-1.0, 0.0, 0.0)),
        (((x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)), (0.0, 1.0, 0.0)),
        (((x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)), (0.0, -1.0, 0.0)),
    ]


def _box_part(cx, cy, cz, sx, sy, sz, material):
    return {"quads": _box_quads(cx, cy, cz, sx, sy, sz), "material": material, "uvs": None}


def _cover_part(cx, cy, depth, width, height, material):
    """Front cover plane sitting a hair in front of the shell face."""
    z = depth / 2.0 + 0.0006
    x0, x1 = cx - width / 2.0, cx + width / 2.0
    y0, y1 = cy - height / 2.0, cy + height / 2.0
    quads = [(((x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)), (0.0, 0.0, 1.0))]
    return {
        "quads": quads,
        "material": material,
        # glTF UV origin is the top-left of the texture.
        "uvs": [(0.0, 1.0), (1.0, 1.0), (1.0, 0.0), (0.0, 0.0)],
    }


class GlbBuilder:
    def __init__(self):
        self.accessors = []
        self.buffer_views = []
        self.binary = bytearray()
        self.meshes = []
        self.nodes = []
        self.materials = []
        self.extensions_used = []

    def material(self, name, base_color, metallic, roughness, emissive=None, clearcoat=None):
        entry = {
            "doubleSided": True,
            "name": name,
            "pbrMetallicRoughness": {
                "baseColorFactor": [*base_color, 1.0],
                "metallicFactor": metallic,
                "roughnessFactor": roughness,
            },
        }
        if emissive is not None:
            entry["emissiveFactor"] = list(emissive)
        if clearcoat is not None:
            if "KHR_materials_clearcoat" not in self.extensions_used:
                self.extensions_used.append("KHR_materials_clearcoat")
            entry["extensions"] = {
                "KHR_materials_clearcoat": {
                    "clearcoatFactor": clearcoat[0],
                    "clearcoatRoughnessFactor": clearcoat[1],
                }
            }
        self.materials.append(entry)
        return len(self.materials) - 1

    def _view(self, payload: bytes, target: int) -> int:
        while len(self.binary) % 4:
            self.binary.append(0)
        offset = len(self.binary)
        self.binary.extend(payload)
        self.buffer_views.append(
            {"buffer": 0, "byteLength": len(payload), "byteOffset": offset, "target": target}
        )
        return len(self.buffer_views) - 1

    def _accessor(self, payload, component_type, count, type_, minimum=None, maximum=None, target=34962):
        accessor = {
            "bufferView": self._view(payload, target),
            "componentType": component_type,
            "count": count,
            "type": type_,
        }
        if minimum is not None:
            accessor["min"] = minimum
            accessor["max"] = maximum
        self.accessors.append(accessor)
        return len(self.accessors) - 1

    def add_node(self, name, parts):
        primitives = []
        for part in parts:
            positions, normals, uvs, indices = [], [], [], []
            for corners, normal in part["quads"]:
                quad = list(corners)
                if _dot(_cross(_sub(quad[1], quad[0]), _sub(quad[2], quad[0])), normal) < 0:
                    quad.reverse()
                base = len(positions)
                positions.extend(quad)
                normals.extend([normal] * 4)
                indices.extend([base, base + 1, base + 2, base, base + 2, base + 3])
            if part["uvs"] is not None:
                uvs.extend(part["uvs"])

            flat_positions = [component for vertex in positions for component in vertex]
            minimum = [min(vertex[axis] for vertex in positions) for axis in range(3)]
            maximum = [max(vertex[axis] for vertex in positions) for axis in range(3)]

            attributes = {
                "POSITION": self._accessor(
                    struct.pack(f"<{len(flat_positions)}f", *flat_positions),
                    5126,
                    len(positions),
                    "VEC3",
                    minimum,
                    maximum,
                ),
                "NORMAL": self._accessor(
                    struct.pack(f"<{len(flat_positions)}f", *[c for n in normals for c in n]),
                    5126,
                    len(normals),
                    "VEC3",
                ),
            }
            if part["uvs"] is not None:
                flat_uvs = [component for uv in uvs for component in uv]
                attributes["TEXCOORD_0"] = self._accessor(
                    struct.pack(f"<{len(flat_uvs)}f", *flat_uvs), 5126, len(uvs), "VEC2"
                )
            index_accessor = self._accessor(
                struct.pack(f"<{len(indices)}H", *indices), 5123, len(indices), "SCALAR", target=34963
            )
            primitives.append(
                {"attributes": attributes, "indices": index_accessor, "material": part["material"]}
            )

        self.meshes.append({"name": name, "primitives": primitives})
        self.nodes.append({"mesh": len(self.meshes) - 1, "name": name})
        return len(self.nodes) - 1

    def to_glb(self) -> bytes:
        gltf = {
            "asset": {"generator": GENERATOR, "version": "2.0"},
            "scene": 0,
            "scenes": [{"name": "Scene", "nodes": list(range(len(self.nodes)))}],
            "nodes": self.nodes,
            "meshes": self.meshes,
            "materials": self.materials,
            "accessors": self.accessors,
            "bufferViews": self.buffer_views,
            "buffers": [{"byteLength": len(self.binary)}],
        }
        if self.extensions_used:
            gltf["extensionsUsed"] = list(self.extensions_used)
        return _encode_glb(gltf, bytes(self.binary))


def _encode_glb(gltf: dict, binary: bytes) -> bytes:
    json_chunk = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    json_chunk += b" " * ((4 - len(json_chunk) % 4) % 4)
    binary_chunk = binary + b"\x00" * ((4 - len(binary) % 4) % 4)
    total = 12 + 8 + len(json_chunk) + 8 + len(binary_chunk)
    return b"".join(
        [
            struct.pack("<III", 0x46546C67, 2, total),
            struct.pack("<II", len(json_chunk), 0x4E4F534A),
            json_chunk,
            struct.pack("<II", len(binary_chunk), 0x004E4942),
            binary_chunk,
        ]
    )


def _neutral_materials(builder: GlbBuilder) -> dict:
    return {
        "graphite": builder.material("NeutralGraphite", (0.100, 0.104, 0.114), 0.05, 0.42),
        "plastic": builder.material("NeutralPlastic", (0.155, 0.160, 0.172), 0.02, 0.55),
        "glass": builder.material("NeutralDarkGlass", (0.030, 0.034, 0.044), 0.00, 0.14),
        "steel": builder.material("NeutralSteel", (0.320, 0.335, 0.360), 0.80, 0.32),
        "accent": builder.material(
            "NeutralAccent", (0.900, 0.520, 0.180), 0.00, 0.38, emissive=(1.0, 0.46, 0.10)
        ),
        "marquee": builder.material(
            "NeutralMarquee", (0.780, 0.800, 0.840), 0.00, 0.60, emissive=(0.30, 0.32, 0.36)
        ),
    }


def _centered(nodes):
    """Shift every part vertically so the model straddles the origin.

    The carousel places console models with a bare translation and no per-model
    base offset, and the Blender-exported models are all origin-centred, so the
    neutral meshes have to be centred the same way.
    """
    heights = [corner[1] for _, parts in nodes for part in parts for corners, _ in part["quads"] for corner in corners]
    offset = -(min(heights) + max(heights)) / 2.0
    for _, parts in nodes:
        for part in parts:
            part["quads"] = [
                (tuple((point[0], point[1] + offset, point[2]) for point in corners), normal)
                for corners, normal in part["quads"]
            ]
    return nodes


def generic_retro_console() -> bytes:
    """Unbranded top-loading console: vertical slab, lid, slot, two ports, accent LED."""
    builder = GlbBuilder()
    m = _neutral_materials(builder)

    nodes = _centered(
        [
            ("generic_body", [_box_part(0.0, 0.043, 0.0, 0.300, 0.070, 0.210, m["graphite"])]),
            ("generic_lid", [_box_part(0.0, 0.084, -0.008, 0.240, 0.014, 0.170, m["plastic"])]),
            ("generic_slot", [_box_part(0.0, 0.0925, -0.008, 0.170, 0.005, 0.030, m["glass"])]),
            ("generic_led", [_box_part(0.0, 0.058, 0.1058, 0.120, 0.008, 0.003, m["accent"])]),
            ("generic_port_left", [_box_part(-0.055, 0.026, 0.1058, 0.032, 0.018, 0.004, m["steel"])]),
            ("generic_port_right", [_box_part(0.055, 0.026, 0.1058, 0.032, 0.018, 0.004, m["steel"])]),
            ("generic_foot_fl", [_box_part(-0.125, 0.004, 0.085, 0.020, 0.008, 0.020, m["plastic"])]),
            ("generic_foot_fr", [_box_part(0.125, 0.004, 0.085, 0.020, 0.008, 0.020, m["plastic"])]),
            ("generic_foot_bl", [_box_part(-0.125, 0.004, -0.085, 0.020, 0.008, 0.020, m["plastic"])]),
            ("generic_foot_br", [_box_part(0.125, 0.004, -0.085, 0.020, 0.008, 0.020, m["plastic"])]),
        ]
    )
    for name, parts in nodes:
        builder.add_node(name, parts)
    return builder.to_glb()


def generic_arcade_cabinet() -> bytes:
    """Unbranded bartop arcade cabinet: blank marquee, dark screen, bare control panel."""
    builder = GlbBuilder()
    m = _neutral_materials(builder)

    nodes = _centered(
        [
            ("cabinet_base", [_box_part(0.0, 0.050, 0.0, 0.260, 0.100, 0.200, m["graphite"])]),
            ("cabinet_monitor", [_box_part(0.0, 0.135, -0.020, 0.260, 0.090, 0.140, m["plastic"])]),
            ("cabinet_screen", [_box_part(0.0, 0.140, 0.0492, 0.190, 0.062, 0.002, m["glass"])]),
            ("cabinet_marquee", [_box_part(0.0, 0.186, 0.0480, 0.200, 0.022, 0.004, m["marquee"])]),
            ("cabinet_panel", [_box_part(0.0, 0.108, 0.092, 0.240, 0.014, 0.056, m["plastic"])]),
            ("cabinet_coin_door", [_box_part(0.0, 0.045, 0.1008, 0.050, 0.050, 0.004, m["steel"])]),
            ("cabinet_stick_shaft", [_box_part(-0.070, 0.126, 0.088, 0.010, 0.024, 0.010, m["steel"])]),
            ("cabinet_stick_ball", [_box_part(-0.070, 0.143, 0.088, 0.022, 0.020, 0.022, m["accent"])]),
            ("cabinet_button_0", [_box_part(0.020, 0.119, 0.088, 0.020, 0.010, 0.020, m["accent"])]),
            ("cabinet_button_1", [_box_part(0.060, 0.119, 0.088, 0.020, 0.010, 0.020, m["accent"])]),
            ("cabinet_button_2", [_box_part(0.100, 0.119, 0.088, 0.020, 0.010, 0.020, m["accent"])]),
            ("cabinet_foot_l", [_box_part(-0.110, 0.004, 0.070, 0.024, 0.008, 0.024, m["graphite"])]),
            ("cabinet_foot_r", [_box_part(0.110, 0.004, 0.070, 0.024, 0.008, 0.024, m["graphite"])]),
        ]
    )
    for name, parts in nodes:
        builder.add_node(name, parts)
    return builder.to_glb()


def case_shell(width: float, height: float, depth: float) -> bytes:
    """Neutral plastic shell plus the CoverArtwork plane the shelf renderer textures."""
    builder = GlbBuilder()
    shell = builder.material(
        "PlasticShell", (0.052, 0.054, 0.062), 0.05, 0.22, clearcoat=(0.85, 0.08)
    )
    cover = builder.material(
        "CoverArtwork", (0.120, 0.130, 0.160), 0.05, 0.16, clearcoat=(0.95, 0.08)
    )

    builder.add_node("CaseShell", [_box_part(0.0, 0.0, 0.0, width, height, depth, shell)])
    builder.add_node(
        "CoverFront",
        [_cover_part(0.0, 0.0, depth, width - 0.005, height - 0.007, cover)],
    )
    return builder.to_glb()


# Generic models are shared on purpose: the launcher must never claim to model
# hardware it has no original geometry for.
CONSOLE_ASSETS = {
    "consoles/generic_retro_console.glb": generic_retro_console,
    "consoles/generic_arcade_cabinet.glb": generic_arcade_cabinet,
}

CASE_ASSETS = {
    # Sega Master System clamshell
    "case_clamshell.glb": lambda: case_shell(0.135, 0.185, 0.026),
    # Neo Geo AES soft shockbox
    "case_shockbox.glb": lambda: case_shell(0.192, 0.138, 0.032),
    # PC Engine HuCard jewel case
    "case_hucard.glb": lambda: case_shell(0.088, 0.094, 0.012),
    # Explicit neutral slab: arcade boards never shipped in a retail case
    "case_neutral.glb": lambda: case_shell(0.120, 0.160, 0.014),
}


def build_all() -> dict[str, bytes]:
    payloads = {}
    for relative, factory in {**CONSOLE_ASSETS, **CASE_ASSETS}.items():
        payloads[relative] = factory()
    return payloads


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify the bundled assets match this generator instead of rewriting them",
    )
    args = parser.parse_args()

    payloads = build_all()
    stale = []
    for relative, payload in payloads.items():
        target = MODELS_DIR / relative
        if args.check:
            current = target.read_bytes() if target.exists() else b""
            if current != payload:
                stale.append(relative)
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(payload)
        print(f"wrote {target.relative_to(REPO_ROOT)} ({len(payload)} B)")

    if args.check:
        for relative in stale:
            print(f"stale neutral asset: {relative}", file=sys.stderr)
        return 1 if stale else 0
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
