# Sable Sailing

A sailing addon for [Sable](https://modrinth.com/mod/sable) and [Create](https://modrinth.com/mod/create), for NeoForge 1.21.1. A wind blows across the world, and it pushes any sail set with a Halyard Winch. Sable does the rest.

## Sailing

1. **Build a sail** from Create's sails, wool, or anything else in Create's `windmill_sails` block tag. Any shape works, flat or not. Create's sails hold together by themselves; join other blocks with super glue or honey glue.
2. **Put a Halyard Winch against it** and right-click the winch to assemble the sail. It refuses a sail that has anything else stuck to it, and says which block is the trouble.
3. **Turn the winch** one way to furl the sail and the other way to let it out. The slider on the winch's side sets how many degrees that takes, from 45 to 2880. Right-click again with the sail all the way out to turn it back into blocks.

A furled sail becomes rolls along the edge the winch is on. Each roll holds its share of the sail and drops it if broken. A half-furled sail catches half the wind.

**To turn a sail to the wind**, build the winch and its sail on a Swivel Bearing from Create Aeronautics, then assemble the sail once the bearing is running. A shaft into the back of the bearing carries on through it to the winch. Create's own bearings can carry a winch and a furled sail, but the sail doesn't work while they do.

**Flagpoles** show where the wind blows. Right-click one with more flagpoles to make it taller, with a banner to fly it, and with an empty hand to take the banner down.

### For modpacks and servers

- Blocks in the `sable_sailing:sail_accessories` block tag can be part of a sail but don't catch the wind.
- `/sailing wind` tells how the wind blows, `/sailing wind hold <heading> <speed>` fixes it, and `/sailing wind release` lets it change again. Headings are in degrees, as on the F3 screen: 0 blows south, 90 west.
- The server config sets how hard the wind blows, how often it shifts, and how hard it pushes each sail block.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.264 or later
- Sable 2.0.6 or later
- Create 6.0.10 or later

## Development

- `./gradlew build` builds the mod's jar into `build/libs/`.
- `run-client.ps1` (or `./gradlew runClient`) launches the dev client, and `./gradlew runServer` a dev server. Both get Sable, Create and Create Aeronautics automatically.
- `./gradlew runGameTestServer` runs the GameTests in `src/dev`, which aren't part of the released jar.
- Versions and the mod's metadata are set in `gradle.properties`.

## License

[GPL-3.0-or-later](LICENSE): GNU General Public License, version 3 or (at your option) any later version.
