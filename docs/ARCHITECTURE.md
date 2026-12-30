# TerraliX: technical architecture

This is the English version of [ARQUITETURA.md](ARQUITETURA.md). It defines how TerraliX is built. The requirements come
from the project's specification. When something here changes, update both files along with the code.

The code, its comments, the option names and the permissions are in Portuguese, so they appear here as they are in the
files. The commands are the English ones.

## 1. Current state

The seven phases and the extras in the specification are done. After them came the real estate market (1.2.0) and, in
1.4.0, rules for each claim, the block balance, flying, the tutorial and the web map. Version 1.5.0 brought a chat and a
vault for each claim, the GriefPrevention import and support for people playing on phones or consoles, and 1.6.0 put the
whole plugin in English. 1.6.1 only strengthens what was already there: nothing the plugin holds is delivered twice, not
even when the server crashes halfway. 1.7.0 also runs on Spigot servers, with the same jar, and 1.8.0 on game versions since 1.8. The commands, permissions and placeholders are listed in [COMMANDS.md](COMMANDS.md).

The visuals were checked in a real client in 1.1.1, 1.5.0 and, on Spigot, 1.7.0. The server tests use simulated players, which confirm the
items, the text and the clicks but do not show how they look on screen.

## 2. Chosen versions

| Item | Choice | Reason |
|---|---|---|
| Spigot API | `26.3-R0.1` | It is the part that Paper has too. The whole plugin is written with it. |
| Paper API | `26.3.build.258-stable` | Only for what Paper does better. Stable version; 26.4.1 is still in alpha. |
| Java | code in 25, jar in 8 | JvmDowngrader 2.0.1 converts the finished jar, so the same file runs on Java 8 to 25. |
| Build | Gradle 9.9.4 with the Kotlin DSL | It is the format used in the Paper documentation, and it can start a test server with `runServer`. |
| SQLite | 3.35 or newer | Newer servers already have it. On older ones, `SqliteDriver` downloads the 3.49.1.0 driver and checks its SHA-256. |
| Commands | Brigadier 1.3.11, inside the jar | Servers only have it since 1.13. It keeps its original name: where the server has its own copy, that one is used. |
| Text | Adventure 5.2.0, inside the jar | Spigot does not have it. Its package is renamed, so that no other plugin finds it. |
| Tests | JUnit 6 and MockBukkit 4.134.1 | MockBukkit simulates the server on the same 26.3 version. |

**Compatibility:** Spigot and Paper, from 1.8 to 26.3, with a single jar. We do not use internal server classes (NMS), except for
the action bar on 1.8, which is not in the API. The code is compiled against 26.3, and the compiler does not warn when
something is missing from an old server. So, before using a new API, check which version added it and follow "Older
versions" in section 3.

**Folia:** out of scope. The plugin does not declare support, and Folia refuses plugins that do not.

**Dependencies:** none are required. Vault, PlaceholderAPI, CoreProtect, squaremap and BlueMap are optional. LuckPerms
works with no extra code, because the plugin checks permissions through the server API.

| Plugin | Tested with | Without it |
|---|---|---|
| Vault and an economy plugin | Vault 1.7.3 and a test economy | Anything with a price is refused, with a notice. Anything that costs 0 works. With `modulos.economia: false`, the shop goes away and the prices in `config.yml` become 0. |
| PlaceholderAPI | 2.12.3. Version 2.11.6 does not start on 26.3. | The placeholders do not exist. |
| CoreProtect | 25.0 | TerraliX's own log and rollback work the same way. |
| squaremap or BlueMap | squaremap 1.4.4 and BlueMap 5.31 | Claims do not show up on a web map. Nothing else changes. |

Dynmap was left out: its newest version, as of December 2026, is for Minecraft 1.21.4.

## 3. How the parts fit together

```mermaid
flowchart TD
    J[Player] --> C[commands and gui]
    J --> L[Server listeners]
    L --> P[protection]
    C --> S[Module services]
    P --> A[permissions: who can?]
    A --> I[claims: which claim is here?]
    S --> I
    S --> D[storage]
    D --> B[(SQLite)]
```

Rules that keep the modules independent:

