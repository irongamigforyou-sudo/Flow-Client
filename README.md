# Flow-Client

Flow-Client is a Minecraft: Java Edition launcher for Windows with its own in-game mod, for Minecraft 26.3 on Fabric. The launcher installs and starts the game and adds mods from Modrinth. The mod adds friends, phone calls between players, cosmetics, emotes, waypoints, a minimap, a HUD editor and a recorder.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.

## Sign-in and game ownership

Flow-Client uses standard Microsoft OAuth authentication to verify game ownership. It does not bypass login, license, or safety checks.

- Players sign in on Microsoft's own page with the OAuth 2.0 device code flow. Flow-Client never sees or asks for a password.
- It then uses the usual Xbox Live and Minecraft services sign-in. An account that doesn't own Minecraft: Java Edition is refused.
- The scopes are `XboxLive.signin` and `offline_access`. Only the refresh token is saved, encrypted for the player's Windows account. The Minecraft access token stays in memory and is passed only to Minecraft's own services and to the game. It is never sent to the Flow server.
- Game files are downloaded from Mojang's servers and are not part of this repository.

The code is in [`Account.java`](launcher/src/main/java/dev/flowza/launcher/core/Account.java).

## Status

In development (version 0.1.0). There is no public release yet.

- **Working in development builds:** the launcher, installing the game and mods, and the in-game features.
- **Waiting for approval:** signing in from the launcher needs Mojang to approve Flow-Client's app ID. Until then, Flow-Client makes a pack that is opened and played in the Modrinth App, with that app's own sign-in. Flow-Client doesn't read that app's accounts.
- **Not yet online:** the Flow server for friends and calls has only run on a developer's PC.

## Contact

irongamigforyou@gmail.com

## Parts

- `launcher`: the app. Installs and starts the game, adds mods from Modrinth, imports from other clients.
- `mod`: what Flow adds in the game.
- `relay`: the Flow server. It carries calls, texts, friends, trades and news, and keeps everybody's coins and items.
- `shared`: rules the launcher, mod and server agree on, such as quests and prices.
- `art`: programs that draw the icons, logo and cosmetics.

## Keys in the game

All of them can be changed under Options, Controls.

| Key | What it does |
| --- | --- |
| Right Shift | Flow menu |
| J, Y, M, N | Phone, answer, mute, flip the camera |
| K | Cosmetics and shop |
| R | Emotes |
| Z | Point at a spot for friends (sneak for danger) |
| B, U | Add a waypoint, minimap on or off |
| C, Left Alt, H | Zoom, freelook, fullbright |
| F7 | Flow Recorder |
| F8 | Save the last moments |
| F9, F10 | Record, mark a moment |

## Flow Recorder

Records the game window with the graphics card, so the game itself does no work for it. It needs FFmpeg, which the Record page downloads once into `.flowclient\ffmpeg` and checks against its published checksum. Windows only.

- Videos go to `Videos\Flow`. While recording, one-second pieces are kept in `.flowclient\recorder`. A recording that a crash cut off is put together at the next start.
- Game sound, everything else on the PC (Discord, music) and the mic are separate sources. Only game sound is on at first.
- Instant replay is off at first. Once on, kills can be clipped by themselves, and deaths too.

## Cosmetics, coins and quests

The pictures on cosmetics are painted by `art/Cosmetics.java`, and the pixel icons and the coin come from `art/icons.txt` and `art/Pixels.java`.

Coins come from the three daily quests and from the owner's Admin page. They cannot be bought. While the Flow server is reachable it keeps the coins and items; without it they are in `.flowclient\wardrobe.json`.

- **Flow's own cosmetics** are drawn by `art/Cosmetics.java`. After changing it, run `java art/Cosmetics.java mod/src/main/resources/assets/flow/cosmetics.json`.
- **Making one in the game:** open Make your own and drop a picture (cape) or a Blockbench `.bbmodel` with one texture (hat, face, wings or back) on the window. The model stands on y 0 and faces north; the head is y 24 to 32.

## The Flow server

Friends, calls, trades, news and seeing each other's cosmetics need it.

- **To try it on one PC:** turn on "Run the Flow server on this PC" in the launcher's Settings and fill in your Minecraft name. That account is the owner and sees the Admin page in the Flow menu.
- **For everybody:** run `relay` on a server with a `wss://` address and `--owner <your Minecraft UUID>` (or `FLOW_OWNER`), and enter the address in the launcher's Settings.

## Building and testing

Needs JDK 26 in `JAVA_HOME`.

- `package.ps1` builds the app into `dist`.
- `calltest.ps1` plays a real call between two copies of the game on this PC. `-Test shop`, `social`, `features`, `look`, `rec` and `rescue` try the other parts.
- `gradlew :launcher:test :relay:test` checks installing, importing, exporting, starting the game and the server.
- The game tests run Fabric's development copy on one PC with made-up player names. They are not part of the app and only join each other's test world.
