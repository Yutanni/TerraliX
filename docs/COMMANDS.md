# Commands, permissions, menus and placeholders

This is the English version of [COMANDOS.md](COMANDOS.md).

## Playing in English

1. In `plugins/TerraliX/config.yml`, set `idioma: en`.
2. Restart the server. `/claim admin reload` is not enough, because the command names change too.

Messages, menus, the comments in `config.yml` and the console switch to English. Any text you changed yourself stays as
you wrote it, and the previous files are kept next to the new ones.

These stay in Portuguese, so one configuration works in both languages: the option names in the `.yml` files (each one
has a comment in English), the permission nodes and the placeholders. The Portuguese commands, such as `/terreno`, also
keep working, so signs, portals and command blocks do not break.

`/claim` alone opens the main menu. Everything in the menus also has a command. `<required>` must be written,
`[optional]` can be left out, and `a|b` is a choice. A permission unlocks the command. What it can do in each claim
depends on the player's role there.

## Commands

### Claims

| Command | What it does | Permission |
|---|---|---|
| `/claim` | Opens the main menu | `terralix.comando.terreno` |
| `/claim help` | Shows this list | `terralix.comando.terreno` |
| `/protect` | Gives you the Protection Shovel | `terralix.terreno.criar` |
| `/claim create [name]` | Sets the name of your next claim | `terralix.terreno.criar` |
| `/claim cancel` | Cancels the selection | `terralix.terreno.criar` |
| `/claim delete` | Deletes the claim you are in | `terralix.terreno.deletar` |
| `/claim info` | Shows details of the claim you are in | `terralix.terreno.info` |
| `/claim list` | Lists your claims | `terralix.terreno.listar` |
| `/claim balance` | Shows your blocks: where they came from and how many are left | `terralix.terreno.listar` |
| `/claim tutorial` | Shows the first steps for a claim | `terralix.terreno.criar` |
| `/claim name <name>` | Renames the claim | `terralix.terreno.editar` |
| `/claim description [text]` | Changes the description; with no text, removes it | `terralix.terreno.editar` |
| `/claim expand <blocks> [direction]` | Grows the claim the way you are facing, or in the direction you choose | `terralix.terreno.tamanho` |
| `/claim shrink <blocks> [direction]` | Shrinks the claim | `terralix.terreno.tamanho` |
| `/claim upgrade` | Raises the claim level | `terralix.terreno.evoluir` |
| `/claim transfer <player>` | Gives the claim to another player | `terralix.terreno.transferir` |
| `/claim abandon` | Leaves the claim and frees the land | `terralix.terreno.abandonar` |
| `/claim rules [rule] [yes\|no\|default]` | Chooses what can happen in the claim, such as PvP and monsters | `terralix.terreno.regras` |
| `/claim fly` | Turns flying in your claims on or off | `terralix.terreno.voar` |
| `/claim who` | Shows who has access where you are standing | `terralix.terreno.membro` |

### Members, permissions and subclaims

