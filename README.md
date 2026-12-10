# Archfein

A Fabric mod for **Hypixel SkyBlock** that tracks every drop your **High Class Archfiend Helmet** doubles or deletes.

The helmet's *Double or Nothing* ability gives mob drops, dyes, Dungeon and Kuudra chest items, Frozen Corpses and
Experimentation Table rewards a 50% chance to be **DOUBLED** and a 50% chance to be **DELETED**. Archfein keeps
score: what you won, what you lost, and what it was all worth.

One jar runs on **Minecraft 26.2 and 26.3** (Fabric Loader 0.20.1+, Fabric API, Java 25).

## Features

- **Movable, resizable HUD**: doubled and deleted counts with their coins, net profit, a luck bar and your latest
  drops. Drag it anywhere, scroll or drag its corner to resize (`/af hud`). Shows this session or all time.
- **Chat tracking**: reads Hypixel's own lines:
  - `WOMP WOMP! You Just DELETED a <item>!`
  - `JACKPOT! You Just DOUBLED a <item>!`
  - the dye announcement `WOW! <player> found a <dye>!` / `An <adjective> 1/<chance> (<percentage>) chance! (+# Magic Find)` /
    `Tragically|Miraculously, this item was DELETED|DOUBLED by their High Class Archfiend Helmet!`. Dyes only count
    when `<player>` is you: the name is looked up in the tab list and its **UUID** compared with yours.
  - Lines must start the message, so players typing the same words in chat can't fake a drop.
- **SkyCofl profit tracker**: every drop is priced on [SkyCofl](https://sky.coflnet.com) (bazaar and auction
  house) at the moment it happens. Choose sell value or buy price; re-value everything at today's prices any time.
- **Achievements**: 105 of them, from *Jackpot!* to *Generational Trauma*: streaks, counts, net profit, and a pair
  (doubled/deleted) for each of Shattered Locket, Warden Heart, Judgement Core, End Stone Idol, Overflux Capacitor,
  Scythe Blade and Necron's Handle. Found dyes, the rarest drops of all, get their own top tier: **Divine**
  (dyes you can buy, like Pure Black, Pure White, Bingo Blue and Chocolate, don't count; the list is `purchasableDyes`
  in `config/archfein/settings.json`). Drops worth your
  **rare threshold** (30M by default, adjustable) unlock *High Roller* / *Heartbreaker* and go into the **Hall of Fame**.
