# Sable Sailing

A sailing addon for [Sable](https://modrinth.com/mod/sable), [Create](https://modrinth.com/mod/create) and [Create Aeronautics](https://modrinth.com/mod/create-aeronautics), for NeoForge 1.21.1. A wind blows across the world, and it pushes any sail set with a Halyard Winch. Sable does the rest.

## Sailing

1. **Build a sail** from Create's sails, wool, or anything else in Create's `windmill_sails` block tag. Any shape works, flat or not. Create's sails hold together by themselves; join other blocks with super glue or honey glue. Super glue joins blocks that touch face to face, while a box of honey glue holds everything in it, gaps and all.
2. **Put a Halyard Winch against it** and right-click the winch to assemble the sail. The winch only has to touch it, like a Windmill Bearing touches its windmill. The sail can be on any side of the winch but its base and the ends of its shaft. It refuses a sail that has anything else stuck to it, and says which blocks are the trouble. It also refuses one that shares a box of glue with the winch, so leave the sail out of the box that holds the ship together.
3. **Turn the winch**, by either end of its shaft or through its base, one way to furl the sail and the other way to let it out. The slider on the winch's side sets how many degrees that takes, from 45 to 2880. Right-click again with the sail all the way out to turn it back into blocks.

A furled sail becomes one long roll on the edge the winch is on, from one end of the sail to the other. Each block of it holds its share of the sail and drops it if broken. A half-furled sail catches half the wind.

Only the broad side of a sail catches the wind, not its edges, so wool pulls as well as Create's sails do.

**To turn a sail to the wind**, build the winch and its sail on a Swivel Bearing from Create Aeronautics, then assemble the sail once the bearing is running. Furl a sail made of wool before you start the bearing, or it is left behind. A shaft into the back of the bearing carries on through it to the winch. Create's own bearings can carry a winch and a furled sail, but the sail doesn't work while they do.

**Flagpoles** show where the wind blows. Right-click one with more flagpoles to make it taller, with a banner to fly it, and with an empty hand to take the banner down.

**To sail across the wind**, give the ship a keel. Water resists anything long and narrow from moving sideways, so a ship with a keel goes where its bow points rather than wherever the wind pushes it.

- A keel is any row of blocks under the ship that is longer than it is wide. It works best at twice as long or more, however thick it is. Deeper is better, and a few side by side work too. A long, narrow hull does some of it by itself.
- The same shapes slide easily along their length, ahead or astern, so a long, narrow ship is faster than a stout one. The water holds them back more the faster they go.
- A rudder is the same on a Swivel Bearing under the stern, and steers once the ship is moving. Create's own bearings won't do, as what they carry doesn't count as part of the ship.
- A keel makes a ship lean more in a side wind, so build it wide or keep the weight low.
- Create Aeronautics' Contraption Diagram shows it as Lateral Drag, next to Wind. If the wind's arrow is ahead of it, the bow turns away from the wind; if behind, into it. There is nothing to show while the ship lies still. The hull's diagram leaves out the forces on a rudder or sail that is on a Swivel Bearing.

## Statues

**A Statue** is a player-sized figure on a platform, two blocks tall, to pose however you like. Use it as a figurehead at a ship's bow, a guard by a gate, or a monument in a square. It stands straight out from whatever face it is placed on: up from a floor, sideways from a wall, and upside down from a ceiling. Craft one from two stone above a smooth stone slab.

**Carve it as another mob at a stonecutter**: a player, creeper, villager, skeleton, enderman, pillager, piglin, cat or wolf. Each is that mob's own model at life size. An enderman takes three blocks, and a cat or a wolf just one; they sit unless posed otherwise. Carving it again stands it straight. What each can wear and hold:

| Model | Equipment |
| --- | --- |
| Player, skeleton, piglin | Armor and both hands, like an armor stand |
| Pillager | A helmet, and both hands |
| Enderman | Both hands |
| Villager | One thing, held in front of its crossed arms |
| Wolf | Wolf armor, dyed and cracked as on a real wolf |
| Creeper, cat | Nothing |

- **Right-click with an empty hand** to pose it. Click a part to select it, then drag one of its coloured rings to turn it about that axis, or drag the part itself to turn it freely. The diamond between its legs is the hips, which lean the whole figure, and the platform turns it to face another way. A creeper, cat or wolf has no hips; its body leans it instead. Drag empty space to look around it, right-drag to pan, and scroll to zoom. Ctrl+Z undoes, and the **?** in the corner lists the rest.
- The figure always settles onto the platform by its lowest point, which can be a foot, a hand, or even its head. If that point is past the platform's edge, Done turns red, and the pose can't be kept until something is back on the platform. Reset Pose stands it straight again, still facing the same way.
- **Sink the figure into its platform** for a bust or a half-buried ruin: select the platform and drag its green arrow down, a pixel at a time. Alt+G raises it back up. Something must still pass into the platform within its edges. Once placed, nothing below the platform's top is drawn, armor and held items included. The posing screen still shows it, so that the hidden part can be posed.
- **Pose it as it will be placed:** the turn button in the posing view's top right corner turns the platform and figure a quarter turn each click, the head going round clockwise. One click lays the statue on its side with its front up, as it sticks out from a wall, so that what hangs down in the view hangs down when placed; two hang it upside down, as from a ceiling. The view opens turned as the statue is placed, and only the view turns, not the pose.
- **Right-click with a whole block** to make the part clicked, the figure or the platform, look like it, as with Create's copycats. Create's wrench takes the block back off.
- **Right-click with armor or anything else** to dress it, as with an armor stand. Armor and things worn on the head, such as carved pumpkins and skulls, go where they are worn, and everything else goes in the hand nearest the click. A model that can't take something leaves it in your hand. Sneak-right-click with an empty hand to take back whatever is nearest the click.
- **Breaking it** drops what it wears and holds, and the blocks copied onto it. The statue itself keeps its model and pose, and its tooltip says "Posed". Placed again, it faces whoever placed it.
- **Copy a pose** by crafting a posed statue with an unposed one of the same model. The unposed one takes the pose, and the posed one stays in the grid, as a written book does when copied. Two posed statues make nothing.
- **Clear a pose** by crafting the statue alone or putting it in a grindstone. It comes out standing straight, still the same model.
- **Save a pose to use again** from the Saved Poses drawer, opened by the tab on the posing screen's right. Save Pose… keeps the pose being worked on under a name; a name you have used before, for any model, asks first whether to replace that pose, showing the two side by side. Clicking a saved pose puts it on the figure, still facing the same way; Ctrl+Z takes it off again. Hover over a pose's picture to see it larger. Only the poses for the statue's own model are listed, and the search finds them by name or by who saved them. On a server, tick **Other players** to see everyone's, not just yours. Hold Left Shift (set under Controls as Delete Saved Pose) and click a pose's picture, now a bin, to delete it; **Undo** at the foot of the list puts it back for a few seconds after. You can delete only your own; an operator can delete anyone's, after confirming. The panel sits in the middle of the screen and slides aside when the drawer opens.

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
- Water gets past any block that the air from Create's fans does: open doors and trapdoors, and everything in the `create:fan_transparent` block tag. Add to the `sable_sailing:not_watertight` block tag for others that should leak. Slabs and stairs let it through too, except where they fit together, as a top slab does with a bottom slab beside it.
- `/sailing wind` tells how the wind blows, `/sailing wind hold <heading> <speed>` fixes it, and `/sailing wind release` lets it change again. Headings are in degrees, as on the F3 screen: 0 blows south, 90 west.
- The server config sets how hard the wind blows, how often it shifts, how hard it pushes each sail block, and how much that push tips a ship forward or over (`lever`, 1 for as much as it would from up on the mast; 0.25 by default, so that ships with plenty of sail don't bury their bows). It also sets how well hulls float, how fast they flood and drain, how hard water resists slipping sideways (`lateralDrag`, or 0 for not at all), how much it slows down long, narrow ships moving lengthwise (`lengthwiseDrag`, or 1 for as much as any other) and at what speed they lose that advantage (`fullDragSpeed`), and the largest ship that can hold air or have a keel.
- `flooding` in the server config is `GRADUAL` by default. `INSTANT` fills and drains hulls all at once, which is less work for the server and for players' computers: a hull dries out as soon as its pumps can draw water faster than it comes in. With `OFF`, a hull that has been dry stays dry, even with a hole in it.
- Saved poses are kept with the world, as structure blocks keep structures: one file each in `generated/sable_sailing/poses`, named for the player then the pose, as `Steve-Big Wave.nbt`. A player has one pose to a name, so saving under one already used replaces that pose, after asking. Files copied in or deleted by hand show the next time someone opens the drawer, or within ten seconds while it is open. `maxSavedPoses` in the server config limits how many each player may keep (100 by default; replacing one doesn't count), and each save and delete is written to the server log.
- Players who need the frame rate can turn off `showHulls` in their own client config. The sea then shows inside hulls, but ships float and flood just the same.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.264 or later
- Sable 2.0.6 or later
- Create 6.0.10 or later
- Create Aeronautics 1.3.3 or later, for its Physics Assembler, Swivel Bearing and honey glue
- Optional: Starcatcher 5.4 or later, whose rods troll too

## Development

- `./gradlew build` builds the mod's jar into `build/libs/`.
- `run-client.ps1` (or `./gradlew runClient`) launches the dev client, and `./gradlew runServer` a dev server. Both get Sable, Create and Create Aeronautics automatically, and Starcatcher along with the three mods it needs (LibTooltips, wd's Selling Bin and Fancy Tab Sections).
- The client also gets Sodium, Iris, Colorwheel and the BSL shaders, which you turn on in Iris's shader pack menu. Run `./gradlew runClient -Pshaders=false` to go without them, as Sable draws ships differently then.
- `./gradlew test` runs the unit tests, which don't need the game.
- `./gradlew runGameTestServer` runs the GameTests in `src/dev`, which aren't part of the released jar.
- `./gradlew runClientHarness` checks what the GameTests can't see. It opens the game, which then plays by itself:
  - It builds statues in a new flat world and takes screenshots of them.
  - It works the posing screen with the mouse and keyboard.
  - It checks what the server kept.
  - It closes the game, and the task fails if any check did.

  Screenshots go to `run-harness/screenshots` and results to `run-harness/harness/results.txt`. The run goes without shaders unless you add `-PharnessShaders=true`. New scenes go in `src/dev/.../client`, alongside `StatueScenes`.
- Versions and the mod's metadata are set in `gradle.properties`.

## License

[GPL-3.0-or-later](LICENSE): GNU General Public License, version 3 or (at your option) any later version.
