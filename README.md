# Easy Enchantment Library

![Project icon](docs/icon.png)

A searchable enchantment library with a vanilla-style interface. Store enchantments from books or equipment, split and combine their levels, then withdraw books or apply several enchantments at once.

[CurseForge](https://www.curseforge.com/minecraft/mc-mods/easy-enchantment-library) · [Issues](https://github.com/lingmu0/easy-enchantment-library/issues)

## Versions

| Minecraft | Loader | Java | Source branch |
| --- | --- | --- | --- |
| 1.20.1 | Forge 47.4.23+ | 17 | [mc-1.20.1](https://github.com/lingmu0/easy-enchantment-library/tree/mc-1.20.1) |
| 1.21.1 | NeoForge 21.1.233+ | 21 | [mc-1.21.1](https://github.com/lingmu0/easy-enchantment-library/tree/mc-1.21.1) |
| 26.1.2 | NeoForge 26.1.2.107+ | 25 | [mc-26.1.2](https://github.com/lingmu0/easy-enchantment-library/tree/mc-26.1.2) |

Install the matching JAR in `mods` on both the client and server. Version 1.2.0 requires both sides to update together so that players see the configured fees. Just Enough Characters (JECh) is optional and only needed on the client for pinyin search. There are no other required mod dependencies. Replace an older JAR when updating; the mod ID remains `enchantment_library`.

## Using the library

Craft and place the library, then right-click it. The recipe uses two bookshelves, one gold ingot, five obsidian and one enchanting table:

```text
Bookshelf   Gold ingot       Bookshelf
Obsidian    Enchanting table Obsidian
Obsidian    Obsidian         Obsidian
```

- **Store:** Put an enchanted book or equipment in the top slot and click Store. Its stored enchantments, including curses, become library points. The output returns a plain book or the equipment with its enchantments removed, preserving durability, names and other item data.
- **Take books:** Put a plain book in the middle slot. Select one or more enchantments, set each row's level slider, then click Take book. All selected enchantments go into one book.
- **Enchant equipment:** Put equipment in the middle slot, select enchantments and levels, then click Apply all. By default, the list filters to enchantments compatible with that item and greys out entries that conflict with already selected or existing enchantments. Suitability, compatibility and available points are checked for the whole selection before anything is consumed. Successful equipment stays in the middle slot. Upgrades charge only the point difference; unchanged levels are free.
- **Split and combine:** Level I costs 1 point, II costs 2, III costs 4, IV costs 8 and V costs 16. A level V book can become sixteen level I books, and sixteen level I books can become a level V book. There is no level-unlock requirement.
- **Dynamic levels:** The library reads each enchantment's runtime `getMaxLevel()` rather than a hardcoded vanilla level table. Mods that change those limits through the game's enchantment API are respected. Equipment suitability and mutually exclusive enchantments still follow the game and loader APIs.
- **Search and select:** Search localized names or registry IDs using multiple terms. Selections and slider levels survive filtering and scrolling. Hover the selected count to inspect hidden selections, or use Clear to deselect everything.
- **Keep your collection:** Breaking and placing the library preserves stored points and slot contents. Points for temporarily absent enchantments remain stored by registry ID. Reducing a level limit does not delete existing points.

Each row has its own slider and checkbox. Dragging a slider selects the row; arrow keys adjust by one level, Shift adjusts by five, and Home/End select the endpoints. The frame, slots and widgets use vanilla assets, and book previews have normal Minecraft item tooltips.

![Library interface](docs/media/enchantment-library-interface.png)

The screenshot shows Minecraft 1.21.1. All versions use the same interface layout.

## Configuring operation fees

After opening a world once, stop the server or exit the world and edit `enchantment_library-server.toml`. On Forge 1.20.1 it is in the world's `serverconfig` folder. On NeoForge, look in the instance's `config` folder, or in the world's `serverconfig` folder if you added a per-world override. Reopen the world or restart the server to load the changes.

```toml
[store]
item = "minecraft:lapis_lazuli"
itemCount = 2
experienceLevels = 0

[withdraw]
item = "minecraft:lapis_lazuli"
itemCount = 0
experienceLevels = 1

[enchant]
item = "minecraft:lapis_lazuli"
itemCount = 3
experienceLevels = 2

[filter]
filter_by_target_item = true
conflicting_enchantments = "GREY_OUT"
```

This example charges only items to store, only experience levels to withdraw, and both to enchant. Set both numbers to zero for no extra charge (the default). Fees are per successful operation, even with multiple selected enchantments. Items come from the main inventory and hotbar. Creative players are exempt from extra fees. An unknown item ID with a nonzero count blocks the operation. The normal enchantment point and plain book costs still apply. Hover an action button to see its extra fee.

Under `[filter]`:

- `filter_by_target_item` (default `true`): When equipment or a tool is placed in the target slot, show only enchantments that can be applied to it (`Enchantment#canEnchant` / `supported_items`). Plain books and empty slots always show all stored enchantments. Set to `false` to always show the full list.
- `conflicting_enchantments` (default `"GREY_OUT"`): Controls enchantments that conflict with already selected enchantments or enchantments already on the target equipment. Options are `"NONE"`, `"GREY_OUT"` (dim and disable conflicting rows with conflict tooltips), or `"HIDE"`.

## Pinyin search

With the matching **Just Enough Characters (JECh)** version installed, search calls its `Match.contains(String, CharSequence)` API and follows JECh's pinyin, initials, double-pinyin and fuzzy settings. Without JECh, localized names and registry-ID searches work normally.

## Building

Check out the branch for your target Minecraft version and set `JAVA_HOME` to Java 17 for Forge 1.20.1, Java 21 for NeoForge 1.21.1, or Java 25 for NeoForge 26.1.2:

```powershell
.\gradlew.bat build
python .\tools\validate_artifact.py
```

Build output is in `build/libs`. Install the main JAR; `-sources.jar` is for development. Resources can be regenerated with `python tools/generate_resources.py`.

`build` includes 20,062 ledger checks, 27 batch-operation checks and JSON/NBT storage codec checks (including the 26.1.2 ValueInput/ValueOutput and previous block storage formats), without launching Minecraft. The artifact validator checks resources, translations, metadata, Java bytecode and client/server code isolation; Forge artifacts are also checked for reobfuscation. GUI behavior, multiplayer interaction and JECh integration still need in-game verification. Storage uses arbitrary-precision points with a 4096-bit serialization bound.

## 中文

附魔图书馆支持存取附魔书、提取装备附魔并返还无附魔装备，也可直接给装备批量附魔。每条附魔都有独立等级滑条和多选框，取书时可将全部选项写入同一本书。

I 级为 1 点，每升一级点数翻倍；高等级可拆成低等级，低等级可合成高等级。最高等级读取运行时附魔 API，兼容通过该 API 修改上限的模组；应用装备时仍检查适用范围和附魔互斥。安装对应版本的 JECh 后支持拼音搜索。拆除图书馆保留全部储量及槽位物品。

客户端和服务端均需安装对应版本，JECh 仅客户端可选。构建与自动检查已通过；界面、多人与拼音兼容仍待实机验证。

配置文件为 `enchantment_library-server.toml`。`[store]`、`[withdraw]`、`[enchant]` 分别对应存入、取书和装备附魔。`item` 填物品 ID，`itemCount` 和 `experienceLevels` 分别设置物品数量和经验等级，填 0 可关闭该项。费用按成功次数收取，批量操作只收一次。`[filter]` 中的 `filter_by_target_item`（默认 `true`）在目标槽放入装备时仅显示兼容附魔，`conflicting_enchantments`（默认 `"GREY_OUT"`，可选 `"NONE"`、`"GREY_OUT"`、`"HIDE"`）控制与已选或装备已有附魔冲突的条目显示方式。配置修改后重新进世界或重启服务器。

## License and artwork

Code: [MIT](LICENSE). The project icon was generated with OpenAI ImageGen; details and the exact prompt are in [docs/artwork.md](docs/artwork.md). Minecraft textures are referenced from the installed game and are not redistributed. This is an independent project inspired by the enchantment-library concept, with no dependency on Apotheosis.