| Command | What it does | Permission |
|---|---|---|
| `/claim chat [message]` | Talks only to people in the claim; with no text, turns it on or off | `terralix.terreno.chat` |
| `/trust <player>` | Invites a player as a builder | `terralix.terreno.membro` |
| `/untrust <player>` | Removes a player from the claim | `terralix.terreno.membro` |
| `/claim member list` | Shows who belongs to the claim | `terralix.terreno.membro` |
| `/claim member add <player> [role]` | Invites a player | `terralix.terreno.membro` |
| `/claim member remove <player>` | Removes a player from the claim | `terralix.terreno.membro` |
| `/claim member promote <player>` | Raises a member's role | `terralix.terreno.membro` |
| `/claim member demote <player>` | Lowers a member's role | `terralix.terreno.membro` |
| `/claim member role <player> <role>` | Sets a member's role | `terralix.terreno.membro` |
| `/claim member cancel <player>` | Cancels an unanswered invite | `terralix.terreno.membro` |
| `/claim member invites` | Shows the claim's latest invites | `terralix.terreno.membro` |
| `/claim invites` | Shows the invites you received | `terralix.terreno.convite` |
| `/claim leave` | Leaves the claim you are in | `terralix.terreno.convite` |
| `/claim permission` | Shows what each person can do in the claim | `terralix.terreno.permissao` |
| `/claim permission role <role> <permission> <allow\|deny\|default>` | Changes what a role can do | `terralix.terreno.permissao` |
| `/claim permission player <player> <permission> <allow\|deny\|default>` | Changes what a player can do | `terralix.terreno.permissao` |
| `/claim sub create <name>` | Creates a subclaim with two clicks of the tool | `terralix.terreno.subterreno` |
| `/claim sub list` | Lists the claim's subclaims | `terralix.terreno.subterreno` |
| `/claim sub info` | Shows details of the subclaim you are in | `terralix.terreno.subterreno` |
| `/claim sub name <name>` | Renames the subclaim | `terralix.terreno.subterreno` |
| `/claim sub height <from> <to>` | Changes the height of the subclaim | `terralix.terreno.subterreno` |
| `/claim sub restricted <yes\|no>` | Limits the subclaim to people you allow | `terralix.terreno.subterreno` |
| `/claim sub allow <player>` | Lets a player do everything in the subclaim | `terralix.terreno.permissao` |
| `/claim sub disallow <player>` | Removes a player's own permissions in the subclaim | `terralix.terreno.permissao` |
| `/claim sub permission` | Shows and changes the permissions of the subclaim only | `terralix.terreno.permissao` |
| `/claim sub delete` | Deletes the subclaim | `terralix.terreno.subterreno` |

### Visiting

| Command | What it does | Permission |
|---|---|---|
| `/claim visit <claim>` | Goes to a claim | `terralix.social.visitar` |
| `/claim directory` | Finds claims to visit | `terralix.social.visitar` |
| `/claim favorites` | Lists your favorite claims | `terralix.social.visitar` |
| `/claim favorite add\|remove <claim>` | Changes your list of favorites | `terralix.social.visitar` |
| `/claim rate <1 to 5> [comment]` | Rates the claim you are in | `terralix.social.visitar` |
| `/claim ratings` | Shows the claim's ratings | `terralix.social.visitar` |
| `/claim access <private\|public\|request\|invite>` | Chooses who can visit the claim | `terralix.terreno.visitacao` |
| `/claim category <category>` | Says what the claim is about | `terralix.terreno.visitacao` |
| `/claim welcome [text]` | Changes what visitors read when they come in; with no text, removes it | `terralix.terreno.visitacao` |
| `/claim entrance [remove]` | Makes visitors arrive where you are standing | `terralix.terreno.visitacao` |
| `/claim block\|unblock <player>` | Keeps someone out or lets them in again | `terralix.terreno.visitacao` |
| `/claim guest add\|remove <player>` | Lets someone visit a closed claim | `terralix.terreno.visitacao` |
| `/claim visitors` | Shows the visitor book | `terralix.terreno.visitacao` |

### Portals, ads, map and logs

| Command | What it does | Permission |
|---|---|---|
| `/claim map` | Shows the borders of nearby claims | `terralix.terreno.mapa` |
| `/claim logs [filters]` | Shows who changed things in the claim | `terralix.terreno.logs` |
| `/claim stats` | Shows the claim's numbers | `terralix.terreno.info` |
| `/claim explore` | Draws a map of the claims around you | `terralix.terreno.mapa` |
| `/claim color <color>` | Changes the color of the claim borders | `terralix.terreno.editar` |
| `/claim portal create <claim>` | Creates a portal to another claim where you are standing | `terralix.social.portal` |
| `/claim portal list` | Lists the claim's portals | `terralix.social.portal` |
| `/claim portal remove` | Removes the portal you are standing in | `terralix.social.portal` |
| `/claim advertise` | Advertises the claim to the whole server | `terralix.social.anunciar` |

### Economy and rent

