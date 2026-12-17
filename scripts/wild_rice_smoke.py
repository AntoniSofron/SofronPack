#!/usr/bin/env python3
from __future__ import annotations

import os
import re
import pathlib
import subprocess
import threading
import time

from runtime_smoke import rcon, wait_ready

ROOT = pathlib.Path(__file__).resolve().parents[1]
RUN = ROOT / "run"
LOG = ROOT / "wild-rice-smoke.log"
PORT = 25575
PASSWORD = "terra-lab-26-3-test-only"

def expect(command: str, success: bool = True) -> str:
    response = rcon("execute if " + command)
    passed = "Test passed" in response or "count: 1" in response
    if passed != success:
        raise AssertionError(f"{command}: expected {success}, got {response!r}")
    return response

def check_snowy_taiga_trees():
    location = rcon("locate biome minecraft:snowy_taiga")
    match = re.search(r"\[(-?\d+), [^,]+, (-?\d+)\]", location)
    if not match:
        raise AssertionError(location)
    x, z = map(int, match.groups())
    x, z = x // 16 * 16, z // 16 * 16
    area = f"{x-64} {z-64} {x+79} {z+79}"
    rcon("forceload add " + area)
    try:
        deadline = time.monotonic() + 90
        while "Test passed" not in rcon(f"execute if loaded {x-64} 80 {z-64} if loaded {x+79} 80 {z+79}"):
            if time.monotonic() > deadline:
                raise AssertionError("Snowy taiga test chunks did not load")
            time.sleep(1)
        missing = {"minecraft:spruce_log", "sofronpack:pine_log", "sofronpack:fir_log"}
        offsets = sorted(((i, j) for i in range(-4, 5) for j in range(-4, 5)), key=lambda ij: sum(v*v for v in ij))
        for i, j in offsets:
            bx, bz = x + i*16 + 8, z + j*16 + 8
            # At canopy height the biome may differ from the biome at sea level.
            surface = f"execute positioned {bx} 80 {bz} positioned over world_surface"
            biome = "if biome ~ ~-2 ~ minecraft:snowy_taiga"
            if "Test passed" not in rcon(f"{surface} {biome}"):
                continue
            for log in sorted(missing):
                result = rcon(f"{surface} {biome} run fill ~-6 ~-16 ~-6 ~6 ~12 ~6 minecraft:air replace {log}")
                if re.search(r"\b[1-9]\d* block", result, re.I):
                    missing.remove(log)
                    print(f"PASS: naturally generated {log} at snowy taiga sample {bx}, {bz}", flush=True)
            if not missing:
                return
        raise AssertionError(f"Snowy taiga sample missing {sorted(missing)} at {x}, {z}")
    finally:
        rcon("forceload remove " + area)