1. Commands and menus hold no game rules. A click in a menu runs the matching command, so the checks live in one place.
2. Only `storage` and each module's repositories know SQL.
3. A module uses another one only through its public service, and declares that in `Module.dependencies()`.
4. Dependencies do not form cycles. `ModuleManager` refuses to assemble them if there is one.
5. When a module fails, the failure is logged to the console and does not bring down the others.

### What each package is responsible for

| Package | Responsibility | Depends on |
|---|---|---|
| `core` | Starting, stopping and ordering modules | nothing |
| `config` | Reading and validating the `.yml` files | nothing |
| `storage` | Connection, transactions, migrations and backups | nothing |
| `utils` | Scheduling, player names, durations | nothing |
| `players` | Each player's preferences and blocks | `storage` |
| `claims` | Selection, creation, limits, levels, subclaims, spatial index | `storage` |
| `permissions` | Roles, members, invites and access decisions | `claims` |
| `protection` | Stopping unauthorized actions on blocks and entities | `claims`, `permissions` |
| `teleport` | TPA, homes, warps, back, safe destination | `claims`, `permissions` |
| `economy` | Vault, purchases, rent and claim vaults | `claims` |
| `realestate` | Real estate: listings, sales, offers, auctions, installments and guided visits | `claims`, `economy`, `teleport` |
| `social` | Visits, favorites, ratings, reputation, achievements, mail, claim chat, portals and signs | `claims`, `teleport` |
| `admin` | Auditing, block log, inactivity, rollback, import and tools | `claims` |
| `integration` | PlaceholderAPI, CoreProtect and the web maps | services |
| `commands` | Command tree and permission names | all services |
| `gui` | Menus, paging, confirmations and questions in chat | all services |

Each listener lives in the package of the module it belongs to, not in a general `listeners` package. That way, turning a
module off also turns off its listeners. It is the only change to the suggested structure.

### Spigot and Paper in the same jar

The main code only sees the Spigot API. Whatever differs between the two servers sits behind the `Platform` interface:

| Where | What it is | Compiled with |
|---|---|---|
| `src/main`, package `platform` | `SpigotPlatform`, using the Spigot API, and `OldPlatform`, for versions before 1.13 | Spigot |
| `src/paper` | `PaperPlatform`, which replaces only what Paper does better | Paper |
| `src/paperText` | `PaperText`, which hands the text to Paper in its own format | Paper |

At startup, `Platforms` picks one of the three. Paper versions before 26 use the Spigot part. The `pluginJar` task puts
everything in a single jar, `downgradeJar` and `shadeDowngradedApi` convert it to Java 8, and `./gradlew build` runs the
tests twice, once with each part.

What players or the staff may notice on Spigot:

- A teleport waits for the destination to load. If nobody has been there, the server may freeze for a moment.
- The server does not say when a copper golem picks a chest. The plugin checks once a second and keeps a golem away from
  chests it may not use.
- The names of game items are in English in the menus, because Spigot does not take translated names there.
- Items that went into the rental storage on a Paper server do not open on Spigot. Nothing is lost:
  it works again on Paper. From Spigot to Paper, everything opens.

### Older versions

- `Api.has` tells whether the server has a class or a method. Code that uses something new asks first and has an alternative.
- `Materials` translates block and item names between versions, using the table in `materiais-antigos.properties`.
  `BlockLook` holds what a block looks like: `BlockData` since 1.13, a type and a number before it.
- Events that 1.8 does not have are in `NewerEventsListener`, registered one by one. An `@EventHandler` for an unknown event
  makes the server refuse the whole class, and its protection would stop.
- A class the server does not have, used in a variable, keeps our class from loading. That code goes in a nested class,
  such as `Displays` in `ClaimHighlights`.
- The Brigadier copy in 1.13 has no `LongArgumentType`. Numbers in commands are plain integers.
- The mark on a sign is stored in the sign itself since 1.14, and in `placas.yml` before that.

## 4. Threads, cache and writes

**Main thread:** events, world, players and reading the caches. It only waits for the database on startup, on shutdown and
on reload. The wait is intentional then: no event runs before the protection knows every claim.

**Database thread:** a single one, with one connection. SQLite accepts one write at a time, so more connections would only
compete with each other. `Database.query` is for reads and `Database.transaction` is for writes that go in whole or not at
all.