| Command | What it does | Permission |
|---|---|---|
| `/claim vault` | Shows the money the members keep together | `terralix.terreno.cofre` |
| `/claim vault deposit <amount>` | Puts money in the claim vault | `terralix.terreno.cofre` |
| `/claim vault withdraw <amount>` | Takes money from the claim vault | `terralix.terreno.cofre` |
| `/claim shop` | Shows what you can buy | `terralix.economia.loja` |
| `/claim buy <item>` | Raises one of the claim's limits, or how many claims you can have | `terralix.economia.loja` |
| `/claim rent` | Shows what you rent | `terralix.economia.aluguel` |
| `/claim rent list` | Lists subclaims for rent | `terralix.economia.aluguel` |
| `/claim rent take` | Rents the subclaim you are in | `terralix.economia.aluguel` |
| `/claim rent accept\|decline` | Answers an offer an owner made to you | `terralix.economia.aluguel` |
| `/claim rent contract` | Shows the contract of this place, or the terms to rent it | `terralix.economia.aluguel` |
| `/claim rent pay` | Pays an overdue charge or the next one in advance | `terralix.economia.aluguel` |
| `/claim rent auto <yes\|no>` | Chooses whether the contract renews by itself at the end | `terralix.economia.aluguel` |
| `/claim rent cancel` | Ends a contract early | `terralix.economia.aluguel` |
| `/claim rent allow <player> [time]` | Shares the place you rent with someone, for good or for a time such as 2h | `terralix.economia.aluguel` |
| `/claim rent disallow <player>` | Takes away someone's access to the place you rent | `terralix.economia.aluguel` |
| `/claim rent return` | Says you already took your things, before the deadline | `terralix.economia.aluguel` |
| `/claim rent collect` | Gives you what is in your storage | `terralix.economia.aluguel` |
| `/claim rent offer <price> <period> [charges] [deposit]` | Puts the subclaim up for rent, charged daily, weekly, biweekly, monthly or every 12h, for example | `terralix.economia.aluguel` |
| `/claim rent propose <player> <price> <period> [charges] [deposit]` | Offers a rental to one player only | `terralix.economia.aluguel` |
| `/claim rent permission <action\|everything> <yes\|no>` | Chooses what the tenant can do | `terralix.economia.aluguel` |
| `/claim rent share <yes\|no>` | Chooses whether the tenant can allow other people | `terralix.economia.aluguel` |
| `/claim rent rules <text\|clear>` | Writes the rules shown before someone rents | `terralix.economia.aluguel` |
| `/claim rent unlist` | Takes the subclaim off the rental list | `terralix.economia.aluguel` |
| `/claim rent payments` | Shows the latest payments | `terralix.economia.aluguel` |

### Real estate commands