def check_terrace_bands():
    # Build exactly two blocks of level ground on each side, across a chunk boundary.
    # Try another site if the existing surface-structure protection covers these chunks.
    for x in (160, 288, 416, 544):
        z = 160
        area = f"{x-16} {z-16} {x+47} {z+31}"
        rcon("forceload add " + area)
        try:
            deadline = time.monotonic() + 60
            while "Test passed" not in rcon(f"execute if loaded {x-16} 260 {z-16} if loaded {x+47} 260 {z+31}"):
                if time.monotonic() > deadline:
                    raise AssertionError("Terrace test chunks did not load")
                time.sleep(1)
            rcon(f"fill {x+8} 258 {z} {x+24} 266 {z+14} minecraft:air")
            rcon(f"fill {x+10} 260 {z+2} {x+21} 260 {z+3} minecraft:sandstone")
            rcon(f"fill {x+10} 261 {z+2} {x+21} 261 {z+3} minecraft:sand")
            rcon(f"fill {x+10} 261 {z+4} {x+21} 261 {z+5} minecraft:sandstone")
            rcon(f"fill {x+10} 262 {z+4} {x+21} 262 {z+5} minecraft:sand")
            # A one-column copy must not grow a solitary slab.
            for row, y in ((9, 261), (10, 261), (11, 262), (12, 262)):
                rcon(f"setblock {x+12} {y-1} {z+row} minecraft:sandstone")
                rcon(f"setblock {x+12} {y} {z+row} minecraft:sand")
            for offset in (16, 0):
                rcon(f"place feature sofronpack:gentle_slopes {x+offset} 262 {z}")
            if any("Test passed" not in rcon(f"execute if block {x+n} 262 {z+3} sofronpack:sand_slab[type=bottom]")
                   for n in (10, 21)):
                continue
            for n in range(10, 22):
                expect(f"block {x+n} 262 {z+3} sofronpack:sand_slab[type=bottom]")
                expect(f"block {x+n} 262 {z+2} minecraft:air")
            expect(f"block {x+12} 262 {z+10} minecraft:air")
            for material in ("gravel", "grass_block", "mycelium", "podzol", "snow_block", "granite", "andesite", "diorite", "tuff", "calcite", "deepslate", "smooth_basalt", "dripstone_block"):
                prefix = "minecraft" if material in ("granite", "andesite", "diorite", "tuff") else "sofronpack"
                shape_material = "snow" if material == "snow_block" else material
                for y in (261, 262):
                    rcon(f"fill {x+10} 261 {z+2} {x+21} 264 {z+5} minecraft:air")
                    rcon(f"fill {x+10} 260 {z+2} {x+21} {y-1} {z+5} minecraft:stone")
                    rcon(f"fill {x+10} {y} {z+2} {x+21} {y} {z+5} minecraft:{material}")
                    rcon(f"fill {x+10} {y+1} {z+4} {x+21} {y+1} {z+5} minecraft:{material}")
                    plants = ("short_grass", "poppy", "oak_sapling", "leaf_litter") if material == "grass_block" else (("brown_mushroom", "red_mushroom") if material == "mycelium" else ())
                    for n, plant in enumerate(plants, 14):
                        rcon(f"setblock {x+n} {y+1} {z+3} minecraft:{plant}")
                    for offset in (0, 16):
                        rcon(f"place feature sofronpack:gentle_slopes {x+offset} {y} {z}")
                    for n, plant in enumerate(plants, 14):
                        expect(f"block {x+n} {y+2} {z+3} minecraft:{plant}")
                    expected = "minecraft:snow[layers=5]" if material == "snow_block" else f"{prefix}:{shape_material}_slab[type=bottom]"
                    for n in range(10, 22):
                        expect(f"block {x+n} {y+1} {z+3} {expected}")
                        if material in ("grass_block", "mycelium", "podzol"):
                            expect(f"block {x+n} {y} {z+3} minecraft:dirt")
            for n, material in enumerate(("oak", "stone", "brick"), 11):
                for slab_type in ("bottom", "top", "double"):
                    rcon(f"setblock {x+n} 269 {z+3} minecraft:{material}_slab[type={slab_type}]")
                    rcon(f"setblock {x+n} 270 {z+3} minecraft:leaf_litter")
                    rcon(f"setblock {x+n+1} 270 {z+3} minecraft:stone")
                    rcon(f"setblock {x+n+1} 270 {z+3} minecraft:air")
                    expect(f"block {x+n} 270 {z+3} minecraft:leaf_litter")
            for depth, width in ((2, 1), (3, 1), (4, 2), (7, 2), (8, 3), (15, 3), (16, 4), (17, 4)):
                edge = z + 15
                rcon(f"fill {x+9} 274 {z-3} {x+22} 277 {z+18} minecraft:air")
                rcon(f"fill {x+10} 275 {edge-depth+1} {x+21} 275 {edge} minecraft:granite")
                rcon(f"fill {x+10} 276 {edge+1} {x+21} 276 {edge+2} minecraft:granite")
                for offset in (0, 16):
                    rcon(f"place feature sofronpack:gentle_slopes {x+offset} 275 {z}")
                for n in (15, 16):
                    for inward in range(width):
                        expect(f"block {x+n} 276 {edge-inward} minecraft:granite_slab[type=bottom]")
                    expect(f"block {x+n} 276 {edge-width} minecraft:air")
            # Isolated depressions at a chunk edge, with four walls or one open side.
            for row in (2, 8):
                rcon(f"fill {x+14} 295 {z+row-1} {x+16} 296 {z+row+1} minecraft:grass_block")
                rcon(f"setblock {x+15} 296 {z+row} minecraft:air")
            rcon(f"setblock {x+16} 296 {z+8} minecraft:air")
            rcon(f"place feature sofronpack:gentle_slopes {x} 296 {z}")
            expect(f"block {x+15} 296 {z+2} sofronpack:grass_block_slab[type=bottom]")
            expect(f"block {x+15} 295 {z+2} minecraft:dirt")
            expect(f"block {x+15} 296 {z+8} minecraft:air")
            # A covered staircase and its mirror, plus a one-cell gap bounded by three full blocks.
            rcon(f"fill {x+9} 280 {z+1} {x+22} 289 {z+10} minecraft:stone")
            rcon(f"fill {x+10} 282 {z+2} {x+21} 287 {z+4} minecraft:air")
            rcon(f"fill {x+10} 283 {z+5} {x+21} 286 {z+8} minecraft:air")
            rcon(f"setblock {x+14} 283 {z+6} minecraft:stone_slab[type=bottom]")
            rcon(f"setblock {x+14} 283 {z+7} minecraft:air")
            for dx, dz in ((-1, 0), (1, 0), (0, 1)):
                rcon(f"setblock {x+14+dx} 283 {z+7+dz} minecraft:stone")
            for offset in (0, 16):
                rcon(f"place feature sofronpack:gentle_slopes {x+offset} 283 {z}")
            for n in (15, 16):
                expect(f"block {x+n} 282 {z+4} minecraft:stone_slab[type=bottom]")
                expect(f"block {x+n} 287 {z+4} minecraft:stone_slab[type=top]")
            expect(f"block {x+14} 283 {z+7} minecraft:stone_slab[type=bottom]")
            # Rebuild the test chamber completely flooded. Open half of its roof to the sky.
            rcon(f"fill {x+9} 280 {z+1} {x+22} 289 {z+10} minecraft:stone")
            rcon(f"fill {x+10} 282 {z+2} {x+21} 287 {z+4} minecraft:water")
            rcon(f"fill {x+10} 283 {z+5} {x+21} 286 {z+8} minecraft:water")
            rcon(f"fill {x+10} 287 {z+2} {x+15} 289 {z+8} minecraft:water")
            for offset in (0, 16):
                rcon(f"place feature sofronpack:gentle_slopes {x+offset} 283 {z}")
            for n in (13, 18):
                expect(f"block {x+n} 282 {z+4} minecraft:stone_slab[type=bottom,waterlogged=true]")
                expect(f"block {x+n} 284 {z+4} minecraft:water[level=0]")
            expect(f"block {x+18} 287 {z+4} minecraft:stone_slab[type=top,waterlogged=true]")
            print("PASS: 12 consecutive terrace slabs across two chunks, bare lower tier, no isolated slab", flush=True)
            return
        finally:
            rcon("forceload remove " + area)
    raise AssertionError("No complete two-chunk terrace at any test site")