**Cache:** all claims, members and permissions stay in memory, because the protection looks them up for every block broken.
Homes, preferences and achievements are loaded when the player joins and dropped when they leave.

**Finding a block's claim:** an index links each chunk to the claims that touch it. A lookup only checks the few claims in
that chunk, so the cost does not grow with the server's total. The same index detects overlaps. Claims with more than
1,024 chunks go on a separate list, so a giant Kingdom does not use up memory or freeze the server.

**Creating a claim without overlaps:**

1. The main thread checks the world, size, number of claims and overlaps, and reserves the area in the index.
2. The database thread writes it in a transaction.
3. If the write fails, the reservation is undone and the player is told.

The reservation keeps two players from taking the same area while the first write is still running.

**Changing a claim:** each claim accepts one change at a time. If another one arrives before the database confirms the
first, the person is told to try again. Without this, two simultaneous changes could be checked against a state that is no
longer valid.

**Server crash:** the database uses WAL with `synchronous=FULL`. A confirmed transaction survives even a power cut. On a
normal shutdown, the plugin waits for pending writes.

## 5. Who can do what

Every check goes through `ClaimAccess`, which decides in this order and stops at the first answer:

1. Owner: allowed.
2. The player's own rule in the subclaim.
3. The role's rule in the subclaim.
4. Restricted subclaim: denied for anyone who is not an administrator.
5. The player's own rule in the claim.
6. The role's rule in the claim.
7. The role's default in `config.yml`.
8. If the answer is no and the administrative bypass is on, it is allowed and written to the audit log.

Blocked players cannot enter the claim, not even on foot.

| Permission in the command | In the database | Default for a Member |
|---|---|---|
| `build` | `BUILD` | no |
| `break` | `BREAK` | no |
| `chests` | `CONTAINER` | no |
| `furnaces` | `FURNACE` | yes |
| `animals` | `ANIMAL` | no |
| `doors` | `DOOR` | yes |
| `redstone` | `REDSTONE` | yes |
| `vehicles` | `VEHICLE` | yes |
| `harvest` | `HARVEST` | yes |
| `mechanisms` | `MECHANISM` | yes |

By default, a Visitor can do nothing, and a Builder, a Moderator and an Administrator can do everything.

**Who manages what:**

| Role | Can manage |
|---|---|
| Owner | Everything. Only the owner promotes to Administrator, raises the level, transfers, abandons and deletes. |
| Administrator | Invites, roles and permissions of those below them, name, description, size and subclaims. |
| Moderator | Visitors' permissions, who visits the claim and the log of what happened. |
| Builder and Member | Nothing. They can see the member list. |

Nobody except the owner can give a permission they do not have themselves.

Changes with no player behind them (pistons, liquids, fire, explosions, hoppers, dispensers) follow another rule: they are
stopped when they cross the border between claims of different owners or come from outside. Explosions and fire are
stricter: they destroy nothing inside a claim, not even when the owner caused them. A restricted subclaim is isolated from
the rest of the claim, and none of this crosses its border.

A copper golem uses the chests of the place it belongs to: where it was created, or where someone with access took it with
a lead or in a vehicle. Walking into a claim does not give it access to the chests there.

**What the protection does not cover yet:**

- Redstone signals that cross the border. A circuit placed right outside can trigger a mechanism inside.
- Animals pushed out by contact, with no boat, lead or fishing rod.
- Pistons and liquids between neighboring claims of the same owner, which count as one. Someone who can build in one of
  them can push blocks into the other.
- The same at the border of a subclaim that is not restricted. To rent out or lend a place, use a restricted one.
- Monsters that attack animals and villagers. That stays as in the normal game.
- Combat between players while the claim's `pvp` rule is on, which is how it starts.
- Explosions, fire and creatures, in claims where the owner allowed them in `/claim rules`. A rented place stays protected
  whatever the rule is.

## 6. Database

The `V001__esquema_inicial.sql` migration creates the 14 requested tables, with keys, relations and indexes. One extra
table, `schema_migrations`, keeps the version of the structure.

The `V002__gerenciamento.sql` migration adds `claim_invites`, the restricted subclaim flag and the date a claim was
abandoned.