| Command | What it does | Permission |
|---|---|---|
| `/claim market` | Sums up the market and what you have in it | `terralix.imobiliaria.usar` |
| `/claim market list` | Lists the claims for sale | `terralix.imobiliaria.usar` |
| `/claim market search <filters>` | Searches by price, size, category and other filters | `terralix.imobiliaria.usar` |
| `/claim market view <number>` | Shows a listing | `terralix.imobiliaria.usar` |
| `/claim market visit <number> [viewpoint]` | Takes you to see the claim for a while | `terralix.imobiliaria.usar` |
| `/claim market back` | Ends the guided visit | `terralix.imobiliaria.usar` |
| `/claim market buy <number> [financed]` | Buys a claim, in full or in installments | `terralix.imobiliaria.usar` |
| `/claim market favorite <number>` | Saves a listing to your favorites or removes it | `terralix.imobiliaria.usar` |
| `/claim market favorites` | Lists your favorite listings | `terralix.imobiliaria.usar` |
| `/claim market sell <price>` | Puts the claim you are in up for sale, or changes the price | `terralix.imobiliaria.usar` |
| `/claim market title\|description <text>` | Changes what the listing says; clear removes it | `terralix.imobiliaria.usar` |
| `/claim market category <category>` | Changes the category of the listing | `terralix.imobiliaria.usar` |
| `/claim market negotiable <yes\|no>` | Accepts offers of a different amount, or not | `terralix.imobiliaria.usar` |
| `/claim market financing <down payment %> <installments> <days> [interest %]` | Also sells in installments; with no, only in full | `terralix.imobiliaria.usar` |
| `/claim market viewpoint [clear]` | Marks where visitors see the claim from | `terralix.imobiliaria.usar` |
| `/claim market feature` | Pays for the listing to show up before the others | `terralix.imobiliaria.usar` |
| `/claim market unlist` | Takes the claim off the market | `terralix.imobiliaria.usar` |
| `/claim market listings` | Lists your listings | `terralix.imobiliaria.usar` |
| `/claim market lease <price> <period> [charges] [deposit]` | Puts the whole claim up for rent | `terralix.imobiliaria.usar` |
| `/claim market offer <number> <amount>` | Offers a different amount for a claim | `terralix.imobiliaria.usar` |
| `/claim market offers` | Shows open offers | `terralix.imobiliaria.usar` |
| `/claim market accept\|decline <offer>` | Answers an offer or gives up on it | `terralix.imobiliaria.usar` |
| `/claim market counter <offer> <amount>` | Answers with a different amount | `terralix.imobiliaria.usar` |
| `/claim market auctions` | Lists the auctions | `terralix.imobiliaria.usar` |
| `/claim market auction create <bid> <duration> [increment] [minimum]` | Auctions the claim you are in | `terralix.imobiliaria.usar` |
| `/claim market auction cancel` | Cancels an auction that has no bids yet | `terralix.imobiliaria.usar` |
| `/claim market bid <number> <amount> [maximum]` | Places a bid, which the plugin raises by itself up to your maximum | `terralix.imobiliaria.usar` |
| `/claim market bids <number>` | Shows the latest bids | `terralix.imobiliaria.usar` |
| `/claim market installments` | Shows installments to pay and to receive | `terralix.imobiliaria.usar` |
| `/claim market pay\|payoff <number>` | Pays one installment early, or all of them | `terralix.imobiliaria.usar` |
| `/claim market history` | Lists what you bought and sold | `terralix.imobiliaria.usar` |
| `/claim market contract <sale> [book]` | Opens the contract of a sale or gives you a copy | `terralix.imobiliaria.usar` |
| `/claim market estimate [number]` | Estimates how much the claim is worth | `terralix.imobiliaria.usar` |
| `/claim market pastsales [number]` | Shows how much the claim has sold for before | `terralix.imobiliaria.usar` |
| `/claim market trends` | Shows how much was sold in the last 30 days | `terralix.imobiliaria.usar` |
| `/claim market taxes [pay]` | Shows or pays the tax on your claims | `terralix.imobiliaria.usar` |
| `/claim market server <yes\|no>` | Sells one of your claims on behalf of the server | `terralix.admin.imobiliaria` |
| `/claim market remove <number>` | Removes any listing, even an auction | `terralix.admin.imobiliaria` |

### Teleporting

| Command | What it does | Permission |
|---|---|---|
| `/tpa <player>` | Asks to go to a player | `terralix.teleporte.tpa` |
| `/tpahere <player>` | Asks a player to come to you | `terralix.teleporte.tpahere` |
| `/tpaccept [player]` | Accepts a teleport request | `terralix.teleporte.tpa` |
| `/tpdeny [player]` | Declines a teleport request | `terralix.teleporte.tpa` |
| `/tpcancel` | Gives up on a request or a teleport | `terralix.teleporte.tpa` |
| `/tpblock <player>` | Blocks or unblocks a player | `terralix.teleporte.tpa` |
| `/tptoggle` | Turns teleport requests on or off | `terralix.teleporte.tpa` |
| `/back` | Goes back to where you were or died | `terralix.teleporte.back` |

### Homes and warps