def check_garden():
    # Trigger a survival check on wet and dry grass shapes side by side.
    rcon("fill 33 267 33 45 268 39 minecraft:stone")
    for x, shape in ((35, "slab"), (41, "stairs")):
        for z in (34, 38):
            rcon(f"setblock {x} 268 {z} sofronpack:grass_block_{shape}")
            if z == 34:
                rcon(f"setblock {x+1} 268 {z} minecraft:water")
            rcon(f"setblock {x} 269 {z} minecraft:sugar_cane")
            rcon(f"setblock {x+1} 269 {z} minecraft:stone")
    time.sleep(1)
    for x in (35, 41):
        expect(f"block {x} 269 34 minecraft:sugar_cane")
        expect(f"block {x} 269 38 minecraft:air")
    rcon("setblock 42 270 40 minecraft:chest")
    for shape, state, count in (("slab", "[type=double]", 2), ("stairs", "", 1)):
        rcon(f"setblock 43 270 40 minecraft:stone_{shape}{state}")
        for tool, material in (("diamond_pickaxe", "cobblestone"),
                               ('diamond_pickaxe[enchantments={"minecraft:silk_touch":1}]', "stone")):
            rcon(f"loot replace block 42 270 40 container.0 mine 43 270 40 minecraft:{tool}")
            expect(f"data block 42 270 40 Items[{{Slot:0b,id:'minecraft:{material}_{shape}',count:{count}}}]")
    for panel in ("washi_panel", "washi_lattice_panel", "decorative_window"):
        rcon(f"setblock 40 270 40 sofronpack:{panel}")
        rcon("setblock 41 270 40 minecraft:glass_pane")
        rcon("setblock 39 270 40 minecraft:stone")
        expect(f"block 40 270 40 sofronpack:{panel}[west=true,east=true]")
        rcon("setblock 41 270 40 minecraft:air")
        expect(f"block 40 270 40 sofronpack:{panel}[west=true,east=false]")
        rcon("setblock 39 270 40 minecraft:air")
    rcon("fill 35 270 35 45 294 45 minecraft:air")
    rcon("setblock 40 270 40 sofronpack:palm_leaves[persistent=true]")
    for _ in range(32):
        rcon("place feature sofronpack:tropical_island_trees 40 271 40")
    expect("block 40 270 40 sofronpack:palm_leaves")
    expect("block 40 271 40 minecraft:air")
    rcon("fill 32 270 32 47 312 47 minecraft:air")
    rcon("fill 38 270 38 43 270 43 minecraft:grass_block")
    rcon("place feature sofronpack:redwood 40 271 40")
    expect("block 40 271 40 sofronpack:redwood_log")
    expect("block 41 282 41 sofronpack:redwood_log")
    rcon("fill 32 270 32 47 312 47 minecraft:air")
    for tree, soil in (("palm", "grass_block"), ("cypress", "grass_block"), ("palm", "sand")):
        rcon("fill 32 270 32 47 295 47 minecraft:air")
        rcon("setblock 40 269 40 minecraft:stone")
        rcon(f"setblock 40 270 40 minecraft:{soil}")
        rcon(f"place feature sofronpack:{tree} 40 271 40")
        expect(f"block 40 271 40 sofronpack:{tree}_log")
        if tree == "cypress":
            expect("block 40 270 40 minecraft:dirt")
            if "Test passed" not in rcon("execute if block 40 287 40 sofronpack:cypress_log"):
                expect("block 40 287 40 sofronpack:cypress_leaves[persistent=false]")
    rcon("fill 32 270 32 47 295 47 minecraft:air")
    rcon("setblock 40 270 40 minecraft:grass_block")
    rcon("place feature sofronpack:lavender 40 271 40")
    expect("block 40 271 40 sofronpack:lavender")
    rcon("setblock 40 271 40 minecraft:air")
    rcon("place feature sofronpack:clover 40 271 40")
    expect("block 40 271 40 sofronpack:clover")

