# SMPCore (EOKD) - Donut-style core plugin for Paper 26.3

Needs **Paper 26.3** (also loads on 26.1+) and **Java 25**.
The zip is SOURCE CODE - the server only loads a compiled `.jar`. Build it first:

## 1. Build the jar
1. Make a free GitHub repo and upload everything in this folder (keep the hidden `.github` folder).
2. Actions tab -> "Build SMPCore" -> Run workflow (it also runs on every upload).
3. Open the finished run, download the **SMPCore-jar** artifact, unzip -> `SMPCore.jar`.
Or locally: JDK 25 + Maven, `mvn package` -> `target/SMPCore.jar`.
If the build shows an error, paste it to Claude - this code has never been compiled.

## 2. Install (Minekeep)
Paper 26.3 + Java 25, upload `SMPCore.jar` to `plugins/`, restart, then in console `op YourName`.
In game: `/rank YourName owner`, stand at your spawn and `/setspawn`.
Delete the old plugins that don't work so they don't fight over /home, /pay, /tpa etc.
Edit `plugins/SMPCore/config.yml`, then `/smpcore reload`.

## 3. Commands
| Command | Who | What |
|---|---|---|
| /bal, /pay <player> <amt> | all | economy (2.5k, 1m, 3b) |
| /homes (or /home) | all | Donut-style GUI: left-click bed = teleport, right-click/dye = delete (confirm), gray bed = set home. `/home <name>`, `/sethome <name>`, `/delhome <name>` still work |
| /shop, /sell | all | /sell takes ANY item (unlisted = `sell.default-price`) |
| /ah, /order(s), /stash | all | auction house, buy orders, collect items |
| /tpa, /tpahere, /tpaccept, /tpdeny | all | teleport requests (2 min expiry) |
| /rtp, /rtpq | all | RTP menu (overworld/nether/end) / quick overworld RTP, no menu |
| /spawn | all | teleports to the EXACT spot (+ direction) you used /setspawn at |
| /settings | all | toggle scoreboard, tpa requests, payments, friend requests |
| /enderchest, /ec, right-click ender chest | all | DOUBLE (54-slot) ender chest |
| /friend ..., /friends | all | friends |
| /shards, /shardshop | all | shards (1 per 5 min; owner + moderator 2) |
| /staff (/stf) | staff | panel: spawn, stash, ban, kick, mute, freeze, tp |
| /rank <player> <rank> | op | default/moderator/admin/owner |
| /add shards <player> <n> | op | give shards |
| /add money <player> <amt>, /eco give/take/set | op | give money |
| /EOKD+ , /EOKD++ , /EOKD+++ <player> | op | 30/60/90 homes; 60/90/90 auction + order slots |
| /eokd reset/info <player> | op | remove / inspect a tier |
| /mannequin [option] | op | pick an option -> get a placeable mannequin item |
| /spawner give <player> <mob> [n], /setspawn, /smpcore reload | op | admin |

Fallbacks if `+` is rejected in command names: `/eokdplus`, `/eokdplusplus`, `/eokdplusplusplus`.
Numbers on the scoreboard use K / M / B / T (1K, 2.5M, 1B, 1T).

## 4. Shop, /sell and shard shop (v3)
- `/shop`: 7 categories (Building Blocks, Ores & Minerals, Nether Blocks, End Blocks, Combat & Equipment, Farming & Food, Miscellaneous),
  ~490 items, paged menus (45 per page), prices + descriptions in the lore. Purchases of `shop.confirm-over` ($25,000) or more open a confirmation screen.
  Tools/armor/elytra are bought one at a time (no stacks of 64).
- `/sell` uses the configured prices (Elytra $50,000, netherite gear, diamonds, ... see `config.yml`). Unlisted items sell for `sell.default-price`.
  `/worth` shows what the item in your hand sells for. Spawners, shard tools, shard-shop purchases, and shulker boxes/bundles that still
  contain items are never sold (so nothing inside them is lost).
