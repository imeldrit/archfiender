# Archfiender

A Fabric mod for **Hypixel SkyBlock** that tracks every drop your **High Class Archfiend Helmet** doubles or deletes.

The helmet's *Double or Nothing* ability gives mob drops, dyes, Dungeon and Kuudra chest items, Frozen Corpses and
Experimentation Table rewards a 50% chance to be **DOUBLED** and a 50% chance to be **DELETED**. Archfiender keeps
score: what you won, what you lost, and what it was all worth.

One jar runs on **Minecraft 26.2 and 26.3** (Fabric Loader 0.20.1+, Fabric API, Java 25).

## Features

- **Movable, resizable HUD**: doubled and deleted counts with their coins, net profit, a luck bar and your latest
  drops. Drag it anywhere, scroll or drag its corner to resize (`/af hud`). Shows this session or all time.
- **Chat tracking**: reads Hypixel's own lines:
  - `WOMP WOMP! Your High Class Archfiend Helmet just DELETED a <item>!`
  - `JACKPOT! Your High Class Archfiend Helmet just DOUBLED a <item>!`
  - the dye announcement `WOW! <player> found a <dye>!` / `An <adjective> 1/<chance> (<percentage>) chance! (+# Magic Find)` /
    `Tragically|Miraculously, this item was DELETED|DOUBLED by their High Class Archfiend Helmet!`. Dyes only count
    when `<player>` is you: the name is looked up in the tab list and its **UUID** compared with yours.
  - Lines must start the message, so players typing the same words in chat can't fake a drop.
- **SkyCofl profit tracker**: every drop is priced on [SkyCofl](https://sky.coflnet.com) (bazaar and auction
  house) at the moment it happens. Choose sell value or buy price; re-value everything at today's prices any time.
- **Achievements**: 37 of them, from *Jackpot!* to *Generational Trauma*: streaks, counts, net profit, and a pair
  (doubled/deleted) for each of Shattered Locket, Warden Heart, Judgement Core, End Stone Idol, Overflux Capacitor,
  Scythe Blade and Necron's Handle. Found dyes, the rarest drops of all, get their own top tier: **Divine**
  (dyes you can buy, like Pure Black, Pure White, Bingo Blue and Chocolate, don't count; the list is `purchasableDyes`
  in `config/archfiender/settings.json`). Drops worth your
  **rare threshold** (30M by default, adjustable) unlock *High Roller* / *Heartbreaker* and go into the **Hall of Fame**.
- **Medal.tv auto-clip**: like Skyblock Overhaul, the mod asks Medal to save a clip of the moment, titled with the
  item and its count, e.g. `JACKPOT! Warden Heart #3 (+38.2M)`.
- **Red-and-black menu** (`/af`): Home, Tracker (sortable per-item table and recent drops), Achievements (with the
  Hall of Fame) and Settings. Everything eases: hover glows, the tab indicator, toggles, scrolling, page changes.
- Data is saved **per account (UUID)** in `config/archfiender/players/<uuid>.json`.

## Commands

| Command | What it does |
| --- | --- |
| `/archfiender` or `/af` | Open the menu (`tracker`, `achievements`, `settings` open a page) |
| `/af hud` | Move and resize the HUD |
| `/af toggle` | Show or hide the HUD |
| `/af stats` | Session and all-time totals in chat |
| `/af revalue` | Re-price everything with today's SkyCofl prices |
| `/af prices [refresh]` | SkyCofl status / download the item list again |
| `/af reset session` · `/af reset all` | New session · wipe this account's data (asks twice) |
| `/af medal` · `/af medal key <key>` · `/af medal test` · `/af medal toggle` | Medal auto-clip status, key, test clip, on/off |
| `/af apikey <key>` · `/af apikey clear` | Optional SkyCofl API key (prices work without one) |
| `/af test <chat line>` | Check whether a chat line would be counted (nothing is recorded) |

## Medal.tv setup

Medal's local API only accepts requests that carry a developer **public key** (`pub_...`). Request one through
Medal's [developer auto-clipping](https://medal.tv/developer/auto-clipping) form; Medal emails it to you. Then:

```
/af medal key pub_yourKeyHere
/af medal test
```

Medal must be running. The key is stored only in your local `config/archfiender/settings.json`. By default only rare
drops are clipped (worth the rare threshold, named rares and dyes); switch to *every drop*, pick doubled/deleted and
the clip length in Settings.

## Building

```
gradlew build            # the jar, in %TEMP%/archfiender-build/libs (kept out of OneDrive)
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