def check_mill():
    pos = "34 260 34"
    rcon(f"setblock {pos} sofronpack:mill[input=3,output=2]")
    expect(f"data block {pos} Items[{{Slot:0b,id:'minecraft:wheat',count:3}}]")
    expect(f"data block {pos} Items[{{Slot:1b,id:'sofronpack:flour',count:2}}]")
    rcon(f"item replace block {pos} container.0 with minecraft:wheat 64")
    rcon("setblock 34 261 34 sofronpack:mill_shaft")
    rcon("setblock 34 262 34 sofronpack:mill_sails[facing=east]")
    deadline = time.monotonic() + 15
    while "Test passed" not in rcon(f"execute if data block {pos} Items[{{Slot:1b,id:'sofronpack:flour',count:3}}]"):
        if time.monotonic() > deadline:
            raise AssertionError("Powered mill did not grind its first wheat")
        time.sleep(0.1)
    rcon("setblock 34 261 34 minecraft:air")
    expect(f"data block {pos} Items[{{Slot:0b,id:'minecraft:wheat',count:63}}]")
    rcon("clone 34 260 34 34 260 34 35 260 34")
    expect("data block 35 260 34 Items[{Slot:0b,id:'minecraft:wheat',count:63}]")
    expect("data block 35 260 34 Items[{Slot:1b,id:'sofronpack:flour',count:3}]")
    print("PASS: mill imported old stock, ground one of 64 wheat and copied saved stock", flush=True)

