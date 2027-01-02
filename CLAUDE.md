Two Minecraft versions from one set of sources (Stonecutter, see Versions): NeoForge 26.3.0.94 (Minecraft 26.3) and
NeoForge 26.1.2.122 (Minecraft 26.1.2), Java 25. I'm coming from 1.20 and JDK 8. Explain new APIs and modern Java features as you use them. I copy code in myself, so give complete, clearly placed snippets.

## Project state
Port of the 1.20 Forge branch (`1.20`) is done for everything I want kept, and the mod now builds on MowLib.
- **Storage books** (`Blocks/Book/`): `grass_book` (8/page), `wool_book` (16/page), `leather_book` (32/page),
  `death_book` (64 pages x 64). One `BookBlock` + `BookBlockEntity`; `TintableBookBlock` (wool, leather) has a
  dyeable cover; `DeathBookBlock` is take-out only.
  - Placed: top-corner arrows turn pages (MowLib `PageArrows`); right-click stores on the open page; left-click takes
    1, sneak+left-click a stack; sneak+right-click with an empty hand picks it up with contents. Can't be mined.
    Thickness state 0-5 follows fullness. The open page's item spins above it (MowLib `SpinningItemRenderer`).
    MowLib's page keys turn it while looking at it; the Color Palette dyes the cover; the colour picker reads it.
  - Block entity: MowLib `PagedStorage` (pages) + `CBTintData` (cover), implements `IPageHolder` and
    `ISpinningItemHolder`.
  - Item (`BookItem`, a MowLib `IPagedStorageItem`): contents in `mowlib:paged_contents`. Bundle-style clicks,
    scroll / page keys to select a page, page-grid tooltip, `mowlib:paged_fullness` item model property. Right-click
    taking out (MowLib's bundle-style click) takes from the selected page or, when it's empty, the next page holding
    something (round to the start), which becomes the selected one (`BookItem#extractSelected`, an override of MowLib's
    default method).
  - Dyeing in crafting: MowLib's `mowlib:colorable_dye` (wool and leather books are in `#mowlib:dyeable_in_crafting`).
- **Compacting Book** (`Blocks/CompactingBook/`): one item family in one pool counted in its lowest tier; every tier
  is a view of the pool (no crafting). Holds `CompactingBookItem.CAPACITY` (1024) of the top tier. The storage itself is
  MowLib's `compacting/` (`CompactingContents` in `mowlib:compacting_contents`, old `bibliomania:compacting_contents`
  aliased; chains from the `mowlib:compacting` item data map, then two-way crafting recipes: `CompactingChains`;
  `Compacting` insert / extract / tooltip; `CompactingItemHandler` on a Bookcase). A MowLib filter in it (`HeldFilters`)
  limits which chains an empty book may start (`CompactingChains.filterAllows`).
- **Mass Books** (`Blocks/MassBook/`): a storage book + a barrel (`MassBookRecipe`, contents lost) -> one kind of
  item in big numbers, any variants of it (damage, enchantments, potions...) sharing the space (`MassContents` in
  `bibliomania:mass_contents`: tier, selected variant, index-stable variant list, at most 256). Base capacity per cover
  (grass 1728 ... boss 55296) x (1 + tier / 2), tier from the storage book's pages (8 none ... 64 nether star).
  On a Bookcase: `MassShelfHandler` (fixed 256 slots). Placed like the Compacting Book, but no corner arrows (models without them; page keys pick a variant; no book arrows on a lectern either).
