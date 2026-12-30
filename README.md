# TerraliX

A land claiming, protection, teleport and administration plugin for Survival servers.

**English** · [Português](README.pt-BR.md)

Version 1.8.0, for Spigot and Paper from 1.8 to 26.3. Besides protected claims, it has homes, warps, rentals, a real estate market, rules for each claim, a web map, and a chat and a vault for each claim.

> **The plugin starts in Portuguese.** To play in English, set `idioma: en` in `config.yml`, as shown in [Switch to English](#switch-to-english). The commands on this page are the English ones.

- [docs/COMMANDS.md](docs/COMMANDS.md): commands, renting, real estate, permissions, signs, placeholders and how to change the menus.
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): how the plugin is built, decisions and where each class lives.

## Download

**[Download TerraliX-1.8.0.jar](https://github.com/Yutanni/TerraliX/raw/main/download/TerraliX-1.8.0.jar)**, ready to use, with nothing to build.

## Requirements

- A Spigot or Paper server, from 1.8 to 26.3. The same jar works on all of them.
- The Java your server already uses, starting at Java 8. Building needs Java 25.
- Internet access the first time an old server starts: see [Older versions](#older-versions).
- Optional: Vault with an economy plugin, PlaceholderAPI 2.12.3 or newer, CoreProtect, squaremap or BlueMap,
  Geyser with Floodgate

## Install

Copy the jar to the `plugins` folder and restart the server. Do not use `/reload`.

The plugin creates these in `plugins/TerraliX`:

| File | What is in it |
|---|---|
| `config.yml` | What each part of the plugin does, limits, deadlines and prices. Every module can be turned off. |
| `messages.yml` | All the text players see |
| `menus.yml` | Titles, icons, text and positions of the menus |
| `terralix.db` | The database |
| `backups/` | Copies of the database |

## Older versions

The plugin uses what the server version has. This is what changes:

| Server | Difference |
|---|---|
| The server's SQLite is older than 3.35 | The plugin downloads a newer one (14 MB) from Maven Central into `plugins/TerraliX/bibliotecas`, only once, and verifies the file. Without internet access it does not start, and the console says which file to download and where to put it. |
| Before 1.20.2 | Claim borders show up as blocks that only you see, without the glow through walls. |
| 1.12 to 1.16 | A player's head has no face the first time a menu is opened. |
| Before 1.16 | Text uses the closest of the game's 16 colors. |
| Before 1.14.2 | Books, such as the sale contract, are shown in the chat. |
| Before 1.13 | An item in `menus.yml` that does not exist in that version is replaced by a similar one, and the names of game items are in English. |

When you move a server from 1.12 or earlier to 1.13 or newer, the claims stay. Only the blocks logged before the move
cannot be rolled back, because the game changed their names.

## Switch to English

1. Start the server once with the plugin, so that it creates `config.yml`.
2. In `plugins/TerraliX/config.yml`, change `idioma: pt` to `idioma: en`.
3. Restart the server.

Messages, menus, the comments in `config.yml`, console notices and command names switch to English: `/terreno criar`
becomes `/claim create`. Any text you changed yourself stays as it is.

The option names in the files, the permissions and the placeholders stay in Portuguese, so the same configuration works
in both languages. The Portuguese commands also keep working.

## Create a claim

1. Use `/protect` to get the Protection Shovel. Any golden shovel works too.
2. Right-click one corner. It turns into a glowing diamond block.
3. Right-click the opposite corner. The claim is created right away.

Switching items halfway cancels the selection. To choose the name first, use `/claim create Name`.

## Invite friends

Inside the claim, use `/trust Name` to invite someone as a builder. They have to accept. For another role, use
`/claim member add Name member`. To remove someone, use `/untrust Name`.

`/claim who` shows everyone who has access, by role. Hover over a role to see what it can do.

## Choose what can happen

Use `/claim rules` and click what you want to change: PvP, monsters, animals, explosions, fire, creatures, plants,
leaves, ice, hunger, fall damage, visitors' ender pearls and the web map. From the City level up, `/claim fly` lets
people who belong to the claim fly in it.

## Get more blocks

Each player has a balance of blocks to spread over their claims. `/claim balance` shows where the blocks came from and
how many are left. They come from playing, from the shop (`/claim buy blocks`) or from the staff
(`/claim admin balance Name 1000`). The numbers are in the `saldo` section of `config.yml`. To remove this limit, use
`modulos.saldo: false`.

## Show claims on a web map

Install [squaremap](https://modrinth.com/plugin/squaremap) or [BlueMap](https://modrinth.com/plugin/bluemap) and
restart. Claims show up in their own color, and the ones for sale go on a separate layer, with the price. The `mapa`
section of `config.yml` chooses what is shown, and each owner can hide their claim with `/claim rules map no`.
Dynmap does not work on Minecraft 26.3.

## Talk and save money together

`/claim chat` sends what you type only to people in the claim, until you use the command again. For a single message,
use `/claim chat Hi, everyone`.

`/claim vault` shows the money the members saved together. Everyone can deposit with `/claim vault deposit 500`, and
only the owner and the claim's administrators can withdraw. To change which role can withdraw, use `economia.cofre` in
`config.yml`.

## Bring claims from GriefPrevention

1. With the server running and the `plugins/GriefPreventionData` folder in place, use
   `/claim admin import griefprevention`. It shows what comes over and what is left out, without changing anything.
2. Click Import. The plugin makes a backup and brings the claims, each person's permissions and the blocks.
3. Stop the server, take GriefPrevention out of the `plugins` folder and start it again.

You can run it more than once: what already came over is not brought again. If GriefPrevention keeps its data in MySQL,
the import does not work.

## Mobile and console players

With [Geyser](https://geysermc.org) and Floodgate installed, Bedrock players can use TerraliX with no extra setup. The
plugin writes the commands out in chat and replaces the special clicks in the menus with questions.

## Split off part of a claim

1. Inside the claim, use `/claim sub create Shop` and click two corners with the shovel.
2. Go into the subclaim and use `/claim sub restricted yes`. Only you and the administrators keep access.
3. Let in whoever will use it with `/claim sub allow Name`.

To make floors, limit the height of the first one with `/claim sub height bottom 70` before creating the one above.

## Rent out part of a claim

1. Create a subclaim and empty any chests in it.
2. If you like, choose what the tenant can do with `/claim rent permission animals no`, and write rules with
   `/claim rent rules No loud noise`.
3. Use `/claim rent offer 500 weekly` to offer it to everyone, or `/claim rent propose Name 500 weekly` for one person
   only. After the period you can add how many charges the contract has and the deposit:
   `/claim rent offer 500 weekly 4 1000`.

The plugin charges the rent by itself on every due date. While there is a contract, neither the owner nor the claim's
administrators can build, break or open chests there. [docs/COMMANDS.md](docs/COMMANDS.md#renting) explains the
whole contract.

## Sell a claim

1. Inside the claim, use `/claim market sell 5000`. It goes up for sale right away.
2. Complete the listing with `/claim market title`, `/claim market description` and `/claim market category`, and mark
   the best view with `/claim market viewpoint`.
3. To sell to the highest bidder, use `/claim market auction create 1000 1d`. To be paid in installments, use
   `/claim market financing 30 4 7`: 30% down and 4 installments, one every 7 days.

The buyer gets the claim and the buildings. The former owner and the members lose access, so take your things out of the
chests first. [docs/COMMANDS.md](docs/COMMANDS.md#real-estate) explains offers, auctions and installments. To turn it all
off, use `modulos.imobiliaria: false` in `config.yml`.

## Use the menus

`/claim` opens the main menu. From there you can reach claims, members, permissions, homes, teleports, visits, rentals,
real estate, mail and settings. The administration menu only shows up for people who have the permission.

## Update

Replace the jar and restart. If `config.yml`, `messages.yml` or `menus.yml` come from an older version, the plugin
updates them, keeps what you changed and saves the previous file next to the new one, with `-antigo-` in its name.

## Restore a backup

1. Stop the server.
2. Move `terralix.db`, `terralix.db-wal` and `terralix.db-shm` to another folder. The last two may not exist.
3. Copy the file you chose from `backups/` to `terralix.db`.
4. Start the server.

## Build

On Windows, use `gradlew.bat` instead of `./gradlew`.

```
./gradlew build       # builds, tests and creates build/libs/TerraliX-1.8.0.jar
./gradlew runServer   # downloads Paper 26.3 and starts it with the plugin, in the run/ folder
```

`build` downloads the Spigot API and the Paper API. The first time, `runServer` stops and asks you to accept the EULA in `run/eula.txt`.

## License

Copyright (C) 2026 Yutanni

TerraliX is free software, distributed under the [GNU General Public License v3.0](LICENSE). You can use, change and
share it. If you distribute a copy, changed or not, keep the same license and make the source code available.

The jar includes [Adventure](https://github.com/PaperMC/adventure), by KyoriPowered, under the MIT license. Its text is in
`META-INF/licenses/adventure.txt`.