def check_planted_oak():
    # Exercise normal bonemeal growth, including the grower and its template selection.
    rcon("forceload add 32 32 63 63")
    rcon("fill 33 268 33 61 268 61 minecraft:dirt")
    rcon("fill 33 269 33 61 295 61 minecraft:air")
    # Directly pulse adjacent dispensers; reposition on each attempt to clear
    # the previous tree and expose fresh saplings.
    for attempt in range(96):
        x, z = (40, 54)[attempt % 2], (40, 54)[attempt // 2 % 2]
        rcon(f"fill {x-6} 269 {z-6} {x+6} 293 {z+6} minecraft:air")
        rcon(f"setblock {x} 269 {z} minecraft:oak_sapling[stage=1]")
        rcon(f"setblock {x-1} 269 {z} minecraft:dispenser[facing=east]")
        rcon(f"item replace block {x-1} 269 {z} container.0 with minecraft:bone_meal 64")
        rcon(f"setblock {x-2} 269 {z} minecraft:redstone_block")
        time.sleep(0.45)
        result = rcon(f"fill {x-6} 269 {z-6} {x+6} 293 {z+6} minecraft:air replace minecraft:oak_wood")
        if re.search(r"\b[1-9]\d* block", result, re.I):
            print("PASS: planted oak grew a SofronPack template from bone meal", flush=True)
            return
    raise AssertionError("No authored oak grew from a planted sapling")

def check_orchard_tree_ground():
    # Isolate the test above the terrain, inside the already loaded chunk.
    rcon("fill 32 279 32 47 307 47 minecraft:air")
    for feature in ("apple_tree", "fancy_apple_tree", "chestnut_tree", "fancy_chestnut_tree", "chestnut_tree_selector"):
        for support in ("oak_leaves[persistent=true]", "oak_log"):
            rcon(f"setblock 40 279 40 minecraft:{support}")
            rcon(f"place feature sofronpack:{feature} 40 280 40")
            expect("block 40 280 40 minecraft:air")
            expect(f"block 40 279 40 minecraft:{support}")
        rcon("fill 32 279 32 47 279 47 minecraft:dirt")
        rcon(f"place feature sofronpack:{feature} 40 280 40")
        expect("block 40 280 40 sofronpack:chestnut_log" if "chestnut" in feature else "block 40 280 40 #minecraft:logs")
        rcon("fill 32 279 32 47 307 47 minecraft:air")
    print("PASS: apple and chestnut generators require soil and reject crowns and logs", flush=True)

def check_house_exteriors():
    # Coordinates of the top of each opening in the original house templates.
    facades = {
        "house": [(2,0,"north"), (4,2,"east"), (4,4,"east")],
        "house_corner": [(0,2,"west"), (2,4,"south"), (4,6,"west"), (6,8,"south")],
        "house_corner_alt": [(0,2,"west"), (0,4,"west"), (2,0,"north"), (4,0,"north")],
        "house_farm": [(0,2,"west"), (0,4,"west"), (4,2,"east"), (4,4,"east")],
        "house_farm_alt": [(0,2,"west"), (2,4,"south"), (4,4,"south")],
    }
    chests = {"house": (2,5), "house_corner": (7,3), "house_corner_alt": (5,1),
              "house_farm": (1,2), "house_farm_alt": (1,3)}
    directions = ["north", "east", "south", "west"]
    offsets = [(0,-1), (1,0), (0,1), (-1,0)]
    rotations = ["none", "clockwise_90", "180", "counterclockwise_90"]
    for turns, rotation in enumerate(rotations):
        def rotate(x, z):
            for _ in range(turns):
                x, z = -z, x
            return x, z
        for name, openings in facades.items():
            rcon("fill 29 269 29 49 280 49 minecraft:air")
            rcon(f"place template sofronpack:village/plains/{name} 39 270 39 {rotation}")
            cx, cz = rotate(*chests[name])
            loot = rcon(f"data get block {39+cx} 271 {39+cz} LootTable")
            assert "minecraft:chests/village/village_plains_house" in loot, (name, rotation, loot)
            ox, oz = rotate(-1,-1)
            rcon(f"place template sofronpack:village/plains/exterior_torches/{name} {39+ox} 274 {39+oz} {rotation}")
            for x, z, facing in openings:
                index = directions.index(facing)
                dx, dz = offsets[index]
                tx, tz = rotate(x+dx,z+dz)
                expect(f"block {39+tx} 274 {39+tz} minecraft:wall_torch[facing={directions[(index+turns)%4]}]")
            if name.startswith("house_farm"):
                x, z = rotate(6,6) if name == "house_farm" else rotate(0,6)
                expect(f"block {39+x} 270 {39+z} minecraft:grass_block")
                for y in (271,272):
                    expect(f"block {39+x} {y} {39+z} minecraft:oak_fence")
    print("PASS: 72 exterior torches and both closed yard fences across four rotations", flush=True)

def check_fountain_stone(x, z):
    # Locate reports the starting chunk. Its midpoint is the center of the fountain.
    cx, cz = (x // 16) * 16 + 8, (z // 16) * 16 + 8
    for y in range(60, 201):
        if "Test passed" in rcon(f"execute if block {cx} {y+2} {cz} minecraft:chiseled_stone_bricks"):
            break
    else:
        raise AssertionError(f"Missing fountain at {cx}, {cz}")
    for dz in range(-6, 7):
        conditions = []
        for dx in range(-6, 7):
            material = "stone" if (dx+dz) % 2 else "smooth_stone"
            conditions.append(f"if block {cx+dx} {y} {cz+dz} minecraft:{material}")
        result = rcon("execute " + " ".join(conditions))
        if "Test passed" not in result:
            raise AssertionError(f"Incorrect fountain floor at row {dz}: {result}")
    print("PASS: all 169 plaza tiles match the original stone pattern after ore generation", flush=True)

def check_slab_torches():
    for torch in ("torch", "soul_torch", "copper_torch", "redstone_torch"):
        rcon("setblock 38 264 38 minecraft:stone")
        rcon(f"setblock 38 265 38 minecraft:{torch}")
        for slab in ("minecraft:stone_slab[type=bottom]", "minecraft:oak_slab[type=top]",
                     "sofronpack:grass_block_slab[type=bottom]", "minecraft:stone_slab[type=double]"):
            rcon(f"setblock 38 264 38 {slab}")
            expect(f"block 38 264 38 {slab}")
            expect(f"block 38 265 38 minecraft:{torch}")
        rcon("setblock 38 264 38 minecraft:air")
        expect("block 38 265 38 minecraft:air")

def check_village_grades():
    import tempfile
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(["javac", "-d", classes,
                        "src/main/java/pl/sofron/terralab/villages/VillageGrade.java",
                        "scripts/VillageGradeCheck.java"], cwd=ROOT, check=True)
        subprocess.run(["java", "-cp", classes, "pl.sofron.terralab.villages.VillageGradeCheck"], check=True)

def check_ruin():
    result = rcon("locate structure sofronpack:ruine_1")
    match = re.search(r"\[(-?\d+), [^,]+, (-?\d+)\]", result)
    assert match, result
    x, z = (int(coord) // 16 * 16 + 8 for coord in match.groups())
    region = f"{x-16} {z-16} {x+16} {z+16}"
    rcon(f"forceload add {region}")
    try:
        deadline = time.monotonic() + 90
        while "Test passed" not in rcon(f"execute if loaded {x} 80 {z}"):
            assert time.monotonic() < deadline, result
            time.sleep(1)
        for y in range(63, 320):
            if "Test passed" in rcon(f"execute if block {x} {y} {z} minecraft:spawner"):
                break
        else:
            raise AssertionError(f"No spawner at {x}, {z}: {result}")
        mob = rcon(f"data get block {x} {y} {z} SpawnData.entity.id")
        assert any("minecraft:" + name in mob for name in ("skeleton", "zombie", "creeper", "spider")), mob
        for dx, dz in ((1,0), (-1,0), (0,1), (0,-1)):
            loot = rcon(f"data get block {x+dx} {y} {z+dz} LootTable")
            assert "minecraft:chests/simple_dungeon" in loot, loot
        print("PASS: natural ruin with four dungeon chests", result, mob, flush=True)
    finally:
        rcon(f"forceload remove {region}")

def main():
    RUN.mkdir(parents=True, exist_ok=True)
    (RUN / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    (RUN / "server.properties").write_text(
        "level-name=sofronpack-wild-rice-smoke\n"
        "level-seed=3880636525852909587\n"
        "online-mode=false\n"
        "generate-structures=true\n"
        "difficulty=peaceful\n"
        "max-tick-time=-1\n"
        "view-distance=4\n"
        "simulation-distance=4\n"
        "enable-rcon=true\n"
        f"rcon.password={PASSWORD}\n"
        f"rcon.port={PORT}\n"
        "server-port=25566\n",
        encoding="utf-8",
    )
    lines = []
    print("Launching Fabric 26.4 for wild rice smoke...", flush=True)
    with LOG.open("w", encoding="utf-8") as log:
        process = subprocess.Popen(
            ["gradle", "--no-daemon", "--console=plain", "runServer"],
            cwd=ROOT, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, bufsize=1)
        def reader():
            for line in process.stdout:
                log.write(line)
                log.flush()
                lines.append(line)
                if "ERROR" in line or "Done (" in line or "PASS: celestial clock" in line:
                    print(line.rstrip(), flush=True)
        thread = threading.Thread(target=reader, daemon=True)
        thread.start()
        try:
            wait_ready(process, lines, timeout=300)
            for biome in ("shrubland", "rainforest", "tropical_island", "redwood_forest"):
                result = rcon(f"locate biome sofronpack:{biome}")
                if "blocks away" not in result:
                    raise AssertionError(f"Could not locate {biome}: {result}")
                print(result, flush=True)
            rcon("forceload add 32 32 47 47")
            rcon("fill 37 257 37 47 265 47 minecraft:air")
            rcon("fill 38 259 38 46 259 46 minecraft:dirt")
            rcon("fill 40 260 40 46 260 46 minecraft:water")
            rcon("fill 39 260 40 39 260 46 minecraft:dirt")
            result = rcon("place feature sofronpack:swamp_wild_rice 40 260 42")
            expect("block 40 260 42 sofronpack:wild_rice_crop[half=lower,age=7,waterlogged=true]")
            expect("block 40 261 42 sofronpack:wild_rice_crop[half=upper,age=7,waterlogged=false]")
            print("PASS: naturally generated wild rice has two mature halves", result, flush=True)

            rcon("setblock 44 261 42 minecraft:water")
            rcon("place feature sofronpack:swamp_wild_rice 44 260 42")
            expect("block 44 260 42 minecraft:water")
            expect("block 44 261 42 minecraft:water")
            rcon("setblock 45 259 42 minecraft:stone")
            rcon("place feature sofronpack:swamp_wild_rice 45 260 42")
            expect("block 45 260 42 minecraft:water")
            print("PASS: invalid depth and substrate rejected", flush=True)

            rcon("setblock 40 261 42 minecraft:air destroy")
            expect("block 40 260 42 minecraft:water")
            print("PASS: breaking top restores original water below", flush=True)

            rcon("place feature sofronpack:swamp_wild_rice 40 260 42")
            expect("block 40 260 42 sofronpack:wild_rice_crop[half=lower,age=7]")
            expect("block 40 261 42 sofronpack:wild_rice_crop[half=upper,age=7]")
            if os.getenv("CHECK_PLANT_SNOW"):
                # Put the real source and first grass tuft in different chunks.
                rcon("forceload add 0 -16 47 31")
                time.sleep(1)
                rcon("fill 0 245 -16 47 245 31 minecraft:dirt")
                rcon("fill 14 245 8 23 245 9 minecraft:grass_block")
                rcon("fill 18 246 8 23 246 8 minecraft:short_grass")
                for x, plant in [(14, "lilac"), (16, "tall_grass"), (17, "large_fern")]:
                    rcon(f"setblock {x} 246 8 minecraft:{plant}[half=lower] strict")
                    rcon(f"setblock {x} 247 8 minecraft:{plant}[half=upper] strict")
                    expect(f"block {x} 247 8 minecraft:{plant}[half=upper]")
                rcon("setblock 15 246 7 minecraft:bush")
                rcon("setblock 15 246 8 minecraft:snow[layers=3]")
                rcon("setblock 15 246 9 minecraft:poppy")
                expect("block 15 246 8 minecraft:snow[layers=3]")
                expect("block 23 246 8 minecraft:short_grass")
                rcon("setworldspawn 20 246 0")
                rcon("time set midnight")
                rcon("weather clear")
            check_slab_torches()
            check_terrace_bands()
            check_snowy_taiga_trees()
            check_garden()
            check_mill()
            check_planted_oak()
            check_orchard_tree_ground()
            check_ruin()
            if (ROOT / "src/main/java/pl/sofron/terralab/FellingProbe.java").exists() and not any("PASS: celestial clock" in line for line in lines):
                raise AssertionError("Celestial integration probe did not finish")
            if os.environ.get("CHECK_PLAINS_VILLAGE"):
                check_village_grades()
                rcon("forceload add 16 16 63 63")
                try:
                    deadline = time.monotonic() + 30
                    while "Test passed" not in rcon("execute if loaded 29 270 29 if loaded 49 270 49"):
                        if time.monotonic() > deadline:
                            raise AssertionError("House test chunks did not load")
                        time.sleep(0.5)
                    check_house_exteriors()
                finally:
                    rcon("forceload remove 16 16 63 63")
            assert not list(RUN.rglob("sofronpack-extended-world")), "Dedicated server created a LOD archive"
            print("PASS: wild rice game runtime smoke", flush=True)
        finally:
            if process.poll() is None:
                try:
                    rcon("stop")
                except Exception:
                    pass
                try:
                    process.wait(timeout=30)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(timeout=15)

if __name__ == "__main__":
    main()
