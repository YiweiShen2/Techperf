# TechPerf

A Fabric mod for Minecraft 26.4.1 that makes mob farms and other technical builds cheaper to tick. It is made to run on top of Lithium and Carpet, but needs neither.

- **Same results as vanilla by default.** Each speedup has an off switch. `-Dtechperf.verify=true` runs vanilla's code next to them and logs any difference (slow, for testing).
- **Dimension threads (off by default)** run the Nether and the End on their own CPU cores. Exact mode keeps vanilla's results. Fast mode overlaps more, but is not exactly vanilla.
- **Works around other mods.** At start-up it reads the installed mods and turns off only the shortcuts that would clash with them.

## Install

Download the jar from [`downloads`](downloads) and put it in the server's `mods` folder. Needs Fabric Loader 0.16 or newer. The first start with new mods takes a few seconds longer.

## Commands

| Command | What it does |
| --- | --- |
| `/techperf` | Lists every command |
| `/techperf mspt` | Tick time of the server and of each dimension |
| `/techperf lag [seconds]` | Times every entity and block, and lists the slowest |
| `/techperf report` | Writes `techperf-report.txt` with settings, timings and anything that is paused |
| `/techperf dimThreads on\|off\|exact\|fast` | Dimension threads |

## Mod compatibility

- 656 server mods for 26.4.1 were checked by reading their code, and 607 of them were started on test servers with 0.8.0-w.
- 202 world generation mods were run on real worlds with 0.8.0-w or 0.8.0-x: biomes, terrain, structures, new dimensions and faster chunk generation.
- When a mod shares data between dimensions, the dimensions take turns for that part and run side by side for the rest.
- Mods with data pack functions in advancements or enchantments pause exact mode.
- Geyser, LuckPerms and ViaVersion are not tested.

### Turn off one feature

If a mod clashes with one TechPerf feature, turn off only that one. Add its name to `config/techperf.properties` and restart the server:

```properties
noFreeSpace=true
```

Mod authors can do the same in their `fabric.mod.json`:

```json
"custom": {
  "techperf:options": {
    "noFreeSpace": true
  }
}
```

A startup flag such as `-Dtechperf.noFreeSpace=false` wins over the file, and the file wins over other mods. The server log lists what was turned off. Some names to try first:

| Name | What it turns off |
| --- | --- |
| `noFreeSpace` | Shortcut for mobs and items moving through open space |
| `noPushIndex` | Faster entity pushing |
| `noItemSleep` | Resting dropped items |
| `noParallelTnt` | TNT rays on several cores |
| `noPathMemo` | Remembered mob paths |
| `noHopperLookup` | Faster search for dropped items near hoppers (only with Lithium) |

## Build

Needs Java 25 and Gradle. Put the jars listed in `libs/README.md` in `libs`, then run `gradle build`.

## License

Copyright (c) 2026 YiweiShen2. TechPerf is open source under LGPL-3.0-only, with no warranty. You may use, share and change it, as long as you keep the credit, mark your changes, and publish the source of a changed version that you share under the same license. The name TechPerf stays with this project. See [`NOTICE.md`](NOTICE.md) and [`LICENSE`](LICENSE).

Official versions come only from this repository. Only the owner changes it, see [`CONTRIBUTING.md`](CONTRIBUTING.md).