- `/shardshop` (paged, confirmation at `shard-shop.confirm-over` = 500 shards): $100,000 = 50 shards (and $1,000,000 = 500), Shard Pickaxe 1500,
  Shard Axe 1000, Shard Shovel 1000, Sell Axe 2000 (placeholder), netherite armor 750 each (Protection IV, Unbreaking III, Mending),
  plain + enchanted netherite sword/pickaxe/axe/shovel/hoe, mace, bow, crossbow, elytra, spawners. All prices configurable.
- Shard tools: 3x3 mining; sneak = single block; extra blocks cost durability (Unbreaking respected, the extras can never destroy the tool);
  never breaks blocks tougher than the one you aimed at, containers, spawners or bedrock; protection plugins can veto each block.
  They self-destruct `shard-tools.hours` (24) after purchase - set it to 0 to disable.
- Sell Axe: right-click a chest/trapped chest/barrel to sell what's inside (unsellable stacks stay), right-click air for /sell.
- Permissions (default true): `smpcore.sellaxe`, `smpcore.shardtools`.
- Config upgrades: if `config-version` is older, the old file is saved as `config-backup-vN.yml` and replaced by the new default.
  `data.yml` (balances, shards, homes, spawners...) is never touched.

## 5. Mannequins
`/mannequin` -> click an option -> you get an item. Right-click a block to place a mannequin NPC. Players right-click it
to open that menu (shop, sell, ah, orders, rtp, tp, pay, settings, homes, shardshop). Sneak + left-click (op) removes it
and gives the item back. Make them pretty with vanilla commands, e.g. `/data merge entity @e[type=mannequin,limit=1,sort=nearest] {profile:{name:"Notch"}}`.

## 6. Data
Everything is in `plugins/SMPCore/data.yml` (autosaves every 3 min + on shutdown). Back it up.

## 7. v4 additions
| Feature | How it works |
|---|---|
| `/kit` | Full copper armor (auto-equipped), copper sword + pickaxe, 5 golden apples, 10 golden carrots, 5 totems. Uses: 5 default, 15 EOKD+, 20 EOKD++, 30 EOKD+++ (`limits.*.kit`). `/kit reset <player>` (op). |
| `/shardshop` | Instant purchases (`shard-shop.confirm-over: 0`). |
| `/settings` | 6 categories + restore defaults: scoreboard (on/off, per-stat toggles, Full/Compact/Minimal layout), money under name tags, payments, teleport requests, friend auto-TP, friend requests, join notifications, public chat, click sounds, action bar, double jump, mob spotting. All saved per player. |
| `/friends` | GUI: friends (heads, online/offline, left-click /tpa, right-click remove), incoming/outgoing requests, add friend, pages. |
| Money under name tags | Every player's balance shows under their name tag (per-viewer scoreboard, toggle in /settings). |
| Spawn protection | Radius around `/setspawn` (`spawn-zone.radius`): no building, damage, PvP, hunger, mob spawns or explosions. Ops/staff bypass. |
| Spawn leave-lock | Inside spawn you can only leave with `/rtp`, `/rtpq` or by teleporting to someone (`/tpa`). `spawn-zone.lock-leaving: false` turns it off. |
| `/specialblock give <type>` (op) | `parkour-start`, `checkpoint`, `parkour-finish` (pressure plates), `spawn` (teleports to spawn), `afk` (shards while standing on it). `/checkpoint` (`/cp`), `/parkour`. |
| `/spawnstash` (op) | Places a spawner, chest (with spawner items), ender chest and shulker box in front of you. |
| `/sell` | `/sell` menu, `/sell hand`, `/sell all` (skips enchanted/renamed items). Any item sells; unlisted = $1. Shard-shop items are sellable (`sell.shard-items-sellable`). |
| Instant teleports | `teleport-delay-seconds: 0` - `/home`, `/tpa`, `/rtp`, `/rtpq` are instant. |
| Friend auto-TP | Only mutual friends are auto-accepted, and only if that player enabled it. |
| Also | `/baltop`, `/back`, `/warp`, `/warps`, `/setwarp`, `/delwarp`. |
