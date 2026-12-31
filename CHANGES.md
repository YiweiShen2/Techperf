# Changes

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
- Dimension threads stay off with Cobweb and Anti-Xray, and pause with some Serilum mods.
- Geyser, LuckPerms and ViaVersion are not tested.