- **Crafting Book** (`Blocks/CraftingBook/`, crafted like the Compacting Book with a crafting table): a 3x3 grid of
  stacks (`CraftingContents` in `bibliomania:crafting_contents`, with the result and craftable count worked out on the
  server on every change: `CraftingBookCrafting.refresh`). Slot = page (scroll / page keys / arrows); tooltip and HUD
  show it 3 wide (MowLib grid `columns`). Placed: right-click a cell puts in one, sneak + right-click the held stack
  (`CraftingBookEvents` lets that sneaking click reach the book; the same on a lectern, `LecternEvents`), left-click a cell takes out, left-click
  the right page crafts, sneaking up to a stack of the result (`craftUpTo`) (`CraftingBookRenderer` draws slot frames, items and the result). Never uses the last of a stackable item; leftovers that
  are the same item stay in the slot, others go to the player. On a Reading Lectern (`LecternActions`): the result
  spins above (the craftable count on the lectern's copy includes the library: `craftableWith`), left-click crafts to the player, a redstone pulse crafts into the library; the library tops up last
  items, refills used-up buckets/bottles (or the craft fails) and replaces used-up tools with similar ones.
  Tag slots: MowLib's Tag Getter (`TagGetterItem.selectedTag`) on a slot (cursor on the item, a placed cell, a lectern's
  selected slot) makes it stand for an item tag (`CraftingContents.TagSlot`, sparse `tags` list; a tag slot holds no
  items; left-click / the getter without a tag clears it). Shown and matched as the tag's first item (`firstOf`, drawn
  with a small Tag Getter in the cell's corner); in a library every slot of that tag uses the item the library holds
  most of (`LibraryControllerBlockEntity#mostOf`, `CraftingBookCrafting.recipeGrid`), so tag slots only craft from a
  library (lectern, Storage Crafter). Recipe choice: when several recipes fit the grid (`recipesFor`: vanilla's pick
  first, then the rest by id) the book keeps `recipes` (the count) and `recipe` (the chosen id; empty = vanilla's
  pick); the placed book's result slot turns gold and arrows under it (`CraftingBookBlock.RECIPE_BACK` /
  `RECIPE_FORWARD`) pick another (`cycleRecipe`). The placed book has no corner page arrows (its models parent the
  Mass Books' arrowless `grass_mass_book/thickness_N`).
  Books of Fluids with >= 1000 mB count as their bucket here and in any crafting grid (`FluidBookCraftingRecipe`,
  `bibliomania:fluid_book_crafting`): the book stays, 1000 mB emptier.
- **Atlas** (`Atlas/`, handheld): while carried, a live map in the top right (`ClientSide/AtlasHud`), uncovered
  round the player as they go (`ServerConfig` `[atlas] exploreRadius`, default 64) (`AtlasExplorer`, server; tiles in `AtlasSavedData` per dimension and layer, by the
  book's `bibliomania:book_id`, sent with `AtlasPayloads`). Layers (`AtlasLayers`): the surface, or 32-block slices
  when more than 4 blocks under the ground (always in the Nether), showing each column's highest floor in the slice.
  Underground, the Nether and the End must be unlocked per Atlas (`AtlasUnlocks`: right-click an unlock item; item
  data map `bibliomania:atlas_unlock`, which other mods can add to; the items are in dungeon/fortress/end city loot
  via `neoforge:add_table` loot modifiers; the Atlas itself is in cartographers' village chests the same way,
  `loot_modifiers/atlas_village.json`). Zoom and markers (points of interest, banners, lodestones) in
  `bibliomania:atlas`. Right-click at nothing opens the full map (`ClientSide/AtlasScreen`: drag, scroll zoom, marker
  tooltips). Its tiles are streamed (`Atlas/AtlasStreams`): `RequestAll(atlas, chunkX, chunkZ)` starts (or re-centres)
  a per-player stream of the layer's explored chunks sorted nearest first, sent `[atlas] mapTilesPerTick` (default
  128) per server tick; `StopAll` when the screen closes (also ended on logout, dimension change, Atlas gone). The
  screen re-requests when moved 8+ chunks or when the layer changes. Its ground is one texture
  (`ClientSide/AtlasScreenTexture`: a texel per cell, translated/scaled by the pose, clipped with `enableScissor`;
  repainted when the first cell or zoom changes, and for new tiles at most 5x a second). A same-layer `replace` from
  the server now adds to the client cache instead of clearing it. Sits on Bookcases/Chiseled Bookshelves (no
  storage), skipped by lecterns.
  - The HUD map's frame, ground, banner flags and lodestone Xs are one 70x70 `DynamicTexture` (`ClientSide/AtlasMapTexture`,
    registered with the TextureManager), painted on the CPU and uploaded only when the player's block, zoom, unlock,
    tiles (`AtlasClientCache.version`), markers or dimension change; one `blit` a frame, then items, banner names, the
    player dot, corner heights and the tracker on top (about 3-8 GUI elements instead of up to ~4,100 single-pixel
    fills). Released when no map shows, on logout and on resource reload.
  - An Atlas worn in a Curios slot follows that slot's eye toggle (`ExtraSlots.SlotItem#visible`): hidden, no HUD (one
    in hand still shows). While the HUD covers the vanilla effect icons (top right by default), they're moved under
    the map and tracker (or to its left without room): `AtlasHud#moveEffects`, a pose push in `RenderGuiLayerEvent.Pre`
    (LOWEST) for `VanillaGuiLayers.EFFECTS`, popped in `Post`.
- **Death book** (`DeathBookHandler`): on player death, a Book of Death is placed holding all drops (Curios slots
  included: Curios adds them to `LivingDropsEvent` at HIGHEST) plus the player's head.
  - Free grave (`ServerConfig` `[death_book] freeGrave`, default true): no book needed. The block entity keeps a
    `Grave` (owner, id, where each item was: inventory index or Curios slot), synced, so the owner's client draws a
    beam (`ClientSide/GraveBeams`, MowLib `BeamRenderer` + `ClientLoadedBlockEntities`). On respawn the player gets a
    Death Compass (`Items/DeathCompassItem`, `bibliomania:grave` + `lodestone_tracker`; from the
    `PlayerAttachments.PENDING_GRAVE` attachment). Picking the grave up: no book, door-break sound, the owner gets
    every item back in its slot (`Grave.restore`); anything removing it takes the compass away (`graveGone`).
  - Off: only when the player carries a Book of Death (used up); picking it up spills the rest and gives the book back.
