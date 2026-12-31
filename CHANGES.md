# Changes

## 0.8.0-x

For Minecraft 26.4.1 on Fabric. Put the jar in the server's `mods` folder and remove any older TechPerf jar.

**New since 0.8.0-w**
- World generation mods: 202 of the 210 most used ones for 26.4 (biomes, terrain, structures, new dimensions, faster generation) were run on real worlds, with players flying into new land in three dimensions. No crash and no difference from vanilla's results.
- Mods that add a dimension with a sky, such as The Sift, no longer pause dimension threads.
- Cobweb, Anti-Xray and mods built on Serilum's Collective now work with dimension threads.
- Single features can be turned off in `config/techperf.properties`, or by another mod in its `fabric.mod.json`, the way Lithium does it. See the README.

**Fixed**
- When Fabric Loader itself changed a class that TechPerf had prepared, TechPerf dropped its preparation for every mod and the threads could stay off.

**Known**
- Dimensions still take turns whenever a mod uses data they share, for example Nether Portal Spread.
- Geyser, LuckPerms and ViaVersion are not tested.

## 0.8.0-w

For Minecraft 26.4.1 on Fabric. Put the jar in the server's `mods` folder and remove any older TechPerf jar.

**New since 0.8.0-u**
- Works with many more mods. Mods that share data between dimensions now take turns, so dimension threads can stay on. In exact mode about 460 of 656 checked server mods allow them (223 before), in fast mode 654.
- Command blocks cost less, because each command no longer rebuilds the list of registries.
- Dropped items merge a little cheaper.

**Fixed**
- A rounding error in the last digits when a mob's move ended exactly on a block's face.
- Data packs that run functions from advancements or enchantments could switch dimension threads off, or in fast mode reach a dimension that was still ticking.

**Known**
- Dimension threads stay off with Cobweb and Anti-Xray, and pause with some Serilum mods (solved in 0.8.0-x).
- Geyser, LuckPerms and ViaVersion are not tested.