The `V003__teleporte_e_convivio.sql` migration adds the tables for shared homes, blocks, ratings, portals, rental offers
and payments, mail and inactivity.

The `V004__contratos_de_aluguel.sql` migration replaces `claim_rentals` with `rental_contracts`, which keeps offers and
contracts in any situation, and moves the existing contracts to it. It also creates `rental_guests` (people the tenant
allowed), `rental_payouts` (money still to be delivered, now `pending_payouts`) and `rental_storage` (what was left in the chests).

The `V005__imobiliaria.sql` migration creates the `property_*` tables of the real estate market and renames
`rental_payouts` to `pending_payouts`, because real estate delivers money the same way. There is no `property_rentals`:
rentals stay in the `rental_*` tables, and real estate only uses them. The id of a listing is the id of the claim.
`V006__imobiliaria_sem_corretores.sql` removes the tables and columns for brokers and agencies.

`V007__regras_e_saldo.sql` creates `claim_flags`, with only the rules an owner changed, and `block_balances`, with the
blocks each player earned by playing, bought or received. People who already had claims get the blocks they occupy, up to
10,000 per claim.

`V008__cofre_e_importacao.sql` creates `claim_vaults`, with each claim's money, `claim_vault_entries`, with each deposit and
withdrawal, and `imports`, with what already came from another plugin, so that it does not come again.

`V009__entregas_reservadas.sql` adds the `state` column to `pending_payouts` and `rental_storage`. `Handover` looks after
it: each row is reserved (`DELIVERING`) before the money or the item goes out, and is only deleted after the delivery. If
the server crashes in between, there is no way to know whether the delivery happened. The row moves to `REVIEW`, the
console says so, and it only goes back to waiting (`WAITING`) when someone from the staff checks and uses
`/claim admin deliveries <player>`. If they answer that the delivery arrived, the row stays as `CLOSED` and never goes out again.

- **Upgrade:** on startup, the plugin applies the missing migrations, each in a transaction, and makes a backup first if
  there is already data.
- **Downgrade:** an old plugin refuses to open a newer database, so as not to damage it.
- **Golden rule:** a published migration is never edited. Adjustments go in a new one.
- **Deleting a claim:** removes members, permissions, subclaims, visits, favorites and rentals. The `claim_logs` records
  stay, because they are the history.
- **`teleport_requests`:** only keeps the history. Open requests last 60 seconds and stay in memory.

**MySQL:** `SqlDialect` gathers what changes between databases. Supporting MySQL still needs a `MysqlDialect`, the scripts
in `db/mysql`, the driver and an option in `config.yml`. MySQL does not undo `CREATE TABLE` in transactions, so its
migrations will have one statement per version.

## 7. Decisions on open points in the specification

