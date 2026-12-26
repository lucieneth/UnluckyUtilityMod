<div align="center">

<img src=".github/assets/logo-wordmark.png" alt="Unlucky Client" width="560" />

**A Fabric utility client that cares how it looks.**

Two ClickGUI styles, a HUD you can drag anywhere, a full ESP suite, and 220 modules,<br>
built for singleplayer and anarchy servers.

[![Release](https://img.shields.io/github/v/release/lucieneth/UnluckyUtilityMod?style=for-the-badge&color=8b5cf6&label=download)](https://github.com/lucieneth/UnluckyUtilityMod/releases/latest)
[![Minecraft](https://img.shields.io/badge/minecraft-26.4.1-62b47a?style=for-the-badge)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/fabric-0.19.5%2B-dbd0b4?style=for-the-badge)](https://fabricmc.net/use/)
[![License](https://img.shields.io/badge/license-CC0--1.0-3b82f6?style=for-the-badge)](LICENSE)

![visitors](https://visitor-badge.laobi.icu/badge?page_id=lucieneth.unluckyutilitymod&left_text=visitors&format=true&logo=github)

<img src=".github/assets/esp-2d.jpg" alt="2D ESP, name tags, tracers and the HUD" width="100%" />

</div>

---

## What is this?

Unlucky Client is a utility mod for Minecraft 26.4.1 on Fabric. Its rule is simple: if something
is on your screen, it should look good. So every widget can be styled, every module has its own
live preview, and the menus are as nice to use as they are to look at.

It's packed, too. There's crystal and anchor PvP, elytra and mace tricks, base hunting,
schematic printing, highway building and a long list of small quality-of-life fixes.

> [!WARNING]
> **This is a cheat client.** It's made for **singleplayer and anarchy servers**. There is
> **no anticheat bypass** and there never will be. Don't take it somewhere it isn't welcome and
> then act surprised.

## Screenshots

<table>
  <tr>
    <td width="50%"><img src=".github/assets/clickgui-skeet.jpg" alt="Skeet-style ClickGUI" /></td>
    <td width="50%"><img src=".github/assets/clickgui-future.jpg" alt="Future-style ClickGUI" /></td>
  </tr>
  <tr>
    <td align="center"><b>Skeet ClickGUI</b>: one tidy window with category tabs and search</td>
    <td align="center"><b>Future ClickGUI</b>: every category on screen at once</td>
  </tr>
  <tr>
    <td><img src=".github/assets/preview-character.jpg" alt="Character preview tab" /></td>
    <td><img src=".github/assets/preview-blocks.jpg" alt="Blocks preview tab" /></td>
  </tr>
  <tr>
    <td align="center"><b>Live previews</b>: drag to rotate your model while you tweak chams and capes</td>
    <td align="center"><b>Block previews</b>: outlines, break indicators and ESP on a little test scene</td>
  </tr>
  <tr>
    <td><img src=".github/assets/chams.jpg" alt="Galaxy chams" /></td>
    <td><img src=".github/assets/xray.jpg" alt="XRay" /></td>
  </tr>
  <tr>
    <td align="center"><b>Chams</b>: solid, glowing or image-filled silhouettes</td>
    <td align="center"><b>XRay</b>: only the blocks that matter</td>
  </tr>
</table>

<div align="center">
  <img src=".github/assets/hud-editor.jpg" alt="HUD editor" width="100%" />
  <br><b>HUD editor</b>: drag, snap, duplicate and restyle 25 widgets
</div>

## Highlights

- **Two ClickGUIs, one config.** Skeet keeps everything in one neat window. Future spreads every
  category across the screen. Switch between them under *Theme → ClickGUI style*.
- **A HUD that's actually yours.** Widgets snap to edges, centres and each other. There are
  safe-area guides for chat, the hotbar and boss bars, and you can hold `Ctrl` for pixel-exact
  placement. Every widget has its own colours, scale, anchor and animation, and you can
  duplicate one to get an independent copy.
- **ESP that reads at a glance.** Shader silhouettes, CS-style 2D boxes with health and armor
  bars, chams, tracers, name tags with enchanted gear, and pop chams for when someone burns a totem.
- **Real combat math.** CrystalAura, AnchorAura and BedAura all use a proper damage model.
  AutoTotem looks at the fall you're committed to and the crystals in range, not just your health
  bar. Rotations are silent, so your body turns while your camera stays put.
- **Builders that build.** Print Litematica schematics, pave highways, dig out a box between
  two corners, or catalogue every chest in your base with ChestManager and search it later.
- **Atlas.** Press **M** to open a full-screen map of explored terrain. The map uses Minecraft's
  own paper, map colors and markers. It remembers your exploration per world and dimension.
- **Seed Finder.** Explore a seed's biomes in all three dimensions. Click **Biomes** to switch to
  structures, select a type and use **Nearest**. Gold dots are possible sites based on vanilla
  placement and biome rules. Terrain can prevent generation. Custom world generation isn't covered.
- **Capes for everyone.** Official capes come straight from Mojang. Community capes stream live
  from the [Capes repo](https://github.com/lucieneth/Capes), so new capes show up without an update.

## Features

Click a category to see everything in it. Every module is listed.

<details>
<summary><b>⚔️ Combat</b> (31 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| AnchorAura | Places, charges and detonates respawn anchors using a damage model |
| ArrowDodge | Sidesteps projectiles that are predicted to hit you |
| Aura | Attacks nearby targets |
| AutoCity | Breaks a target's surround block to open a crystal spot |
| AutoClicker | Clicks so you don't have to |
| AutoLog | Leaves the server before something kills you |
| AutoTotem | Keeps a totem in your offhand when something is about to kill you |
| AutoTrap | Boxes a target in with a chosen trap preset (with a 3D pattern editor) |
| AutoWeapon | Switches to the best weapon for each hit |
| AutoWeb | Puts cobwebs at a target's feet and head |
| BedAura | Places and detonates beds where they explode, using a damage model |
| BlatantMaceKill | Spoofs a lethal mace fall while you stay on the ground |
| BowAimbot | Leads your bow aim without firing for you |
| Burrow | Places a block at your feet during a vanilla-valid jump |
| Criticals | Turns your hits into critical hits |
| CrystalAura | Places and detonates end crystals using a damage model |
| Dodge | Sidesteps out of melee combos |
| ElytraMace | Takes your elytra off for a real mace smash at the end of a dive, then puts it back on |
| ElytraTarget | Steers an elytra glide toward a target without flying into terrain |
| Hitboxes | Widens attack selection without changing world collision |
| HoleFill | Fills the holes an opponent could use |
| LegitAimbot | Gentle, visible camera assistance near a target |
| LegitMaceKill | Amplifies mace damage only while you're genuinely falling |
| MaceCombo | Chains mace smashes by relaunching with wind charges |
| Quiver | Shoots tipped arrows up at yourself |
| Reach | Extends normal block and entity targeting |
| SelfTrap | Covers your own head against crystals and anchors |
| ShieldBreaker | Disables a raised shield with a quick axe hit |
| Surround | Walls the four squares around your feet (with a 3D pattern editor) |
| TargetStrafe | Orbits the closest target while you hold W |
| TriggerBot | Attacks whatever you're aiming at |

</details>

<details>
<summary><b>🧍 Player</b> (33 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| AntiAFK | Small, reversible activity so you don't get kicked |
| AntiHunger | Reduces hunger drain from jumping and sprinting |
| AutoArmor | Equips the best armour you're carrying |
| AutoCraft | Crafts recipe-book items in an open crafting menu |
| AutoEat | Eats when you get hungry, with a food blacklist |
| AutoExtinguish | Water-buckets fire away, then cleans up after itself |
| AutoFish | Reels in and recasts when a fish bites |
| AutoOminousBottle | Drinks an ominous bottle when Bad Omen runs out |
| AutoReplenish | Refills a hotbar stack before it runs out, keeping the exact item variant |
| AutoRespawn | Respawns after a configurable delay |
| AutoTool | Swaps to the best tool for the block, with Silk Touch for ender chests and an anti-break floor |
| AutoXPRepair | Repairs mending gear with XP bottles |
| ChestCleaner | Throws selected items out of the container you have open |
| ChestStealer | Loots chests, barrels and shulkers reliably with delayed, server-synced clicks |
| DonkeyRitual | Turns filler blocks into a saved creative hotbar, theatrically |
| ElytraSwap | Swaps chestplate and elytra, and replaces worn-out wings |
| EndermanLook | Keeps your server-side look away from an enderman's eyes |
| FakePlayer | Spawns client-only practice targets |
| FastUse | Removes the delay between right-click uses |
| FreezeGuard | Puts on a leather piece while you freeze, and warns about Frostbite |
| GhostHand | Uses interactable blocks behind an obstruction, at legal reach |
| Honker | Honks at arriving players |
| HotbarLoadout | Restores a saved creative hotbar in survival with full components intact |
| InfiniteInteract | Reaches blocks and entities up to about 12 blocks away |
| InventoryCleaner | Sorts your inventory and throws out only what you allowed |
| LiquidInteract | Lets normal interactions target water and lava |
| MiddleClickAction | Middle-click throws a pearl, rocket, wind charge or XP bottle |
| NoMissDelay | Removes the attack cooldown after a miss |
| NoRotate | Accepts server position corrections without moving your camera |
| Offhand | Picks your non-totem offhand item |
| PagePirate | Reads books around you into chat |
| QuickStash | Adds take-all and store-all buttons to chests, barrels, shulkers, hoppers and more |
| XCarry | Keeps the 2×2 crafting grid usable as four extra slots |

</details>

<details>
<summary><b>🏃 Movement</b> (43 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| AFKVanillaFly | AFK elytra flight that holds your altitude |
| AirJump | Jumps again mid-air, or holds you at a level |
| AntiLevitation | Ignores levitation |
| AntiVoid | Predicts falls into the void and rescues you |
| AutoSprint | Sprints for you, in any direction |
| AutoWalk | Holds a direction with simple safety stops |
| Blink | Holds back your movement packets, then sends them all at once |
| BoatFly | Fly the boat you're riding with WASD, jump and sprint |
| BunnyHop | CS-style bunny hopping |
| ClickTP | Teleports you to the block you click |
| CreativeFlight | Fly like you're in creative |
| ElytraFly | Boost, or fly flat while gliding |
| ElytraRecast | Restarts a glide that got interrupted |
| EntityControl | Steer ridden mobs without a saddle or steering item |
| EntitySpeed | Controls the speed of whatever you're riding |
| EventlessFly | Direct-packet flight that skips ordinary movement events |
| FakeFly | Elytra flight without an elytra (singleplayer/LAN only) |
| FastClimb | Climbs ladders and vines faster |
| InventoryMove | Move and look around with a screen open |
| Jesus | Walk on water |
| Jetpack | Rocket upward on the jump key |
| Line | Finds the key presses for a jump you point at, draws the path, and makes it while you hold a key |
| LongJump | A boosted jump through normal movement |
| NoFall | Removes fall damage |
| NoJumpDelay | Removes the delay between jumps |
| NoPush | Ignores pushing from entities and blocks |
| NoSlow | Cancels your own movement slowdowns |
| Parkour | Jumps automatically at the edge of a block |
| Phase | Move through blocks |
| ReverseStep | Drops off ledges at a chosen speed |
| RoadTrip | Travel reports and safeties for long AFK trips |
| RocketJump | Rocket-boosted jumps |
| RocketMan | Easy firework elytra flight |
| SafeWalk | Won't let you walk off ledges |
| Speed | Move faster than normal |
| Spider | Climb walls |
| Step | Walk up taller blocks without jumping |
| Timer | Speeds up or slows down the game tick rate |
| TridentFly | Riptide flight without rain, water or the enchant |
| Updraft | Wind charge jump boosts |
| Velocity | Controls knockback and other pushes |
| WindChargeJump | Jumps when you throw a wind charge under yourself |
| Yaw | Locks your facing to a fixed direction |

</details>

<details>
<summary><b>👁️ Render</b> (55 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| 2DESP | CS-style screen-space boxes with health and armor bars |
| 3DSkinLayers | Voxel second skin layer instead of the flat one |
| AntiInvis | Shows invisible entities as translucent |
| Atlas | Compact terrain map with waypoints: left-click for a temporary one, right-click to name and save one |
| AutoDrawDistance | Holds an FPS target by adjusting render distance |
| BetterTab | A tab list that scales and tells you who is who |
| BlockOutline | Restyles the selected-block outline. Placement ghost previews collisions, connected blocks, falling blocks and fluid spread |
| Breadcrumbs | Draws a trail behind you |
| BreakIndicators | Shows block-break progress for you and other players |
| CameraTweaks | Third-person distance, wall clipping and scroll to zoom |
| Chams | Renders entities as solid, see-through silhouettes |
| ChunkFade | Set how long terrain takes to fade in with the vanilla renderer |
| ContainerMemory | Aim at a chest, barrel or shulker to see the last recorded contents |
| ElytraPhysics | Cape-like sway physics for your elytra |
| EntityOwner | Shows who owns that pet or projectile |
| FocusFps | Caps FPS while the window is unfocused |
| FoodOverlay | Full AppleSkin: saturation, exhaustion, restore previews and food tooltips |
| Freecam | Fly the camera around freely |
| Freelook | Look around without turning your body |
| Fullbright | Lights up the whole world |
| Heads | Player heads next to names in chat |
| HealthIndicators | Floating damage and healing numbers |
| HideArmor | Hides player armor, always or outside combat, with a fade |
| HitEffects | Particles, a hitmarker and hitsounds where hits land |
| HoleESP | Marks holes a crystal can't reach into |
| ItemESP | Labels and tracers for dropped items |
| ItemFrames | Culls distant item frames, a big FPS win in storage rooms |
| ItemHighlight | Highlights chosen items in any container |
| ItemPhysics | Dropped items lie flat and tumble as they fall |
| LightOverlay | Marks ground where hostile mobs can spawn |
| LogoutSpots | Marks where players were when they logged out |
| NameTags | Rich name tags with gamemode, health, ping, distance and enchanted armor |
| MiningInfo | Estimated break time, tool suitability and common drops beside the crosshair |
| NBTTooltip | Shows raw item data and copies it from the tooltip |
| NoFog | Removes distance, Nether and End fog |
| NoHurtCam | Removes the camera tilt when you take damage |
| NoRender | Turns off overlays, the totem animation, boss bars and situational fog |
| NoWeather | Clear skies, always |
| PearlChecker | Labels pearls and predicts where they'll land |
| PopChams | Flashes a fading ghost over players who pop a totem |
| RainbowEnchant | Recolours the enchantment glint |
| Shader | Silhouette highlighting through the ESP mask |
| Slice | Cuts the terrain away along a plane, like a section view, so you can see inside it |
| SpikeESP | Marks icicles and dripstone that can fall on you, and warns before you land on one |
| TimeChanger | Changes the rendered time of day |
| TNTTimer | Shows primed TNT fuse time and who lit it |
| Tracers | Draws lines to selected entities |
| Trajectories | Predicts held and fired projectile paths |
| TunnelESP | Highlights dug tunnels |
| ViewModel | Repositions your first-person hands |
| VoidESP | Marks holes in the bedrock that lead to the void |
| Waypoints | Beams and labels for saved places, and a marker where you died. Manage them with the pin button in the menu toolbar. Each server and world has its own list |
| Weather | Overrides the client-side weather |
| XRay | See only the blocks that matter, with presets and a block picker |
| Zoom | Hold a key to zoom in smoothly |

</details>

<details>
<summary><b>🌍 World</b> (35 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| Archaeology | Finds suspicious sand and gravel |
| AutoBreed | Feeds nearby animals that can breed |
| AutoBrew | Brews potions from assigned chests |
| AutoDoors | Opens doors for you, and closes them behind you |
| AutoFarm | Harvests grown crops around you |
| AutoMount | Mounts nearby rideable entities |
| AutoNametag | Uses name tags on chosen entities |
| AutoShear | Shears nearby sheep without breaking your shears |
| AutoSign | Writes placed signs with your last sign's text |
| AutoSmelt | Feeds and empties an open furnace |
| AutoWither | Builds a wither for you |
| BannerData | Right-click a banner to read its data |
| BaseFinder | Flags chunks somebody has built in, and remembers them per server |
| BlockAirPlace | Place blocks against air |
| CaveFinder | Finds the cave biome you pick, through walls |
| ChatSigns | Reads nearby signs into chat |
| ChestManager | A searchable record of every chest in your base (`.cm`) |
| Excavator | Digs out the box between two corners (`.excavate`) |
| HighwayBuilder | Digs and paves a straight highway |
| LiquidFiller | Fills liquid sources in reach |
| NewChunks | Highlights chunks that are likely newly generated |
| Nuker | Breaks all matching blocks around you |
| ObsidianFarm | Places and mines ender chests for obsidian |
| Printer | Prints nearby Litematica blocks, with optional job automation |
| Scaffold | Builds a bridge, a tower, or a safe one-block descent under you |
| Search | Find any block and see it through walls |
| SpawnProofer | Covers spawnable ground around you |
| SpeedMine | Finishes the block you're mining sooner |
| StashFinder | Records chunks that are full of storage |
| StrongholdFinder | Estimates the stronghold from your Eye of Ender throws |
| TreasureESP | Finds buried chests |
| VanityESP | Highlights map art and banners |
| VeinMiner | Break one ore, get the whole vein |
| VillagerRoller | Rerolls librarian books automatically (by FlexCoral) |
| WaxAura | Waxes signs in reach |

</details>

<details>
<summary><b>🧰 Misc</b> (18 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| AdBlocker | Blocks chat advertisers |
| AntiToS | Censors blacklisted words when they're drawn |
| AutoReconnect | Puts you back on the server you fell off, and knows a kick from you leaving |
| BetterChat | Timestamps, collapsed duplicate lines and regex filtering |
| BibleBot | Sends a random Bible verse on a timer |
| BookTools | Book editing and reading helpers |
| ChatTag | Highlights your name in chat, with an optional ping |
| ChatWaypoints | Click coordinates in chat to track them in the current dimension |
| DiscordRPC | Shows Unlucky Client on your Discord profile |
| GamemodeNotifier | Tells you when players switch gamemode |
| Greentext | Prefixes your chat with `>` so the server shows it green |
| InventoryInfo | Richer tooltips: shulker, ender chest, map, banner and book previews |
| JukeboxControls | Shuffles, sorts and queues songs in the jukebox playlist |
| Notifier | Alerts for visual range, totem pops and low durability |
| Panic | One key that turns off everything the server can see |
| SoundLocator | Logs nearby sounds with coordinates |
| Spam | Sends a chat message on a timer |
| Spinbot | Visual-only spin, CS:GO style |

</details>

<details>
<summary><b>🎨 Client</b> (5 modules)</summary>
<br>

| Module | What it does |
| --- | --- |
| Capes | Wear a custom cape, or hide your own |
| Friends | Middle-click players to friend them, with dots in the tab list, name tags and chat |
| HUD | Draws the client HUD and holds the shared panel style |
| Theme | Accent colours, menu blur and the ClickGUI style |
| UnluckyUsers | See other Unlucky users and their capes |

</details>

<details>
<summary><b>🖥️ HUD widgets</b> (25 widgets)</summary>
<br>

| Widget | What it shows |
| --- | --- |
| ArmorHUD | Your armor and its durability |
| ArrayList | Your enabled modules, with an animated gradient |
| Brewing | AutoBrew's progress |
| CompassBar | A compass strip with player heads on it |
| Coords | Your position, plus the other dimension's coordinates |
| CrystalMap | Your target plus a little 3D map of every crystal spot around them, coloured by damage |
| CustomText | Whatever you want it to say |
| Freeze | Freezing effect timer, frost meter and leather immunity |
| Greeter | A friendly hello |
| Info | FPS, ping, TPS and time rows |
| InventoryViewer | Your inventory, always visible |
| ItemCounter | How many of an item you're carrying |
| ItemPickups | What you just picked up |
| Keystrokes | WASD, mouse buttons and CPS |
| Layers | Printer layer progress |
| Materials | What the Printer still needs |
| PlayerModel | Your character, live |
| PopCounter | Totem pops per player |
| PotionHUD | Active effects and their timers |
| Printer | Printer status |
| Radar | A minimap sharing terrain and waypoints with Atlas, with edge arrows for distant targets |
| SessionInfo | Kills, deaths and K/D |
| Speedometer | Your speed, with a sparkline |
| TargetHUD | Your target's model, health, gear and potions |
| Watermark | The Unlucky logo |

</details>

<details>
<summary><b>💬 Chat commands</b></summary>
<br>

Type these in chat with a `.` prefix, with tab completion as you type. `.help` lists everything.

| Command | What it does |
| --- | --- |
| `.toggle <module>` / `.t` | Toggle a module |
| `.bind <module> <key>` | Bind a module to a key |
| `.friend add\|remove <name>` | Manage friends |
| `.waypoint` / `.wp` | Add, remove and list waypoints |
| `.vclip up\|down <blocks>` | Short vertical clip |
| `.hclip <blocks>` | Short horizontal clip |
| `.drop hand\|hotbar\|all` | Drop items in bulk |
| `.peek` | Peek inside the shulker you're holding |
| `.server` | Address, brand, version and the plugins the server exposes |
| `.fov [value]` | Read or set your FOV from chat |
| `.macro add <key> <line>` | Bind a chat line to a key |
| `.give <item> [count]` / `.enchant <enchantment> [level]` | Creative helpers |
| `.excavate` | Drive the Excavator |
| `.cm` | Search and manage ChestManager records |
| `.stashes` | Browse what StashFinder recorded |
| `.panic` | Same as the Panic key |

There's also a CS:GO-style console on `;`.

</details>

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft **26.4.1**.
2. Download the latest jar from [Releases](https://github.com/lucieneth/UnluckyUtilityMod/releases/latest).
3. Put it in your `mods` folder along with [Fabric API](https://modrinth.com/mod/fabric-api).
4. Launch the game. The window title says `Unlucky Client` once it has loaded.

You'll need Java 25. Still on 26.2? Use [v2.3.1](https://github.com/lucieneth/UnluckyUtilityMod/releases/tag/v2.3.1),
which lives on the `26.2` branch.

## Controls

| Key | Action |
| --- | --- |
| `Right Shift` | Open the ClickGUI |
| `Right Ctrl` | Open the HUD editor |
| `M` | Open or close Atlas. Opening it extends recording to the full render distance |
| `C` (hold) | Smooth zoom |
| `;` | Open the console |

Any module can be bound to a key from its **Bind** row in the ClickGUI. The icon bar at the
top switches between the ClickGUI, HUD editor, Friends and Configs, and it works from the title
screen too. Everything saves to `config/unlucky/` automatically.

In either ClickGUI, press **Ctrl+F** and try `@render ghost opacity`. Click a setting or
use **↑ / ↓** and **Enter** to jump to it. An amber highlight means the setting is inactive.
Opening it leaves its parent feature off. **Esc** returns to the results.

The empty search field offers three shortcuts. **Favorites** lists starred modules.
**Recent** remembers the last ten modules edited in either ClickGUI. **Pins** opens
individual settings. Hover over a module title to star it, or middle-click a setting's
label to pin or unpin it. These shortcuts stay local when sharing profiles.

Combine category filters with `@enabled`, `@disabled`, `@bound`, `@conflicts`, `@modified`,
`@favorite`, `@recent` or `@pinned`.

Pause over a setting to see its default. Hover over a changed row to reveal its reset arrow.
The arrow on a module title resets all its settings and its keybind, keeping the module's
on/off state. **Ctrl+Z** undoes up to 64 setting edits while the ClickGUI stays open.
A slider drag or a full module reset counts as one edit.

**Radar and Atlas** share one map. Radar records nearby terrain from the moment you
join a world, including when its widget is hidden. Enabling Atlas extends coverage
to the full render distance. Disabling it keeps the local Radar area up to date.
The compressed tiles live in `config/unlucky/atlas/` per world and dimension.
Drag inside the map to pan, scroll to zoom at the cursor and press **Space** to
center on yourself. The header also has Center, zoom and close buttons.

Click a destination in **Atlas** or **Seed Finder**, or click coordinates with **ChatWaypoints**
enabled. A single temporary pin shows direction and distance. It clears on arrival, disconnect,
a right-click on it in Atlas, or from the Waypoints menu. Right-clicking in Seed Finder still copies coordinates.
**Radar waypoints** shows that pin and visible Atlas waypoints as diamonds. A target
beyond the minimap becomes an arrow on the edge, including when the map rotates.

**ContainerMemory** shares ChestManager's local records. The preview shows the last observed
item types and counts. Contents can change while the container is closed.

**BlockOutline → Placement ghost** previews the held block. A red model indicates
blocked placement. A fainter second model shows where a falling block should
land. Nearby fences, walls, panes, stairs, double chests and redstone dust preview
their updated shapes. Dust shows connections only, without circuit power changes.

**Simulate fluids** predicts up to 512 cells and 64 waves. Aim a block into a stream to
preview the new flow. Amber outlines mark water that should recede. **Animated flow**
plays the waves at **Fluid speed** (0.5–5×). **Fluid consequences** outlines
blocks at risk in orange. Enable **Placement info** for a small readout near
the crosshair with the predicted spread, horizontal distance and affected blocks.
These previews use local terrain and vanilla rules. Server behavior can differ.

**Theme → ClickGUI style** also styles Atlas, Friends, Configs, Console, the HUD editor
and their menus. In Future, **Color** sets the accent, **Panel opacity** controls
the glass and **Background dim** darkens the scene behind it. **Blur** applies
inside Future panels and across the backdrop in Skeet.

**Theme → GUI animation speed** controls the short transitions in Skeet, Future
and HUD settings. **1×** uses the previous **0.5×** timing (160–180 ms).
Choose **0.5×** for half speed, **2×** for double speed or **0** to turn
transitions off. Dropdowns are clickable as soon as they open and sliders
track the pointer directly while dragging.

**Configs** shows a comparison before loading, importing or restoring a profile.
Click a row to include or skip that change, or use **Deselect all** to start with
an empty selection. Confirm to apply the selected values. **Esc** cancels the review.
Import saves the complete profile in the local library even when you apply only
some of its settings.

**Configs → Backups** keeps the last ten configuration snapshots. Loading a profile
or restoring a backup saves your current settings first, including unsaved edits.
Choose **Restore** to use an earlier snapshot. The client writes configuration files to
a temporary file in the same folder and replaces the destination atomically.

**Configs → Performance** samples enabled modules once per second while open.
Click a column to sort by name, average tick time, average render time per frame
or the slowest tick. **Record 10s** closes the menus for a gameplay sample.
Return to Performance to inspect it and choose **Live** to resume sampling.
Times are CPU milliseconds spent in module ticks and instrumented overlay, HUD
and world rendering callbacks. A dash means no render sample was available.
Totals cover the measured callbacks only. GPU execution and other game work
are outside these measurements.

**What's New** opens only when you choose it in Configs or below the Alts and
ClickGUI buttons on the main menu when space permits. The archive works offline.
Use the arrow keys to switch releases, the wheel to scroll and Esc to return.

In the **HUD editor**, right-click a widget to preview it on its own. Switch between
**Widget**, **Layout**, **Style**, **Text** and **Motion**. Drag the panel by its title
to move it out of the way. Press **Esc** to return to the full layout.

The canvas starts in **Active** mode. Choose **All** to see disabled widgets too.
The list always contains every widget. Click a name to toggle it, or use **−** to
collapse the list. Groups are saved with the layout.

| HUD editor control | Action |
| --- | --- |
| Shift + click | Add or remove a widget or group from the selection |
| Drag on empty space | Select widgets in a rectangle. Hold Shift to extend the selection |
| Ctrl + drag | Move the selection without snapping |
| Ctrl + G / Ctrl + Shift + G | Group / ungroup |
| L, C, R / T, M, B buttons | Align to the selection bounds, or to the screen for a single widget or group |
| H= / V= buttons | Space three or more widgets or groups evenly across or down |
| Ctrl + C / Ctrl + V | Copy Style, Text and Motion from one widget and apply to the selection, preserving content and layout |
| Ctrl + Z / Ctrl + Y | Undo / redo within the current editor session, up to 64 changes |
| Tab | Hide or show the tools |
| R | Preview six resolutions without resizing the window. Use the arrow keys or mouse wheel to switch and Esc to return |

A fresh install turns on only visual basics such as Fullbright, Zoom and inventory previews.
Everything else is off until you switch it on.

There's also an in-game **skin and cape changer** on the title screen. It makes real account
changes through Mojang's API, not spoofed ones.

## Capes

Capes are streamed rather than bundled. Official capes come from Mojang's own servers, and
community capes come live from the [Capes repo](https://github.com/lucieneth/Capes). Add a PNG
there and it shows up in everyone's picker on their next launch, with no client update needed.
Everything is cached in `config/unlucky/capes/` for offline use.

## Building from source

```
run.bat             # double-click dev launcher (Windows)
gradlew runClient   # launch a dev client
gradlew build       # build the jar into build/libs/
build.bat           # Windows: build + copy the jar to the repo root
gradlew genSources  # decompiled MC sources for API reference
```

You'll need JDK 25. Local builds are always versioned `dev` (`unlucky-dev.jar`). Real version
numbers only exist on releases, which CI cuts automatically when a `v*` tag is pushed.

The layout follows Meteor: `module/`, `settings/`, `gui/clickgui/`, `gui/hud/`, `util/` and `mixin/`.

## Credits

- **[Lucien](https://github.com/lucieneth)** – author and maintainer.
- **[Claude](https://claude.com/claude-code)** – pair programmer on much of the codebase.
- **[ChatGPT](https://chatgpt.com/)** – lesser programmer, wrote some of the modules.
- **[Meteor Client](https://github.com/MeteorDevelopment/meteor-client)** – the project layout and plenty of module ideas.
- **Future** and **Skeet** – inspiration for the two alternative ClickGUI styles.
- **[FabricMC](https://fabricmc.net/)** – the loader and toolchain everything runs on.

<a href="https://github.com/lucieneth/UnluckyUtilityMod/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=lucieneth/UnluckyUtilityMod" alt="Contributors">
</a>

## Feedback

- Found a bug or want a feature? [Open an issue](https://github.com/lucieneth/UnluckyUtilityMod/issues).

<div align="center">
<br>
<sub>Released under <a href="LICENSE">CC0-1.0</a>. Do whatever you like with it.</sub>
</div>