| Command | What it does | Permission |
|---|---|---|
| `/sethome [name]` | Creates a home here | `terralix.homes.usar` |
| `/home [name] \| /home <player> <name>` | Goes to your home or a friend's | `terralix.homes.usar` |
| `/homes` | Lists your homes | `terralix.homes.usar` |
| `/delhome <name>` | Deletes a home | `terralix.homes.usar` |
| `/renamehome <old name> <new name>` | Renames a home | `terralix.homes.usar` |
| `/homes main <name>` | Chooses your main home | `terralix.homes.usar` |
| `/homes description <name> [text]` | Changes the description of a home | `terralix.homes.usar` |
| `/homes share\|unshare <name> <player>` | Lets a friend use one of your homes | `terralix.homes.usar` |
| `/homes friends` | Lists the homes shared with you | `terralix.homes.usar` |
| `/homes history` | Shows who used your homes | `terralix.homes.usar` |
| `/warp [name]` | Lists the warps or goes to one | `terralix.warps.usar` |

### Mail, reputation and preferences

| Command | What it does | Permission |
|---|---|---|
| `/claim reputation [player]` | Shows someone's reputation | `terralix.social.perfil` |
| `/claim achievements [player]` | Shows someone's achievements | `terralix.social.perfil` |
| `/claim preferences` | Turns notices on and off | `terralix.social.perfil` |
| `/mail` | Shows your messages | `terralix.social.correio` |
| `/mail send <player> <text>` | Sends a message, even to someone who is offline | `terralix.social.correio` |
| `/mail clear` | Deletes all your messages | `terralix.social.correio` |

### Administration

| Command | What it does | Permission |
|---|---|---|
| `/claim admin bypass` | Turns access to every claim on or off | `terralix.admin.bypass` |
| `/claim admin list [page]` | Lists every claim | `terralix.admin.terrenos` |
| `/claim admin inspect <player>` | Shows a player's claims | `terralix.admin.terrenos` |
| `/claim admin go <id>` | Takes you to a claim | `terralix.admin.terrenos` |
| `/claim admin permissions <player>` | Shows what a player can do where you are standing | `terralix.admin.terrenos` |
| `/claim admin overlaps` | Looks for overlapping claims | `terralix.admin.terrenos` |
| `/claim admin stats` | Shows the server's numbers | `terralix.admin.terrenos` |
| `/claim admin history [page]` | Shows what was done in the claims | `terralix.admin.terrenos` |
| `/claim admin delete <id>` | Takes a claim from its owner; it can be restored | `terralix.admin.deletar` |
| `/claim admin transfer <id> <player>` | Gives a claim to another player | `terralix.admin.editar` |
| `/claim admin expand <id> <amount>` | Grows a claim on every side | `terralix.admin.editar` |
| `/claim admin forceenter <player> <id>` | Takes a player into a claim | `terralix.admin.editar` |
| `/claim admin worlds` | Lists the worlds of the claims and links them again | `terralix.admin.editar` |
| `/claim admin inactive` | Lists inactive claims | `terralix.admin.inatividade` |
| `/claim admin review release\|keep <id>` | Releases or keeps an inactive claim | `terralix.admin.inatividade` |
| `/claim admin rollback <filters>` | Shows what would be undone, with the filters of /claim logs | `terralix.admin.rollback` |
| `/claim admin rollback confirm\|cancel\|undo` | Undoes, gives up on or redoes the last rollback | `terralix.admin.rollback` |
| `/claim admin balance <player> [blocks]` | Shows a player's block balance, or gives and takes blocks | `terralix.admin.editar` |
| `/claim admin deliveries <player>` | Checks a delivery that was interrupted when the server crashed | `terralix.admin.editar` |
| `/claim admin deliveries arrived\|confirm items\|money` | Closes what arrived, or has it delivered again | `terralix.admin.editar` |
| `/claim admin import griefprevention` | Brings in the claims from GriefPrevention, after showing what will change | `terralix.admin.importar` |
| `/claim admin reputation <player> <points> [reason]` | Gives or takes reputation | `terralix.admin.reputacao` |
| `/warpadmin` | Creates and changes warps | `terralix.admin.warp` |
| `/claim admin status` | Shows the plugin status | `terralix.admin.status` |
| `/claim admin reload` | Reloads config.yml and messages.yml | `terralix.admin.reload` |
| `/claim admin backup` | Creates a database backup | `terralix.admin.backup` |
| `/claim admin abandoned` | Lists abandoned claims | `terralix.admin.restaurar` |
| `/claim admin restore <id>` | Gives an abandoned claim back to its owner | `terralix.admin.restaurar` |