| Point | Decision |
|---|---|
| Claim height | From the bottom to the top of the world. The area in square blocks only counts X and Z. |
| Subclaim height | It has its own height, so that different floors can be rented. |
| 1,000 and 10,000 blocks | They apply to each claim: it starts with up to 1,000 and grows with the level. Level 4 (Kingdom) has no limit on area or members, instead of the 10,000 in the specification. The `saldo` module limits the sum of each player's claims. |
| Block balance | Everyone starts with 3,000 and earns 500 per hour played, up to 30,000. Blocks can also be bought or given by the staff. Shrinking or deleting a claim returns its blocks. Claims with no area limit do not use the balance. People who go over it lose nothing, they just cannot grow. |
| Rules for each claim | There are 13, and the owner or an administrator of the claim changes them. The server chooses how each one starts and can lock the ones nobody may change. PvP only happens when both players are where it is allowed. |
| Flying | Unlocked at level 3 (City) for people who belong to the claim, or at any level with `terralix.terreno.voar.livre`. It stops in combat, and people who lose it in the air are not hurt by the fall. |
| Claim vault | Every member can deposit, and only administrators and the owner can withdraw (`economia.cofre.cargo-para-retirar`). The balance is in the database, and a withdrawal checks and deducts in a single step. When the claim changes owner, is abandoned or is deleted, the money goes to the outgoing owner. |
| Claim chat | Goes to the members who are on the server and to the console, so that the staff can look into a report. People who stop belonging to the claim with the chat on do not send the message to everyone by mistake. |
| Importing from GriefPrevention | It reads the files in `plugins/GriefPreventionData`, shows what will change and only writes after confirmation, with a backup first and everything in one transaction. Each person can still do what they could before. Admin claims, which have no owner, group permissions and data kept in MySQL are left out. |
| Phones and consoles | Geyser does not allow clicking on chat text, has no right-click in menus and does not show display entities. For these players, the command appears next to each chat button, an item with more than one function opens a menu with the options, and the borders are blocks changed only on their screen. |
| Leveling up | Costs experience levels from the game and requires a minimum claim age. Each level can also cost money, in `niveis.<number>.dinheiro`, and starts out free. |
| Limits of each level | The specification only sets those of level 1. The other numbers are suggestions and live in `config.yml`, where `ilimitado` removes a limit. |
| Joining a claim | Always through an accepted invite, `/trust` included. An invite lasts 24 hours, and each claim can have up to 5 unanswered. |
| Transferring | The owner confirms, and the person receiving it must be on the server and accept. The former owner loses access; the members stay. |
| Shrinking | Only as far as it does not cut into a subclaim. |
| Tool | A golden shovel, given by `/protect`. A right-click marks the corners, and the second one creates the claim. The left-click is that of an ordinary shovel. The item can be changed. |
| Highlights | Glowing blocks on the ground (display entities), only for the person who created or looked up the claim. They do not change the world and are not saved. |
| Language | The code and the original commands are in Portuguese. In English, each command gets a copy with another name that runs the original, and console notices are translated on the way out. The option names, permissions and placeholders do not change, so the same configuration works in both languages. Changing the language needs a restart, because commands are registered only once. |
| Files from older versions | The plugin compares them with the original of that version (`versoes/`), carries over only what was changed to the new file and keeps a copy. |
| Names | A player cannot repeat a name among their own claims, so that `/claim visit` knows which is which. |
| `delete` and `abandon` | `delete` erases right away, with confirmation. `abandon` frees the area but keeps the data for a while, so that the staff can restore it. |
| Logs and CoreProtect | TerraliX logs the blocks changed inside claims by itself, and rolls them back. When CoreProtect is on the server, each block that rollback changes is reported to it, so that its history keeps matching the world. |
| Reputation | Cosmetic rewards only. |
| Inactivity | Warns the owner at 30 and 45 days. At 60, the claim goes on a review list, and only an administrator can release it. It is never deleted by itself. |
| Economy | Everything that costs money uses Vault. Without it, anything with a price is refused with a notice, so that nothing is given away by mistake. By default only the shop, rent and ads have a price. |
| Rent | It is for a subclaim. The contract keeps the terms from the day it was accepted, and charges are automatic. The numbers are options in `config.yml`. |
| Overdue time | It is counted by the reviews made once a minute, not by the clock. That is why time when the server is off or has no economy does not count. |
| Ending while overdue | If the contract ends while the tenant owes, whoever ends it, the deposit pays for the time used and the late fee. Otherwise, leaving would be enough to avoid paying. |
| Rented place | The owner and the claim's administrators can only open doors and use buttons. Breaking or building would be a way to reach the chests, with a hopper, for example. |
| Storage | Takes what is in chests, barrels, hoppers, furnaces, shulker boxes, bookshelves, pots, and minecarts and boats with chests. Books on lecterns, discs in jukeboxes, item frames and armor stands stay, because they are decoration. Animals stay too, with what they carry. |
| Selling a claim | Goes through `ClaimService`, which changes the owner, the members, the rules and the listing in a single transaction with the money. The claim becomes private, and the buyer's limits apply. If the buyer already has a claim with the same name, the new one gets a number. A claim with tenants cannot be sold. |
| Money from a sale | Leaves the buyer and goes to the owner, minus the tax. The tax leaves circulation. What is still to be delivered stays in the database until Vault accepts it. |
| Offer | Holds no money: it only moves when the other side accepts. If the claim changes size, the offer is no longer valid. |
| Auction | The highest bid is held and returned when someone goes over it. Until the end, the claim does not change size or owner. The owner can only cancel while there are no bids; the staff always can. |
| Installments | The claim changes owner at the down payment and is the guarantee. If payment does not arrive within the tolerance, it goes back to the seller, who keeps what was paid. The items in the chests go to the buyer's storage. Overdue time is counted as for rent. |
| Brokers and agencies | They existed in 1.2.0 and were removed in 1.3.0. `V006` deletes their tables; the automatic backup from before the change keeps what was there. |
| Entry notice | People who walk into someone else's claim see its name and its owner's in the middle of the screen, with a sound. In their own claim, or when coming back within 30 seconds, the notice only appears above the hotbar. |
| Guided visit | Takes people to the claim even if it is private, because the owner listed it, but not those who are blocked. They can only open doors. The place to go back to is kept in the database, in case the person leaves or the server crashes. |
| Server sale | An administrator lists a claim of their own with `server yes`. The price leaves circulation, with no fake owner. |
| Claim tax | Starts turned off. A debt only prevents listing: it never takes the claim. |
| Names in the menus | Anything that needs text is asked in chat, only to that person, and the menu comes back with the result. |
| Startup failure | Nobody can join the server until the problem is solved, so that claims are not left open. This can be changed in `protecao.bloquear-entrada-se-falhar`. |