- **First-join Atlas** (`Atlas/AtlasFirstJoin`, `[atlas] giveOnFirstJoin`, default true): players with no play time
  get one; `PlayerAttachments.GOT_ATLAS` marks everyone so it only happens once.
- **Curios** (optional, `Compat/`): `ExtraSlots` is the mod's view of extra slots (never names Curios);
  `Compat/Curios/CuriosSlots` fills it, installed from the constructor behind `ModList.isLoaded("curios")`. Slots
  are data: `data/bibliomania/curios/entities/bibliomania.json` (head + charm for players),
  `data/curios/tags/item/head.json` (Reading Glasses) and `charm.json` (Atlas). An Atlas in a charm slot is the
  carried one and shows the HUD (unless its slot is toggled hidden: `SlotItem#visible` from Curios' `getRenders()`);
  glasses in a head slot count for MowLib's `ReadingSight` (`addCondition`, only while the slot is shown: hidden, no
  reading HUD) and are drawn on the head (`Compat/Curios/ReadingGlassesCurioRenderer`: Curios' `HumanoidRender` with
  vanilla's helmet mesh `ModelLayers.PLAYER_ARMOR.head()` and the equipment texture; registered by `CuriosClient`
  from client setup behind `ModList.isLoaded`). Curios itself skips a hidden slot's item when drawing.
- **Crafting chain**: knife parts by knapping (flint in both hands on stone / a log: MowLib Dual Handed recipes in
  `data/bibliomania/mowlib/dual_handed_recipe/`) -> `knife_stone`
  (MowLib `CraftingToolItem`, loses 1 durability per craft) -> fibers (grass: 20% from `#bibliomania:grass_fiber_plants`
  with a knife, `BibliomaniaBonusDrops` -> MowLib `BonusDrops`; wool: string/wool + knife) -> twisted thread -> weave
  -> books. Copper/iron/gold ingot in a book recipe = 12/16/24 pages.
- **Mob books** (`Blocks/MobBook/`, `Blocks/EssenceBook/`), shown by one `MobBookRenderer` (`IMobBookDisplay`):
  - **Bestiary** (`mob_book`, animals only): right-click an adult animal to store it (count + first mob's look via
    `MobAppearance`). Breed with food, kill with a sword (placed: left-click via `LeftClickBlock`; inventory: right-click),
    dye, shear (`IShearable`; mooshrooms are shear-killed via `shear_kills`), milk (`milkings`). Egg/scute drops via
    data maps `interval_drops` / `grow_up_drops`. Contents in `bibliomania:mob_contents` (`MobBookContents`).
  - **Book of Essence** (`essence_book`, non-animal mobs, respects `#mowlib:mob_display_blacklist`): set from a mob or
    spawner; kills/spawners fill essence; at 100% spawns mobs over time; nether star/heavy core boosts.
    Contents in `bibliomania:essence_contents` (`EssenceContents`).
  - Temporary mobs: `MobBookActions.createTemporary` (ID -1, never added to the world).
  - Wool under a placed Bestiary / Book of Essence / Farmer's Almanac, or under the Reading Lectern showing one, mutes
    its kills (temporary mobs `setSilent`), shearing, milking, harvests, egg drops and a dispenser working it
    (`Blocks/Book/BookSounds`: actions as a book at a spot run through `quietly(woolUnder(...), ...)`, the sound code
    asks `muted()`; inventory use is never muted).
  - Timers and amounts: `ServerConfig` (`ModConfig.Type.SYNCED`, `<world>/syncedconfig/bibliomania-server.toml`).

- **Breakfast Club**: holding MowLib's activation key eats the selected food without using the looked-at block
  (`ClientSide/BreakfastKeyEating`: a `ClientActivations` start, then keyUse reported down while the key is held).
- **Guides** (MowLib `guide/`): JSON scenes in `assets/bibliomania/guides/` (one per functional item or group), words
  under `guide.bibliomania.<scene>.*` in `en_us.json`. Hold G over an item in any screen. Add a scene for each new
  item that does something.