Good to know:

- `/claims` is a shortcut for `/claim`, and `/claim subclaim` is the same as `/claim sub`.
- **Invites, transfers and visit requests:** the message you get has buttons. Their commands are
  `/claim invite accept|decline <number>`, `/claim handover accept|decline` and
  `/claim visitrequest accept|decline <player> <claim number>`.
- **Entry notice:** people who walk into someone else's claim see its name and its owner's in the middle of the screen,
  with a sound. Each player can turn theirs off in `/claim preferences`. The server changes the notice in
  `visitas.aviso-de-entrada`, in `config.yml`.
- **Claim rules:** pvp, monsters, animals, explosions, fire, creatures, plants, leaves, ice, hunger, falling, pearls and
  map. `yes` lets it happen, `no` prevents it, and `default` follows what the server chose in `regras`, in `config.yml`.
  Nobody can change the ones listed in `regras.travadas`.
- **Claim chat:** goes to the claim you are in or, away from it, to the one you last talked in.
- **Vault:** what is in it goes back to the owner when the claim is sold, transferred, abandoned or deleted.
- **Block balance:** `/claim admin balance Name 1000` gives blocks, and a negative number takes them.
- **Claim permissions:** build, break, chests, furnaces, animals, doors, redstone, vehicles, harvest, mechanisms or
  everything. The value is allow, deny or default.
- **`/claim logs` filters:** `player:name`, `action:type`, `time:2h`, `radius:10` and `page:2`. The types are break,
  place, change, chest, kill, intrusion and management.
- **`/claim admin rollback`:** always needs a `time:`. Without a `radius:`, it covers the claim you are in. It shows a
  preview that only the administrator sees, and nothing changes until `confirm`. Blocks changed later and chests with
  items stay as they are.
- **`/warpadmin`:** create, delete, move, icon, description, permission, cost and cooldown.
- **Recreated world:** `/claim admin worlds` shows the claims with no world, and `/claim admin worlds link` links them to
  another one.

## Renting

What you rent is a subclaim. The numbers below are the original ones and can be changed in the `aluguel` section of
`config.yml`.

- **Offer:** `/claim rent offer <price> <period> [charges] [deposit]`. The period is `daily`, `weekly`, `biweekly`,
  `monthly` or an interval such as `12h` or `10d`, from 1 hour to 90 days. For charges, use a number or `forever`, which
  has no end date and is what counts when you write nothing. The deposit can be up to 3 times the rent.
- **Propose:** `/claim rent propose` does the same for one player only, who has 48 hours to answer.
- **Terms:** permissions, rules and whether the tenant can share the place apply to the next contracts. In a contract
  that is already running, the owner can only give more permissions.
- **Chests:** they must be empty when the place is rented. During the contract, the owner and the claim's administrators
  can only open doors and use buttons there.
- **Charges:** automatic on every due date, with a warning 24 hours before, even if the tenant is offline. The tenant can
  have up to 3 charges paid.
- **Share:** `/claim rent allow Name 2h` gives access for a time. With no time, it lasts until the contract ends.
- **Leave:** a tenant who leaves early does not get the rent back, and an owner who ends the contract returns the days
  that are left.

| Situation | What happens |
|---|---|
| Payment pending | There was not enough money on the due date. Everything keeps working, and the plugin tries to charge again every hour. |
| In default | After 24 hours. There is a 10% late fee, and the tenant cannot build or break until they pay. |
| Ended for lack of payment | After 3 days, or after one interval between charges if that is shorter. The deposit pays for the days used and the late fee, and the rest is returned. |
| Taking the items out | The 3 days after the end. The tenant can open chests, furnaces and doors and take animals and vehicles. `/claim rent return` ends it sooner. |
| Storage | What was left in the chests waits for the former tenant, with no deadline, in `/claim rent collect`. |

Time when the server is off or has no economy plugin does not count as overdue.

## Real estate

The real estate market sells the whole claim, with what is in it. The numbers below are the original ones and can be
changed in the `imobiliaria` section of `config.yml`. With `modulos.imobiliaria: false`, all of this goes away and the
rest stays the same. The number of a listing is the number of the claim.