## 8. Where each class lives

All paths start from `src/main/java/br/com/terralix/`.

```
TerraliX
admin/
    BypassService, ClaimAdministration
admin/importer/
    ClaimImporter, ForeignClaim, GriefPreventionFiles, Trust
admin/inactivity/
    Inactivity, InactivityService
admin/log/
    AuditLog, BlockLog, BlockLogListener, BlockLogModule, LogEntry,
    LogFilter, LogKind
admin/rollback/
    RollbackService
claims/
    BalanceModule, BlockBalance, Claim, ClaimArea, ClaimColor, ClaimFlag,
    ClaimIndex, ClaimProblem, ClaimRepository, ClaimService, ClaimsModule,
    Extras, Perk, ProblemText, VisitRules
claims/flight/
    FlightService
claims/selection/
    ClaimHighlights, ProtectionTool, Selection, SelectionListener,
    SelectionService
claims/subdivision/
    Subdivision, SubdivisionRepository, SubdivisionService
commands/
    AccessCommands, AdminCommands, BackCommand, BalanceCommands,
    ChatCommands, ClaimCommands, ClaimList, CommandGroup, CommandSupport,
    DeliveryCommands,
    Confirmations, ContractBook, EstateCommands, EstateDeals, EstateDesk,
    EstateText, Filters, FlagCommands, Help, HomeCommands, ImportCommands,
    InactivityCommands, LandCommands, LogCommands, LogQuery, MemberCommands,
    Nodes, OverviewCommands, PermissionCommands, Permissions, PortalCommands,
    ProfileCommands, PromotionCommands, RentalCommands, RollbackCommands,
    ShopCommands, Subcommands, SubdivisionCommands, TerrenoCommand,
    TpaCommands, TutorialCommands, VaultCommands, VisitCommands,
    VisitingCommands, WarpCommands
commands/language/
    CommandLanguage, CommandRegistration, Dictionary
config/
    BalanceSettings, CommandNames, ConfigException, ConsoleText,
    EconomySettings, EstateSettings, FlagSettings, FlightSettings,
    InactivitySettings, Language, LogSettings, MapSettings, MenuSettings, Messages, RentalSettings, Settings,
    SocialSettings, TeleportSettings, YamlFiles, YamlReader
core/
    Context, Module, ModuleManager, ModuleState, SimpleModule
economy/
    EconomyGateway, Handover, Payments, Payouts, ServerEconomy, ShopItem, VaultEconomy
economy/rental/
    ContainerAccess, ServerContainerAccess, Rental, RentalLedger,
    RentalModule, RentalPayment, RentalRepository, RentalReview,
    RentalService, RentalStatus, RentalStorage, RentalTerms
economy/vault/
    VaultEntry, VaultService
gui/
    AdminMenus, Canvas, ClaimMenus, Click, Entry, EstateMenus, ItemRenderer,
    Look, MainMenu, MenuData, MenuService, PeopleMenus, RentalMenus, Screen,
    SocialMenus, Touch, TravelMenus, View
integration/
    BlockHistory, CoreProtectSupport, PlaceholderSupport,
    TerraliXPlaceholders
integration/map/
    BlueMapLayer, ClaimMap, MapArea, MapLayer, SquaremapLayer
permissions/
    ActionClassifier, ClaimAccess, ClaimAction, ClaimRole, PermissionRules,
    RuleSubject
permissions/invite/
    Invite, InviteNotifier, InviteRepository, InviteService, MembersModule
permissions/member/
    MemberRepository, MemberService
platform/
    BlockLook, KnownPlayers, OldPlatform, Origins, Platform, Platforms, SpigotCommand,
    SpigotPlatform, SpigotText
platform/paper/ (src/paper)
    PaperCommands, PaperPlatform
platform/paper/text/ (src/paperText)
    PaperText
players/
    BedrockPlayers, PlayerCache, PlayerSettings, PlayersModule, Preference
protection/
    BlockProtectionListener, ClaimFlagListener, ClaimGuard, DenialListener,
    EntityProtectionListener, GolemGuard, IntrusionAlerts, LoginLock, NewerEventsListener,
    ProtectionModule, WorldProtectionListener
realestate/
    Appraiser, Auction, AuctionService, Estate, EstateRepository, Financing,
    FinancingService, GuidedVisits, Listing, ListingService, Market, Plan,
    Problem, PropertyTaxes, Proposal, ProposalService, Sale, SaleService
social/activity/
    Activities, Activity
social/chat/
    ClaimChat
social/mail/
    Mail, MailModule, MailService
social/portal/
    Portal, PortalService
social/progress/
    Achievement, AchievementService, ReputationService
social/sign/
    SignMarks, SignService
social/visit/
    ClaimDirectory, ClaimStats, GuestRecord, Visit, VisitBook,
    VisitRulesService, VisitTracker, VisitTravel, VisitsModule
storage/
    Database, Migration, Migrator, Sql, SqlDialect, SqlWork, SqliteDialect,
    SqliteDriver, StorageException, Transactions
storage/backup/
    BackupModule, BackupService
teleport/
    CombatTracker, CooldownTracker, ServerWorldAccess, SafeLocationFinder,
    TeleportKind, TeleportModule, TeleportService, Trip, WorldAccess
teleport/back/
    BackService
teleport/home/
    Home, HomeRepository, HomeService, HomeTravel, HomeUse, HomesModule
teleport/tpa/
    TpaRequest, TpaService
teleport/warp/
    Warp, WarpService, WarpsModule
utils/
    Actors, Api, Box, Durations, Hands, Items, Materials, Money, Moves,
    PermissionNumbers, Place, PlayerNames, SavedPlace, Sounds, Tasks, Worlds
```