- **Library** (`Blocks/Library/`, `Blocks/CardCatalog/`, `Blocks/Lectern/`, `Blocks/Deposit/`, `Blocks/Requestor/`):
  a Library Controller finds its members (`LibraryMember` block entities) through touching blocks and Librarian's Quill
  links; the Librarian's Seal locks settings. Other mods' containers in `#bibliomania:library_containers` (chests,
  barrels, shulker boxes) join like Chiseled Bookshelves (`LibraryContainers`): their item handler is storage, moves
  through them cost `[library] containerCostMultiplier` (default 4) x the usual (`countContainerMove` -> `payFor`),
  priority in their persistent data (default 0). Bookcases hold the storage books; Card Catalog drawers pick what the
  library's Reading Lecterns show. The Player Storage Interface (the old Storage Deposit, `Blocks/Deposit/`) puts things in (by hand, hoppers,
  pipes); right-click with an empty hand deposits one matching stack from the main inventory (not hotbar, armour,
  offhand, Curios) per click (`LibraryDeposit.depositOneStack`); left-click with a container (a storage book, a shulker
  box...) fills it from the library (`fillHeld`: tops up what it has, then its filter's items, else the most plentiful
  item; `StorageDepositEvents`); the Patterned Storage
  Requestor (9-item pattern, on a redstone pulse into the container in front) and the Storage Dispenser (one item,
  used like a Dispenser) take things out. `LibraryDeposit` has the shared in/out code. Into a Crafter in front the Requestor spreads the pattern over the enabled slots (`CrafterFill`: stackables round-robin over matching slots, unstackables into empty ones, in pattern order, all or nothing). The Bookbinder's Bone Folder
  turns Bibliomania blocks to face the side clicked.
  Storage Detector (`Blocks/Detector/`): per face an item, a count (default 1, 0 and up) and a redstone mode.
  Right-click with an item sets it (count 1); with the same item +1 (sneak +10); left-click -1 (sneak -10; a pickaxe
  mines it instead; `StorageDetectorEvents` also lets sneak + right-click with an item reach the block); sneak +
  right-click with an empty hand clears it. The count is drawn under the face's item (`StorageDetectorRenderer`).
  Redstone modes (`Blocks/Redstone/RedstoneMode`, `RedstoneControllable`), switched with the Redstone Controller
  (`Items/RedstoneControllerItem`: knife + redstone torch; right-click cycles, sneak cycles back; in
  `LibraryToolEvents` so blocks don't take the click): Detector face DEFAULT = signal while stock < count, TOGGLED =
  while stock > count, PULSED = a 2-tick pulse every interval while stock < count; Requestor / Storage Dispenser
  DEFAULT = on a signal (vanilla dispenser trigger), TOGGLED = every interval while unpowered, PULSED = every interval
  while powered (`PatternDispenserBlock`: `tick` only acts in DEFAULT, a ticker does the timed modes, powered =
  `TRIGGERED`). Interval: `ServerConfig` `[library] redstoneInterval` (default 40 ticks).
  What tools do to books (`Blocks/Book/BookTools`, used by hand, on lecterns and by dispensers): kill = the item tag
  `#bibliomania:book_weapons` (swords, axes, spears, `#c:tools/melee_weapon`: nothing else says "weapon"); shear mobs
  = NeoForge `ItemAbilities.SHEARS_HARVEST`; shear a tree's leaves = `SHEARS_DIG`; cut a tree = the tool is right for
  its log (`isCorrectToolForDrops`, the `minecraft:tool` component); strip / harvest crops: 26.3 the item's
  `minecraft:block_transformer` is vanilla's `BlockTransformers.AXE` / `HOE` (26.3 moved stripping and tilling there
  and NeoForge dropped `AXE_STRIP` / `HOE_TILL`), 26.1 those abilities (version comments). Mining a lectern or
  detector with the right tool: `isCorrectToolForDrops(state)`, not the axe / pickaxe tags.
  Dispensers and books (`Blocks/Dispensing/`): a vanilla Dispenser or Storage Dispenser facing a Bestiary, Book of
  Essence or Farmer's Almanac (placed, or open whole on a Reading Lectern) works it with what it dispenses
  (`BookToolUse`, as a `MowLibFakePlayer` holding a copy): sword kills one (`MobBookActions.kill(..., Collected)`
  collects drops and XP instead of dropping them), shears shear (or shear-kill), a milking container fills one,
  hoe harvests a crop, axe/shears a tree. Outputs go to the lectern's library or the Storage Dispenser's (a vanilla
  Dispenser at a placed book: its own slots), all or nothing, else nothing happens; XP to the library's experience
  books, the rest as orbs. Wear as for players. `BookToolDispensing` wraps `DispenserBlock.DISPENSER_REGISTRY` entries
  of every `BookTools#isBookTool` item (asked of `new ItemStack(item)`) and milking containers on `DefaultDataComponentsBoundEvent` (`SERVER_DATA_LOAD`:
  world load and /reload; idempotent), falling back to the item's old behaviour when no such book is in front (none
  registered: as vanilla, equip if the stack is worn, else throw; spawn eggs and sulfur-cube blocks aren't wrapped).
  Storage Crafter (`Blocks/Crafter/`, recipe like the Detector's with a crafting table): per face a Crafting Book of
  the library (right-click a face with it: a `DrawerEntry` like a catalog drawer's, found by `bibliomania:book_id`;
  sneak + empty hand clears). A redstone signal coming on crafts every set face once into the library
  (`CraftingBookCrafting#craftIntoLibrary`); held on, again every `[library] redstoneInterval` ticks. `POWERED`
  blockstate = the signal last seen (lights the strips). `StorageCrafterRenderer`: result + crafting table badge on
  each face, "x12" craftable from the library under it ("?" while the book isn't in the library).
  Item-like (fuzzy) matching (`LibraryDeposit#matches`): anything with durability is any one of that item (any wear,
  enchantments, repair cost, name); everything else the same apart from damage. Used by lecterns, catalog item
  drawers, requestor patterns and the Crafting Book's tool refills.
  Card Catalog drawers count the library's stock in their 2-second check (`CardCatalogBlockEntity#stock`, synced): the
  hovered drawer's label shows it. A Reading Lectern showing items: empty-hand right-click says the item and stock
  over the hotbar (`LecternActions.tellStock`); compact mode shows the item and amount (a type drawer's in its unit).
  Card Catalog filling: a storage book of items right-clicked on an empty drawer sets all the empty drawers, in order,
  to its items page by page (a Mass Book: its variants), skipping items a drawer already shows
  (`CardCatalogBlockEntity#fillEmpty`; sneaking sets just the clicked drawer, as before). The CopyPasta Tool
  (`Items/CopyPastaToolItem`, knife + 2 paper + slime ball, in `LibraryToolEvents`): right-click copies a drawer's
  `DrawerEntry` onto the tool (`bibliomania:clipboard`), right-click another drawer pastes it; the activation key
  switches to Cut / Paste (`mowlib:activated`, own item model): cutting empties the drawer, pasting onto an empty
  drawer empties the tool, onto a set one swaps. Sneak + right-click the air forgets the copy. Sneak + right-click a
  catalog switches it to filling itself (`CatalogAutoFill`, run from the controller's tick every 40 ticks: item kinds
  new to the library since the last look, and in no drawer of the library's catalogs, get the first empty drawer of
  the first such catalog; with a non-storage book in the offhand when switched on, new books of that type on the
  library's shelves get BOOK drawers instead, given a `book_id` if they have none). What it saw last is kept on the
  controller only while the server runs (the first look after loading only takes note). Saved on the catalog
  (`auto_fill`, `auto_fill_book`), shown on its HUD label. `CardCatalogEvents` leaves tools' sneak-clicks alone.
  `DrawerEntry` compares its stacks by content (own `equals` / `hashCode`), as it's an item component now too.
  A lectern remembers the book page it shows (`Anchor`, by Bookcase, slot and book page) so pages appearing before it
  (stored items, craft results) don't move it; turning a page clears it. Card Catalog: a Crafting Book's drawer shows
  its result with a crafting table badge.
  A Reading Lectern showing a whole book with pages of its own (a Ledger) has a second pair of arrows drawn on the
  book (`ReadingLecternBlock.BOOK_ARROWS`) that turn the book's pages, sealed or not; sneak + page keys do the same.
  Half Reading Lectern (`HalfReadingLecternBlock extends ReadingLecternBlock`, same block entity type): a screen for
  walls of Card Catalogs. A case in the back half (front on the block's middle plane, like a catalog's) or the front
  half (`FRONT`, as the Half Bookcase: `HalfBookcaseBlock#clickedFront`, the same property). Its front: a 1 px frame,
  a 4 px sill with the page arrows at its corners (`topOnly` false: on the front face), the board 0.5 px back. Clicks
  on the board go to an open book, on the sill store (`onDesk`). Its models are generated
  (`models/block/lectern/lectern_half[_front][_dyed][_locked]`). `ReadingLecternBlock` asks per state for `shape`,
  `pageArrows`, `bookArrows`, `onDesk` and `desk` (a `Desk` record: where `ReadingLecternRenderer` draws the open book
  and its size, and the item; `screen`: the book stands upright facing out, at 0.5, and the item lies flat like a
  framed item, `FIXED`, 10 px). A Reading Lectern crafts into two, two make one; `mineable/axe`.
  The Reading Lectern's reader stands at the north (as modelled), so its top's arrow textures are upside down to them:
  the back box is the east one (their left, the arrow pointing left). The boxes were the other way round until zip 14.
  Fill order: `LibraryPriority` (Priority Scroll; Bookcases 0-1000, Chiseled Bookshelves default 100 in their block
  entity's persistent data, storage books 0-100 within their Bookcase, kept on the item as `bibliomania:priority`).

- **API for other mods** (`api/`): `BibliomaniaApi`'s header lists every way in. `registerCatalogType(typeId,
  CatalogType)` (Card Catalog TYPE drawers for storage books of another mod's transport type: look + filter id, the
  id kept in `DrawerEntry#fluid`, whose name and `typeId` stay as they are because Dust's old mixin shadows them),
  `CatalogBook` on another mod's book item (BOOK drawers), `registerCostUnit` (`LibraryCosts#unitSize`),
  `library(level, pos)` -> `LibraryAccess` (paid storage per type, totals, count, insert, extract) for blocks
  implementing `LibraryMember`. The Library Controller shows (click, random pick) any mod's `BookBlock` books.
  Bookcases / Access Point / Player Storage Interface already answer every transport type's block capability.
  `StorageBookBehaviours` is a `ConcurrentHashMap` (mods register from parallel common setup). Mowmaster/Dust (its
  Book of Dust) is the first user.
- **Shared with MowLib (0.0.4)**, moved there from this mod:
  - keys: activation (V, `IActivatable`: `ActivatableBook` books, the Atlas marking a block), place (G,
    `IKeyPlaceable`: every book item), pick up (H, `IPickupableBlock`: `PickupableBook` block entities), page keys for
    tools (`IPageKeyTool`: the Priority Scroll)
  - the reading HUD (`#mowlib:grants_reading`: the Reading Glasses and Reading Goggles); what Bibliomania's blocks show
    is `Reading/BibliomaniaReadings`; the Card Catalog's top label (hovered drawer) and the compact mode rows (MowLib
    compact key, default K) are `Reading/CompactReadings` (`ReadingRegistry.addLabelReader` / `addCompactReader`, new
    in MowLib with `mowlib-from-bibliomania.zip`) (a `ReadingRegistry` block reader; Access Point / Controller are `IServerReadable`);
    book items are `IReadableItem` through `ShelvedBook`
  - item filters (`HeldFilters`, `mowlib:held_filter`), the activated mode (`mowlib:activated`); old ids aliased in
    `DataComponentRegistry`
  - storage book items are `ITransportStorageItem` (`ItemTransportStorage`, `TransportItemInteractions`); the mob,
    crop, barter and villager books are `IInventoryUsable` (`InventoryClicks`); the Breakfast Club uses `allowsTakeOut`
  - most block entities extend `CBSyncedBlockEntity`; four-way blocks use `HorizontalFacing`
  - not moved: `MobBookRenderer` (keeps each mob's real look and the hurt flash; MowLib's `MobDisplay` is by type),
    the Requestor / Card Catalog face grids

## Known issues / to do
- Crafting a book that holds items into a death book deletes those items (same as 1.20).
- Idea: keep each book's contents keyed by its `bibliomania:book_id` UUID (Card Catalog book drawers already find
  books by it), not started.

## Ideas, not started
- Lecterns / shelves holding books, with hopper/pipe access (books themselves stay manual only). Plan to use MowLib's
  filters (`IFilterHolder`, the `mowlib:filter_*` items) and work cards (`IWorkCardHolder`, `mowlib:workcard_*`) there.
- More use of MowLib's custom dyes / Color Palette.

## MowLib (shared library)
- Depends on MowLib (mod id `mowlib`, package `com.mowmaster.mowlib`), bundled with Jar-in-Jar from mavenLocal.
  MowLib publishes one artifact per Minecraft version: `com.mowmaster.mowlib:mowlib-26.3` and `mowlib-26.1.2`;
  build.gradle asks for `mowlib-${minecraft_version}`, so each version of this mod bundles the matching one (range
  `[0.0.7,1.0.0)`, prefer `0.0.7`). MowLib's `CHANGELOG.md` lists what each alpha
  changes for mods. Source: `Mowmaster/MowLib`, branch
  `NeoForge-26x`. To update: publish MowLib for both versions (`gradlew publishToMavenLocal` there builds every version), then raise `prefer` (and the ranges in
  build.gradle and neoforge.mods.toml if the new version is required).
- Before writing a shared system (tinting, storage, filters, transport, work cards, paging, knapping, bonus drops,
  tooltips, renderers, dyes...), clone MowLib and check whether it already exists. Use it; don't copy it into this mod.
  MowLib's CLAUDE.md lists what it contains.
- MowLib registers its own things for every mod: tint sources for every `IColorableBlock`, the paged tooltip, the
  `mowlib:paged_fullness` property, the page keys, knapping and bonus drop handlers. Don't register these here.
- Don't edit MowLib from this project's session. If something belongs in MowLib, write it up as
  `mowlib-from-bibliomania.zip` (MowLib files + notes + migration notes), as before. MowLib builds for 26.3 and
  26.1.2 too: code moved there must compile for both (with version comments), and the notes list the API differences.
- Curios: `compileOnly` its API jar and `localRuntime` the mod, from `maven.theillusivec4.top`, `curios_version` in
  each `versions/<v>/gradle.properties` (26.3: 17.0.2, which needs NeoForge 26.3.0.97+; 26.1.2: 15.0.0). The calls
  used are the same in both.
- Old worlds: `Items/DataComponentRegistry` keeps the alias `bibliomania:book_contents` -> `mowlib:paged_contents`.
  Keep it (and its `register` call) as long as pre-MowLib worlds matter.

## Versions (Stonecutter)
Set up the same way as MowLib.
- One set of sources in `src/` builds for every version in `settings.gradle` (`26.3`, `26.1.2`). Each version is a
  Gradle subproject: `versions/<v>/` holds its `gradle.properties` (Minecraft, NeoForge, version range), its build
  output and its `run` folder. `build.gradle` runs once per version; `stonecutter.gradle` is the root project
  (active version, the wrapper task). Published as `bibliomania-<minecraft version>`.
- `src/` is always written for the active version (`stonecutter.active` in `stonecutter.gradle`). Commit with 26.3
  active. Never edit that line by hand: switch with the "stonecutter" Gradle tasks ("Set active project to 26.1.2",
  "Reset active project"), which rewrite `src/` and the line together.
- Other versions build from a converted copy, made automatically: `./gradlew :26.1.2:build`, `:26.1.2:runClient`.
  No need to switch to build or run 26.1.2. Claude's zips are always written for 26.3 (the committed form): if 26.1.2
  is active, reset to 26.3 before unzipping, or the tree ends up half in each version's form.
- Version differences, newest version's code first:
  - A rename with unique text: a global replacement in `build.gradle`'s `stonecutter { replacements.string(...) }`
    (now, 26.2: `Minecraft.getInstance().setScreen(` -> `.gui.setScreen(`, `EntityType.X` -> `EntityTypes.X` for each
    vanilla entity type used, listed by name: add new ones there; 26.3: `poseStack.mulPose(` -> `rotate(`,
    `HolderSetCodec`'s package, `PushReaction.NORMAL` -> `PUSH_PULL`, `orb.hurtMarked` -> `orb.syncVelocity`).
  - Anything else: a version comment in the file (`//? if >=26.2 {` ... `//?} else` + one commented line, or
    `//?} else {` + `/* ... *///?}` for several). Now in: `AtlasHud` (F1 hiding), `RequestorRenderer` and
    `StorageDetectorRenderer` (`LightCoordsUtil` is `LevelRenderer.getLightCoords` before 26.2), `AtlasOutlines`
    (outline drawing and line width), the `EntityTypes` imports, `Bibliomania` (config types: 26.1 `COMMON` / `SERVER`,
    26.3 `LOCAL` / `SYNCED`), `CropBookBlock` (`SoundEvents.AXE_STRIP` is a Holder only from 26.3).
  - Calls that are ambiguous on 26.1 only: `FluidUtil.tryPickupFluid(..., (TransactionContext) null)` (26.1 also has
    a deprecated overload taking a `Direction` there).
  - Data/asset files that differ: a copy at the same path under `versions/<v>/resources/`, which replaces the shared
    file in that version's jar (`processResources` in build.gradle). Shared resources are written for 26.3. Now:
    loot condition format (26.3: one `"condition": {"type": ...}`; 26.1: `"conditions": [{"condition": ...}]`) in the
    seven stone/deposit Library block loot tables (Access Point, Detector, Crafter, Requestor, Dispenser, both deposits), the three Atlas unlock loot modifiers and `atlas_village`. Change both copies together.
- Every change must compile for every version. I build each version and paste errors. Look up the older version's
  API in NeoForge's `26.1.x` branch and the primers (`primers/26.2`, `26.3` say what changed since 26.1).

## 26.x notes (learned porting this mod)
- Cancelling `LeftClickBlock` makes a held left-click fire START every tick (NeoForge's `MultiPlayerGameMode` patch
  returns before vanilla records the block being mined): use MowLib's `util/LeftClickCooldown.ready` before acting.
- No NBT on items: data components. Block entities move them with `applyImplicitComponents` /
  `collectImplicitComponents`; recipe results set them with `"components"`.
- Block entities save with `ValueInput`/`ValueOutput`; removal side effects go in `preRemoveSideEffects`.
- Renderers: `extractRenderState` copies data into a render state, `submit` draws it.
- Item models live in `assets/<mod>/items/*.json` (`minecraft:range_dispatch`, `minecraft:dye` tints). Since 1.21.11
  block models can't use `textures/item/` textures (separate item atlas).
- Tools are plain `Item`s with `Item.Properties#tool(...)`; enchantability is item tags (`minecraft:enchantable/*`).
- 26.3 rewrote loot conditions (see Versions for the two JSON formats), so simple drops are done with events (MowLib
  `BonusDrops`).
- Giving items to players: MowLib `StorageInteractions.giveToPlayer` (26.3's `placeItemBackInInventory` takes a
  `Prediction`; plain `Inventory#add` keeps leftovers when full, so items vanish).
- Recipe JSON: ingredients are plain ids or `#tags`; results use `"id"`.
- Tool kinds: NeoForge `ItemAbilities` + `ItemStack#canPerformAction` (both versions: `SHEARS_*`, `SWORD_SWEEP`...;
  26.1 also `AXE_STRIP`, `HOE_TILL`, `SHOVEL_FLATTEN`; no `*_DIG` in 26.3.0.97, re-added in later 26.3.x NeoForge).
  Mining: `ItemStack#isCorrectToolForDrops(state)`. 26.3: no `AxeItem`/`HoeItem`/`ShovelItem` classes; their
  right-click block changes are the `minecraft:block_transformer` component (`BlockTransformers.AXE/HOE/SHOVEL`,
  set by `Item.Properties#axe/hoe/shovel`), and shears loot uses the named predicate `minecraft:tool/can_shear`
  (NeoForge: `SHEARS_DIG`). NeoForge's `c:tools/melee_weapon` holds every vanilla sword, axe, spear, the mace and trident.
- Tags live in `data/<namespace>/tags/<registry>/...` with the registry singular: `tags/block/mineable/pickaxe.json`,
  `tags/item/...`. A file anywhere else (`tags/mineable/`, `tags/blocks/`) is ignored without a word: until zip 10 the
  axe/pickaxe tags were at `tags/mineable/`, so no tool was right for the stone library blocks and they dropped nothing.
- Config types are `LOCAL` / `SYNCED` on 26.3 (`COMMON` / `SERVER` on 26.1). `EntityType#is(tag)` and `EntityType.byString` are gone: use
    `BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).is(tag)` and `.getOptional(Identifier)`.
- Entities not added to a level have no ID; call `setId(-1)` (like spawner display mobs) before rendering or `die()`.
- A world's data loads in steps (`ReloadableServerResources#updateComponentsAndStaticRegistryTags`, on world load and
  /reload): tags, then `TagsUpdatedEvent` (NeoForge applies data maps in it: `DataMapsUpdatedEvent`), then every
  item's default components, then `DefaultDataComponentsBoundEvent`. Asking an item for its components before that
  (`Item#components`, or `new ItemStack(item)`, which reads them) throws "Components not bound yet" and stops the
  world from loading: not in mod construction, common setup or `TagsUpdatedEvent`. Code that needs tags, data maps
  and components when a world loads: `DefaultDataComponentsBoundEvent`, cause `SERVER_DATA_LOAD`.
- Every texture in an atlased folder (`textures/block/`, `item/`, `particle/`, `gui/sprites/`... the list is
  `assets/minecraft/atlases/*.json`) is stitched into that atlas whether anything uses it or not, and one whose sides
  aren't multiples of 16 turns the block atlas's mipmapping down for every block ("limits mip level" in the log).
  Textures a renderer draws whole (`RenderTypes.entityTranslucent(path)`) go under `textures/entity/<name>/`.
- GUI: every `fill`/`blit`/`text`/`item` call is its own element, and adding one checks it against the others
  (`GuiRenderState`), so thousands per frame cost O(n^2). Draw many pixels as one texture (`DynamicTexture` +
  `NativeImage#setPixel`, which takes ARGB; `TextureManager#register` / `release`; `blit(RenderPipelines.GUI_TEXTURED,
  id, x, y, u, v, w, h, texW, texH)`; see `AtlasMapTexture`). Don't import `RenderPipeline` itself: its package differs
  (26.1 `com.mojang.blaze3d.pipeline`, 26.3 `com.mojang.renderpearl.api.pipeline`).

## Model conventions
- Texture slots `#texture_one/two/three`; `cullface` only on faces at the block edge; glow via
  `"light_emission": 15` + `"neoforge_data": {"ambient_occlusion": false}`. Tint region N = model `tintindex` N.

## Working with Claude
- Pull and read the repo only; never commit or push. I handle git. Send changed files as a zip laid out at their
  repo paths (I unzip into the repo root), based on my latest push, with a list of files to delete.
- To check 26.3 APIs, clone the public `neoforged/neoforge` repo (branch `26.3.x`) and read the porting primers in
  `neoforged/.github` (`primers/26.1`, `26.2`, `26.3`); for 26.1.2, the `26.1.x` branch. NeoForge's docs are in `neoforged/Documentation` (`docs/`).
  NeoForge's test mods (`tests/`) and patch files show real 26.3 call sites. MowLib and CrystalBlocks compile on this
  version.
- Gradle itself isn't run here, but both versions can be compiled for real (Mojang's and NeoForge's servers are
  reachable): get a JDK 25 (Adoptium's API), run the NeoForge installer (`neoforge-<v>-installer.jar --install-client
  <dir>`, with an empty `launcher_profiles.json` there) for the patched Minecraft jar and NeoForge's libraries, add the
  vanilla libraries from Mojang's version JSON, the Curios API jar and JetBrains annotations, compile MowLib's
  `src/main/java`, then this mod's, with `javac --release 25`. For 26.1.2, first turn both source trees into their
  26.1.2 form (pick the `//?` branches, undo the `replacements.string` renames, leave out MowLib's datagen). Say
  what was checked this way and what only runs in game; I still build and paste errors.
- A world can be loaded for real here too, for both versions: a NeoForge dedicated server (installer
  `--install-server`), with MowLib and this mod packed into jars the way the build does (the compiled classes,
  `src/main/resources`, `src/generated/resources`, `versions/<v>/resources`, and `src/main/templates`' mods.toml with
  its `${...}` filled in from the root and `versions/<v>` gradle.properties). Start a fresh flat world
  (`pause-when-empty-seconds=0` in server.properties: an empty server stops ticking the world after 60 seconds, while
  console commands still run), run `/reload` and console commands (`setblock` dispensers, books, Bookcases with
  `{books:{stacks:[...]}}` and libraries with block entity data, power them, `data get` the results, `/loot ... mine`
  for drops, `execute if block ... #tag` for tags), stop, and read the log for errors. A test data pack (an extra
  recipe, say) copied into `world/datapacks/` before the first start loads by itself. That catches crashes while a world loads and tests server-side behaviour;
  rendering, screens and HUDs still only run in game.
- For simple model fixes (a missing `tintindex`, `#`, texture key), just tell me the line to change; only send a model
  file when the geometry changes.