- **Sell:** `/claim market sell <price>` inside the claim. Each player can have up to 5 listings, with up to 5
  viewpoints each. A claim with tenants cannot be sold. The buyer gets the claim and the buildings; the owner and the
  members lose access.
- **Search:** `/claim market search price:..5000 size:100.. category:rural`. There are also `text`, `owner`, `world`,
  `near` (distance in blocks), `type` (sale or auction), `financed:yes`, `order` and `page`.
- **Visit:** a guided visit lasts 2 minutes. The visitor walks around and opens doors but cannot touch anything else, and
  goes back to where they were at the end, on leaving the claim or with `/claim market back`.
- **Offers:** they last 48 hours. The owner accepts, declines or answers with another amount, and so does the buyer. The
  money only moves when both agree.
- **Auctions:** they last from 1 hour to 7 days. Each person can set their maximum, and the plugin outbids the others
  only as far as it needs to. The maximum is held and comes back if someone goes over it. A bid in the last minute
  extends the auction. With a reserve price, the claim is only sold if the bids reach it.
- **Installments:** the buyer gets the claim at the down payment, and the installments are charged by themselves. While
  they owe, they cannot sell it, rent it out or change its size. When a payment is 72 hours overdue, the claim goes back
  to the seller, who keeps what was already paid, and the items in the chests go to the buyer's storage. Time when the
  server is off does not count.
- **Contracts:** `/claim market contract <sale>` opens the contract, and adding `book` gives you a signed copy.
- **Estimate:** uses the size, the distance to spawn, the level and nearby sales. It is only a suggestion.
- **Taxes:** the one on sales and the one on claims both start turned off. A debt only keeps you from listing.
- **Server claims:** an administrator creates the claim, lists it and uses `/claim market server yes`. The price leaves
  circulation, and the listing shows "Server" instead of the name.
- **Renting out the whole claim:** `/claim market lease 500 weekly` creates a subclaim that covers everything and puts it
  up for rent, under the rules of the section above.

## Signs

Write this on the first line of the front of a sign:

| First line | What it becomes |
|---|---|
| `[claim]` | Shows the name, owner and visitors of the claim. A click shows its information. |
| `[visit]` | Takes players to the claim written on the second line. |
| `[rent]` | Shows the price and period of the subclaim. A click rents it. |

The Portuguese ones, `[terreno]`, `[visitar]` and `[aluguel]`, also work.

## Permissions

To give a group more homes, use `terralix.homes.limite.<number>`, such as `terralix.homes.limite.10`. The higher of this
number and the one in `config.yml` counts.

