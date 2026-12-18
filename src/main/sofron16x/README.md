# Sofron Pack 16x

Gradle expands assets.zip into the main resource output before Fabric loads the mod. Paths in the archive are relative to the JAR root. Keep the entries disjoint from src/main/resources. No separate pack installation is needed.

The archive contains the 26.3 Farmland Models FIX artwork and OptiFine files. The 18 farmland overrides, sky shader, item highlights and Sodium shaders are maintained as loose source files in src/main/resources. Original pack metadata, 11 overlapping leaf model definitions and 5 superseded shader files are preserved under META-INF/sofron-16x. The active leaf models use the near-detail template and retain pale oak's neutral tint.

The ten random plant rules also have native blockstate variants. Each variant copies its source PNG from optifine/ctm into the block atlas under sofronpack:block/sofron16x. Golden dandelion variants include their emissive masks. When changing a variant update both copies and run tools/verify_jar.py after building.

Sodium pairs block masks by the _e suffix. Ores retain distance and light fading. Six item definitions use vanilla composite models. The legacy OptiFine sky, fog and dimension lightmap images remain available to compatible loaders. The default renderer uses the mod's dynamic atmosphere and lightmap.
