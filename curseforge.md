# Страница на CurseForge

Первая публикация — текущая сборка `build/libs/hollowchests-1.0.0.jar`, одним проектом и одним файлом. Публичная
нумерация начинается с 1.0.0; внутренние 1.0.0–1.1.2 до публикации остались только в истории репозитория.

Порядок: Create Project → поля формы (внизу) → Summary и Description → сохранить → Upload File (раздел «Файл»).
Первый файл проходит проверку модераторов CurseForge, обычно от нескольких часов до пары дней; до неё проект не виден.

Название: **Hollow Chests: Cinematic Storage** · slug `hollow-chests` · mod id `hollowchests`
Категории: Storage (основная), Cosmetic, Utility & QoL · Client · NeoForge, Forge, Fabric

## Summary (короткая строка под названием)

Chests, barrels, shulker boxes, ender chests and other mods' chests open right in the world: look into the real, hollow box and move loose, physical items by hand. Works on any server.

## Description

**No more chest window.** Right-click a chest and the camera leans in over it. The chest is really hollow, your items lie
loose on its floor, lit by the world around, and your own arm reaches for them.

![Opening a chest](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/chest.gif)

### What you get

- **A real box, not a picture.** The chest in the world opens and you look into it: no screen, no slots grid.
- **Loose, physical items.** Every item is a rigid body with its own shape: a pickaxe is a handle and a head, a sword
  a blade and a guard. They lie on each other and against the walls the way they fell. Pull one out from under a heap
  and the heap slumps instead of flying apart. A full chest looks full.

![Loose, physical items](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/physics.gif)

- **Turn it in your hand.** Hold R (rebindable) and move the mouse: the carried item turns in place. Click, and it is
  put down just as you hold it. Stand your swords and pickaxes against the wall, and take them out one by one. An item
  you take is held just as it lay; a tap of R straightens it.
- **The chest remembers.** Close it, open it, restart the game: everything lies and stands where you left it. With the
  mod on the server, the server keeps it: the next player to open the chest finds it as you left it, also after a restart.

![Tools stood against the wall](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/turn.gif)

- **Others see you rummage** *(with the mod on the server too)*. Players nearby see you lean over the chest and reach in, your items
  lying in it and the one you carry moving. What is in your ender chest stays yours: they see only what you hold.

![Another player at a chest](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/together.gif)

- **Lift it with the wheel.** The mouse wheel raises or lowers the item in your hand: lifted, it passes over the
  others instead of pushing them, and comes down right on top of the one you choose.
- **Throw it in.** A quick swing with a click throws the carried item. It tumbles, lands in the chest and takes the
  nearest free slot. Thrown over the edge, it drops into the world.
- **Your own arms.** The player's arm, with your skin, reaches for the item under the cursor and holds what you took;
  the other hand lifts the lid by its edge, holds it open and lowers it again as you leave.
- **Light matters.** It is darker inside than outside. A torch or a lantern in either hand is raised over the chest and
  lights its contents, flickering. Glowing items (glowstone, a torch, a sea lantern) light the chest around them too.
- **You hear it.** Items that fall and knock against each other make their own block's sound.
- **Sort and find.** Ctrl+G lays the items out in rows by kind (the slots stay as they are). Ctrl+F: type to find
  items, the rest go dim. All keys can be changed in Controls.

![A torch over the chest](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/light.gif)

- **Items look like things.** Flat items lie flat, tools and weapons are larger, blocks stand as cubes, armor is
  the full model as worn, a shield lies whole.
- **Every vanilla click works.** Take, split, spread by dragging, shift-click, number keys, double click, Q. What moves
  without your hand flies to its place.
- **Your inventory is a drawer** at the bottom: the hotbar stays in sight, the rest slides out when you point at it.

### Storages

- Chest, trapped chest, double chest (one long box, seen straight, slantwise or along it, as you come to it)
- Ender chest: its floor is the starry void of the End
- Barrel: its lid swings open on its hinge, opposite the handle; standing, it opens at the top, lying on its side, at its lid's end
- With something on top (an experiment, can be turned off): under a chest, a slab or stairs the camera leans in at the front; a barrel in a stack opens at a side, as a cupboard
- Shulker box (lid up): your hands lift its lid straight up and hold it there; broken and put down elsewhere, it keeps the way you laid it out
- **Other mods' chests and barrels** built on the vanilla ones: Quark, Lootr, More Chest Variants and the like
- **Iron Chests**: up to 108 slots, the items smaller the more room there is; the crystal chest shows its items
  through its glass even shut

![All the storages](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/storages.gif)