| Permission | What it unlocks | Default |
|---|---|---|
| `terralix.comando.terreno` | Use /claim. | everyone |
| `terralix.terreno.criar` | Select areas and create claims. | everyone |
| `terralix.terreno.deletar` | Delete own claims. | everyone |
| `terralix.terreno.editar` | Change the name and description of own claims. | everyone |
| `terralix.terreno.info` | Use /claim info. | everyone |
| `terralix.terreno.listar` | Use /claim list. | everyone |
| `terralix.terreno.mapa` | Use /claim map. | everyone |
| `terralix.terreno.tamanho` | Use /claim expand and /claim shrink. | everyone |
| `terralix.terreno.evoluir` | Raise the level of own claims. | everyone |
| `terralix.terreno.transferir` | Hand own claims over to another player. | everyone |
| `terralix.terreno.abandonar` | Abandon own claims. | everyone |
| `terralix.terreno.membro` | Use /claim member, /trust and /untrust. | everyone |
| `terralix.terreno.convite` | See and answer invites, and leave claims. | everyone |
| `terralix.terreno.permissao` | Change the permissions of roles and players in claims they administer. | everyone |
| `terralix.terreno.subterreno` | Use /claim sub. | everyone |
| `terralix.terreno.regras` | Use /claim rules in claims they administer. | everyone |
| `terralix.terreno.voar` | Fly in claims they belong to, if the claim level allows it. | everyone |
| `terralix.terreno.voar.livre` | Fly in claims they belong to, at any level. | op |
| `terralix.terreno.chat` | Talk only to the people of a claim. | everyone |
| `terralix.terreno.cofre` | Use /claim vault in claims they belong to. | everyone |
| `terralix.terreno.logs` | Use /claim logs in claims they moderate. | everyone |
| `terralix.terreno.visitacao` | Choose who visits the claims they administer. | everyone |
| `terralix.economia.loja` | Use /claim shop and /claim buy. | everyone |
| `terralix.economia.aluguel` | Use /claim rent. | everyone |
| `terralix.imobiliaria.usar` | Use /claim market. | everyone |
| `terralix.social.visitar` | Visit, favorite and rate claims. | everyone |
| `terralix.social.perfil` | See reputation, achievements and preferences. | everyone |
| `terralix.social.correio` | Use /mail. | everyone |
| `terralix.social.portal` | Create portals in claims they administer. | everyone |
| `terralix.social.placa` | Create the signs of the plugin. | everyone |
| `terralix.social.anunciar` | Advertise own claims. | everyone |
| `terralix.teleporte.tpa` | Use /tpa, /tpaccept, /tpdeny, /tpcancel, /tpblock and /tptoggle. | everyone |
| `terralix.teleporte.tpahere` | Use /tpahere. | everyone |
| `terralix.teleporte.back` | Use /back. | everyone |
| `terralix.teleporte.imediato` | Teleport without waiting and without a cooldown. | op |
| `terralix.homes.usar` | Create and use homes. | everyone |
| `terralix.warps.usar` | Use /warp. | everyone |
| `terralix.admin.*` | All administrative permissions. | op |
| `terralix.admin.status` | Use /claim admin status. | op |
| `terralix.admin.reload` | Use /claim admin reload. | op |
| `terralix.admin.backup` | Use /claim admin backup. | op |
| `terralix.admin.bypass` | Turn on access to every claim. Its use is logged. | op |
| `terralix.admin.restaurar` | See and restore abandoned claims. | op |
| `terralix.admin.warp` | Create, change and delete warps. | op |
| `terralix.admin.terrenos` | See every claim and the administrative history. | op |
| `terralix.admin.editar` | Transfer, expand and force entry into any claim. | op |
| `terralix.admin.deletar` | Take a claim away from its owner. | op |
| `terralix.admin.inatividade` | Release or keep inactive claims. | op |
| `terralix.admin.rollback` | Undo block changes. | op |
| `terralix.admin.reputacao` | Give and take reputation. | op |
| `terralix.admin.importar` | Bring claims over from GriefPrevention. | op |
| `terralix.admin.imobiliaria` | Remove listings, cancel auctions and sell on behalf of the server. | op |

## Placeholders

With PlaceholderAPI installed. There is no expansion to download.

| Placeholder | Shows |
|---|---|
| `%terralix_terrenos%` | How many claims the player has |
| `%terralix_terrenos_maximo%` | How many they can have |
| `%terralix_blocos%` | The total area of their claims |
| `%terralix_homes%` | How many homes they have |
| `%terralix_reputacao%` | Their reputation points |
| `%terralix_titulo%` | Their reputation title |
| `%terralix_terreno_atual%` | The name of the claim they are in |
| `%terralix_terreno_dono%` | The owner of that claim |
| `%terralix_terreno_nivel%` | The level of that claim |
| `%terralix_terreno_cargo%` | Their role in that claim |

## Customize the menus

`menus.yml` has a block for each menu, with `titulo` (title), `linhas` (rows), `lista` (list) and `itens` (items). In each
item you can change:

| Option | What it changes |
|---|---|
| `posicao` | The slot, counted from 1. `0` hides the item. |
| `icone` | Any item in the game, such as `DIAMOND`. |
| `nome` and `descricao` | The name and the description, in [MiniMessage](https://docs.papermc.io/adventure/minimessage/format/). |
| `brilho` | `true` makes the item glow. |

After saving, use `/claim admin reload`. If there is an error, the plugin says what it is and keeps using the previous
file.