Files in `src/main/resources/`:

```
plugin.yml       permissions and optional plugins
config.yml, messages.yml, menus.yml   the originals the plugin copies to the server
en/              the same files in English, the command names and the console notices
db/sqlite/       database migrations, V001 to V009
versoes/         the originals from earlier versions, used to update the files
```

### How the phases were checked

- **Automated tests:** JUnit and MockBukkit, in `src/test`. A skipped test fails the build.
- **Load:** `LoadTest` creates 10 thousand claims, 50 thousand members, 100 thousand visits and 200 thousand log records.
  Walking and breaking blocks cost hundredths of a millisecond, and a reload takes less than a second.
- **Real server:** a script with simulated players inside Paper 26.3, with Vault, PlaceholderAPI, CoreProtect, squaremap
  and BlueMap, and the same script on Spigot 26.3. On older
  versions, another script plays through an external client, mineflayer, on Spigot and Paper from 1.8 to 1.21.11. Almost every blocked attempt has an identical one outside the claim, to prove that the test works. The
  script also upgrades a 0.4.1 server and restarts the server to check what was saved.

## 9. Commands and permissions

They are in [COMMANDS.md](COMMANDS.md).

## 10. Known risks

| Risk | How it is handled |
|---|---|
| Vault is old and may fail on a new server version | The economy sits behind `EconomyGateway`. Vault 1.7.3 was tested on 26.3. |
| Rare mechanisms slip past the protection | One test for each type of event and an attack script on a real server. |
| `claim_logs` grows without limit | Batched writes and a retention period in `registros.guardar-dias`. |
| Deleting and recreating a world changes its UUID | The old claims are left with no world. `/claim admin worlds link` links them to the new one. |
