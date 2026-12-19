# Sable Sailing

A sailing addon for [Sable](https://modrinth.com/mod/sable) and [Create](https://modrinth.com/mod/create), for NeoForge 1.21.1. A wind blows across the world, and it pushes any sail set with a Halyard Winch. Sable does the rest.

## Sailing

1. **Build a sail** from Create's sails, wool, or anything else in Create's `windmill_sails` block tag. Any shape works, flat or not. Create's sails hold together by themselves; join other blocks with super glue or honey glue.
2. **Put a Halyard Winch against it** and right-click the winch to assemble the sail. The winch only has to touch it, like a Windmill Bearing touches its windmill. The sail can be on any side of the winch but its base and the ends of its shaft. It refuses a sail that has anything else stuck to it, and says which block is the trouble. It also refuses one that shares a box of glue with the winch, so leave the sail out of the box that holds the ship together.
3. **Turn the winch** one way to furl the sail and the other way to let it out. The slider on the winch's side sets how many degrees that takes, from 45 to 2880. Right-click again with the sail all the way out to turn it back into blocks.

A furled sail becomes one long roll on the edge the winch is on, from one end of the sail to the other. Each block of it holds its share of the sail and drops it if broken. A half-furled sail catches half the wind.

**To turn a sail to the wind**, build the winch and its sail on a Swivel Bearing from Create Aeronautics, then assemble the sail once the bearing is running. Furl a sail made of wool before you start the bearing, or it is left behind. A shaft into the back of the bearing carries on through it to the winch. Create's own bearings can carry a winch and a furled sail, but the sail doesn't work while they do.

**Flagpoles** show where the wind blows. Right-click one with more flagpoles to make it taller, with a banner to fly it, and with an empty hand to take the banner down.

**To sail across the wind**, give the ship a keel. Water resists anything long and narrow from moving sideways, so a ship with a keel goes where its bow points rather than wherever the wind pushes it.

- A keel is any row of blocks under the ship that is longer than it is wide. It works best at three times as long or more, however thick it is. Deeper is better, and a few side by side work too. A long, narrow hull does some of it by itself.
- A rudder is the same on a Swivel Bearing under the stern, and steers once the ship is moving. Create's own bearings won't do, as what they carry doesn't count as part of the ship.
- A keel makes a ship lean more in a side wind, so build it wide or keep the weight low.
- Create Aeronautics' Contraption Diagram shows it as Lateral Drag, next to Wind. If the wind's arrow is ahead of it, the bow turns away from the wind; if behind, into it. There is nothing to show while the ship lies still. The hull's diagram leaves out the forces on a rudder or sail that is on a Swivel Bearing.

## Fishing

**Fish from a ship and troll as you sail.** Cast a fishing rod from aboard a ship, and once the bobber lands, the line keeps that length. As the ship sails on, the line tows the bobber through the water behind it, and fish bite as they would anywhere else. Rods from [Starcatcher](https://modrinth.com/mod/starcatcher) troll too.

- The line only pulls, never pushes: walk towards the bobber and the line goes slack.
- It keeps its length for the rest of the cast, even if you step ashore. A rod cast from land fishes as it always has, unless you step aboard while the bobber is still in the water.
- If the bobber catches on anything it is towed into, such as the shore, a rock, or the ship itself, the line snaps. Mind the line when you turn hard or fish over the bow.
- Whatever you catch is thrown to you at the ship's speed, so it lands on deck rather than in the wake.

## Hulls

**Put a Bilge Pump on a ship** and its hull keeps the sea out and floats on the air inside. The pump surveys the whole ship by itself, and again whenever the hull changes. Ships without one float on their blocks alone.

- An open hull holds air up to its rim, or up to the lowest gap in its side. A sealed hold is dry all the way up. Bulkheads make separate compartments.
- Water comes in wherever an opening is under the sea: a hole, an open door, or the rim of a ship that has rolled too far. It comes in gradually, and the ship settles as it fills. A sealed hold stays dry even upside down.
- The water in a flooded hold is like any other: you can swim in it, it slows you down, things float in it, and you can drown in it.
- Turn the pump to drain the ship. It keeps up with small leaks, and dries the ship out once the holes are patched or above the water. Faster is better, and so are more pumps.
- Put a fluid pipe or tank on top of the pump to catch the water. While there is any to pump out, it gives as much as a Mechanical Pump at the same speed. With nothing on top, the water splashes out and is gone.
- Look at the pump while wearing Engineer's Goggles to see how much air is in the hull, how flooded it is, and how fast that is changing.

### For modpacks and servers

- Blocks in the `sable_sailing:sail_accessories` block tag can be part of a sail but don't catch the wind.
- Water gets past any block that the air from Create's fans does: open doors and trapdoors, and everything in the `create:fan_transparent` block tag. Add to the `sable_sailing:not_watertight` block tag for others that should leak.
- `/sailing wind` tells how the wind blows, `/sailing wind hold <heading> <speed>` fixes it, and `/sailing wind release` lets it change again. Headings are in degrees, as on the F3 screen: 0 blows south, 90 west.
- The server config sets how hard the wind blows, how often it shifts, and how hard it pushes each sail block. It also sets how well hulls float, how fast they flood and drain, how hard water resists slipping sideways (`lateralDrag`, or 0 for not at all), and the largest ship that can hold air or have a keel.
- `flooding` in the server config is `GRADUAL` by default. `INSTANT` fills and drains hulls all at once, which is less work for the server and for players' computers: a hull dries out as soon as its pumps can draw water faster than it comes in. With `OFF`, a hull that has been dry stays dry, even with a hole in it.
- Players who need the frame rate can turn off `showHulls` in their own client config. The sea then shows inside hulls, but ships float and flood just the same.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.264 or later
- Sable 2.0.6 or later
- Create 6.0.10 or later
- Optional: Starcatcher 5.4 or later, whose rods troll too

## Development

- `./gradlew build` builds the mod's jar into `build/libs/`.
- `run-client.ps1` (or `./gradlew runClient`) launches the dev client, and `./gradlew runServer` a dev server. Both get Sable, Create and Create Aeronautics automatically, and Starcatcher along with the three mods it needs (LibTooltips, wd's Selling Bin and Fancy Tab Sections).
- The client also gets Sodium, Iris, Colorwheel and the BSL shaders, which you turn on in Iris's shader pack menu. Run `./gradlew runClient -Pshaders=false` to go without them, as Sable draws ships differently then.
- `./gradlew test` runs the unit tests, which don't need the game.
- `./gradlew runGameTestServer` runs the GameTests in `src/dev`, which aren't part of the released jar.
- Versions and the mod's metadata are set in `gradle.properties`.

## License

[GPL-3.0-or-later](LICENSE): GNU General Public License, version 3 or (at your option) any later version.