- **Found achievements, no helmet needed**: every rare drop you get yourself counts: RARE DROP, VERY RARE / CRAZY RARE,
  PRAY TO RNGESUS / RNGESUS INCARNATE, PET DROP, and dyes you find. Unlock *Lucky Find* (10M+), *Nine-Figure Find*,
  *Billion-Coin Drop*, lifetime totals (*Treasure Hunter*, *Dragon's Hoard*), one for finding each named rare item,
  *Hoarder*, and Divine ones for found dyes (*One in a Million*). Only your own drop lines count: anything a player
  types in all, guild, party, co-op or private chat, or another player's find, is ignored.
- **Real item looks**: the coin flip and menus show SkyBlock items as they look in game (head textures and Hypixel's
  own item models, from Hypixel's public item list), or the very item from your inventory.
- **Coin flip cinematic**: when the helmet rolls, the screen goes black and the HUD steps aside while your own
  player, waist up, holds the drop and flicks a coin. The camera follows it up, catches it on the fist and pushes in on
  the result: a second copy of the item pops out when it doubles, it burns away when it's deleted. The chat line waits
  until the coin lands, and pop-ups and achievements wait until the roll is over. Off in Settings for just the coin
  (or no coin at all).
- **Minimum drop value**: drops worth less than your minimum aren't tracked at all (`/af minprice 500k`, or the
  stepper in Settings). Drops whose price isn't known yet are still counted.
- **Helmet detection**: the HUD only shows while the High Class Archfiend Helmet is on your head, and the session
  timer pauses when you take it off (toggle in Settings).
- **Only the rolled item counts**: when a boss drops several items the helmet rolls just the most valuable one, and
  Archfein counts only what the helmet's own line names, never "RARE DROP!" lines.
- **Your own sounds**: drop `.ogg` or `.wav` files in `config/archfein/sounds/` for doubled, deleted, rare and dye
  rolls (`/af sounds`).
- **Leaderboards and nametags** (optional): you're recognised from your Minecraft login when you join a server
  (Mojang's own check: your password and login token never reach Archfein's server) and your totals are shared. See who doubled and
  lost the most, and show any leaderboard line above your nametag to everyone using the mod.
- **Your name** (`/af` → Name): style your rank and your name separately: any colour (picker, hex code or
  Minecraft's colours), gradients of up to 6 colours with 12 presets, and 10 animations (wave, bounce, colour cycle,
  rainbow, pulse, shine, sparkle, flicker, glitch), previewed live. VIPs show it to everyone with the mod, wherever their name appears: over their head,
  in chat (animated, sender and mentions alike), the tab list and the scoreboard sidebar. Only Eldritt can give VIP.
- **Medal.tv auto-clip**: like Skyblock Overhaul, the mod asks Medal to save a clip of the moment, titled with the
  item and its count, e.g. `JACKPOT! Warden Heart #3 (+38.2M)`.
- **Red-and-black menu** (`/af`): Home, Tracker (sortable per-item table and recent drops), Achievements (with the
  Hall of Fame), Leaders, Name and Settings. Everything eases: hover glows, the tab indicator, toggles, scrolling, page changes.
- Data is saved **per account (UUID)** in `config/archfein/players/<uuid>.json`.

## Commands

| Command | What it does |
| --- | --- |
| `/archfein` or `/af` | Open the menu (`tracker`, `achievements`, `settings` open a page) |
| `/af hud` | Move and resize the HUD |
| `/af toggle` | Show or hide the HUD |
| `/af stats` | Session and all-time totals in chat |
| `/af revalue` | Re-price everything with today's SkyCofl prices |
| `/af prices [refresh]` | SkyCofl status / download the item list again |
| `/af reset session` · `/af reset all` | New session · wipe this account's data (asks twice) |
| `/af medal` · `/af medal key <key>` · `/af medal test` · `/af medal toggle` | Medal auto-clip status, key, test clip, on/off |
| `/af apikey <key>` · `/af apikey clear` | Optional SkyCofl API key (prices work without one) |
| `/af test <chat line>` | Check whether a chat line would be counted (nothing is recorded) |
| `/af minprice <coins>` · `/af minprice off` | Don't track drops worth less than this |
| `/af flipmin <coins>` · `/af flipmin off` | Track cheaper drops without a coin flip |
| `/af coinflip [doubled\|deleted]` | Preview the coin flip |
| `/af sounds` · `/af sounds test <slot>` | Your own sound files: open the folder, try one |
| `/af online [on\|off]` | Leaderboard sharing status, turn it on or off |
| `/af lb [board]` | Show a leaderboard in chat |
| `/af nametag <board\|none>` | The leaderboard line shown above your nametag |

## Medal.tv setup

Medal's local API only accepts requests that carry a developer **public key** (`pub_...`). Request one through
Medal's [developer auto-clipping](https://medal.tv/developer/auto-clipping) form; Medal emails it to you. Then:

```
/af medal key pub_yourKeyHere
/af medal test
```

Medal must be running. The key is stored only in your local `config/archfein/settings.json`. By default only rare
drops are clipped (worth the rare threshold, named rares and dyes); switch to *every drop*, pick doubled/deleted and
the clip length in Settings.

## Editing the coin flip in Blockbench

The whole cinematic is a Blockbench animation. `java tools/CoinAnimation.java` writes `blockbench/coinflip.geo.json`
(a player rig with a coin and a camera marker) and `blockbench/coinflip.animation.json`. Open the geometry in
Blockbench (drop a skin PNG on it), import the animation in the Animate tab and change anything: the arms, the head,
the coin's path and spin, and the camera (its position is what it looks at, rotation x tilts it, scale is zoom).
Export the animation to `config/archfein/coinflip.animation.json` and the game uses it on the next flip, no restart
needed. The coin lands at 2.7 s.

## Building

```
gradlew build            # the jar, in %TEMP%/archfein-build/libs (kept out of OneDrive)
gradlew test             # parser, formatting, achievements, prices, Medal
gradlew compileJava -Pcompat   # compiles the same code against Minecraft 26.3
gradlew runTour          # dev only: screenshots every menu page, then quits
```

The jar is built against 26.2. To make sure it also runs on 26.3, the code avoids every API that differs between the
two. The `-Pcompat` build must produce the same method and field references as the normal one (compare the
`javap -c` output of both class folders).

## Not affiliated

Not affiliated with Hypixel, Mojang, SkyCofl or Medal. Prices from [sky.coflnet.com](https://sky.coflnet.com).

## License

MIT