![Other mods' chests: Quark, More Chest Variants, Iron Chests](https://raw.githubusercontent.com/kiragit01/hollow-chests/main/docs/mods.gif)

### Good to know

- **Works on any server.** The server sees the ordinary chest menu, so nothing is needed there. Put the mod on the server as
  well, and players who have it see each other at their chests and find chests laid out as others left them; players
  without it can still join.
- **The classic screen when you want it:** press Tab in an open chest (and Tab again to go back), or sneak while opening it. Both keys can be changed in Controls; with a key of your own set there, sneaking is left alone.
- Where the camera finds no way to look into the storage (a chest walled in, a shulker box on a wall or ceiling),
  the vanilla screen opens instead.
- **Shaders:** works with Iris shader packs.
- **FPS mods that draw chests as plain blocks** (Enhanced Block Entities, Legendary Block Entities, Better Block Entities, FastChest and their ports): the open chest is still the 3D one.
- **Other mods' chests:** a chest of another mod opens in the world when the mod can find its box; otherwise it keeps its
  own screen.
- **Loaders:** NeoForge, Forge and Fabric (needs Fabric API); see the files for game versions.
- **Settings** (Mods → Hollow Chests → Config on NeoForge; the file in `config/` on Forge and Fabric): physics on/off, show or hide the arm, hold the item you take as it lay or
  straighten it, light from glowing items, the barrel's lid, looking under what is on top, a lower floor for more room, the camera's distance, key hints, item size, and separate sizes for tools, armor and blocks; keep the usual screen for chests, ender
  chests, barrels, shulker boxes or other mods' storages, or for single blocks or whole mods by name.

### About

Made in the spirit of Cinematic Interactions. This is a standalone mod: it needs no other mod and is not an addon.

## Гифки

Лежат в `docs/`, снимаются сами: `gradlew runDemo -Pchest3d_demo_exit=true -Pchest3d_shaders=true -Pchest3d_film=physics,turn,light,storages,mods` (`mods`: Quark, More Chest Variants и Iron Chests в `run-demo/mods`)
(фильмы в `run-demo/film`), два игрока — `tools/together.sh` (`run-bob/film`). Сцены: `DemoFilms.java`.

## Поля формы

- Class: **Mods**
- Main category: **Storage**
- Additional categories: **Cosmetic**, **Utility & QoL**
- Allow Comments: включить (другого места для отзывов и багов у проекта пока нет)
- Unlisted project: не включать (иначе мода не будет в поиске); включить стоит только на время, пока страница не готова
- Social Links: пропустить, если нет своего Discord; репозиторий `kiragit01/hollow-chests` приватный — ссылку на него
  ставить, только если сделать его публичным
- Иконка: `icon.png` в корне проекта (512×512); её копия 256×256 вшита в jar как логотип (`src/main/resources/hollowchests.png`). Пересобрать: `gradlew runDemo -Pchest3d_demo_exit=true -Pchest3d_icon=true`,
  затем `python tools/make_icon.py run-demo/screenshots/icon.png icon.png`
- Лицензия: **MIT** (файл `LICENSE` в корне проекта, он же лежит в jar)

## Файл (Upload File)

Файлы загружает `python tools/publish.py`: берёт собранные jar, ченчлог из `CHANGELOG.md`, показывает, что и куда пойдёт, и ждёт
«да». `--check` только показывает. Ниже те же поля для загрузки руками. Текст страницы через API не меняется.

- File: `build/libs/hollowchests-1.0.0.jar`
- Display Name: `Hollow Chests 1.0.0` (по умолчанию подставится имя файла — тоже годится)
- Release Type: **Release**
- Game Versions: **1.21.1**; Mod Loader: **NeoForge**; Environment: **Client** и **Server** (на сервере не обязателен); Java: **21**
- Related Projects: ничего; у файлов для Fabric — **Fabric API**, Required Dependency

Файлы 1.3.0 (каждый грузится отдельно, Environment и Changelog у всех одни):

| Файл | Game Version | Mod Loader | Java |
|---|---|---|---|
| `build/libs/hollowchests-1.3.0.jar` | 1.21.1 | NeoForge | 21 |
| `ports/fabric-1.21.1/build/libs/hollowchests-fabric-1.21.1-1.3.0.jar` | 1.21.1 | Fabric | 21 |
| `ports/forge-1.20.1/build/libs/hollowchests-forge-1.20.1-1.3.0.jar` | 1.20.1 | Forge | 17 |
| `ports/fabric-1.20.1/build/libs/hollowchests-fabric-1.20.1-1.3.0.jar` | 1.20.1 | Fabric | 17 |
| `ports/neoforge-26.4/build/libs/hollowchests-neoforge-26.4-1.3.0.jar` | 26.4 | NeoForge | 25 |
| `ports/fabric-26.4/build/libs/hollowchests-fabric-26.4-1.3.0.jar` | 26.4 | Fabric | 25 |

- Changelog: раздел версии в `CHANGELOG.md`
