# Страница на CurseForge

Первая публикация — текущая сборка `build/libs/hollowchests-1.0.0.jar`, одним проектом и одним файлом. Публичная
нумерация начинается с 1.0.0; внутренние 1.0.0–1.1.2 до публикации остались только в истории репозитория.

Порядок: Create Project → поля формы (внизу) → Summary и Description → сохранить → Upload File (раздел «Файл»).
Первый файл проходит проверку модераторов CurseForge, обычно от нескольких часов до пары дней; до неё проект не виден.

Название: **Hollow Chests: Cinematic Storage** · slug `hollow-chests` · mod id `hollowchests`
Категории: Storage (основная), Cosmetic, Utility & QoL · Client · NeoForge 1.21.1

## Summary (короткая строка под названием)

Chests, barrels, shulker boxes and ender chests open right in the world: look into the real, hollow box and move loose, physical items by hand. Client-side.

## Description

**No more chest window.** Right-click a chest and the camera leans in over it. The chest is really hollow, your items lie
loose on its floor, lit by the world around, and your own arm reaches for them.

*(гифка 1: подойти, открыть, взять, закрыть)*

### What you get

- **A real box, not a picture.** The chest in the world opens and you look into it: no screen, no slots grid.
- **Loose, physical items.** Every item is a rigid body with its own shape: a pickaxe is a handle and a head, a sword
  a blade and a guard. They lie on each other and against the walls the way they fell. Pull one out from under a heap
  and the heap slumps instead of flying apart. A full chest looks full.
- **Turn it in your hand.** Hold R (rebindable) and move the mouse: the carried item turns in place. Click, and it is
  put down just as you hold it. Stand your swords and pickaxes against the wall, and take them out one by one. An item
  you take straightens in your hand, so you always turn it from a clean angle; a tap of R straightens it again.
- **The chest remembers.** Close it, open it, restart the game: everything lies and stands where you left it.
- **Lift it with the wheel.** The mouse wheel raises or lowers the item in your hand: lifted, it passes over the
  others instead of pushing them, and comes down right on top of the one you choose.
- **Throw it in.** A quick swing with a click throws the carried item. It tumbles, lands in the chest and takes the
  nearest free slot. Thrown over the edge, it drops into the world.
- **Your own arm.** The player's arm, with your skin, reaches for the item under the cursor and holds what you took.
- **Light matters.** It is darker inside than outside. A torch or a lantern in either hand is raised over the chest and
  lights its contents, flickering.
- **Items look like things.** Flat items lie flat, tools and weapons are larger, blocks stand as cubes, armor is
  the full model as worn, a shield lies whole.
- **Every vanilla click works.** Take, split, spread by dragging, shift-click, number keys, double click, Q. What moves
  without your hand flies to its place.
- **Your inventory is a drawer** at the bottom: the hotbar stays in sight, the rest slides out when you point at it.

*(гифка 2: физика; гифка 3: факел в темноте)*

### Storages

- Chest, trapped chest, double chest (one long box)
- Ender chest: its floor is the starry void of the End
- Barrel: standing, it opens at the top; lying on its side, you look into it from its lid's end
- Shulker box (lid up): the lid swings back

*(гифка 4: все хранилища подряд)*

### Good to know

- **Client-side only.** The server sees the ordinary chest menu, so nothing is needed on the server.
- **Sneak while opening** for the plain vanilla screen.
- Where the camera finds no way to look into the storage (a chest walled in, a shulker box on a wall or ceiling),
  the vanilla screen opens instead.
- **Shaders:** works with Iris shader packs.
- **Settings** (Mods → Hollow Chests → Config): physics on/off, show or hide the arm, straighten the item you take or
  hold it as it lay, item size, and separate sizes for tools, armor and blocks.

### About

Made in the spirit of Cinematic Interactions. This is a standalone mod: it needs no other mod and is not an addon.

## Гифки: что снять

Каждая 5–8 секунд, без HUD-мусора (F1 не нужен: мод сам прячет HUD в сундуке), днём, на ровном месте, размер предметов по умолчанию.

1. **Обложка.** Подойти к сундуку с разным добром (алмазы, меч, яблоки, блоки, броня), открыть, навести на пару предметов, взять алмазы, положить, закрыть. Она же — первая картинка страницы.
2. **Физика.** Взятым блоком растолкать предметы; бросить меч взмахом в дальний угол; бросить за борт — предмет выпадает в мир.
3. **Свет.** Ночь или тёмная комната, сундук почти не видно; взять факел в левую руку, открыть — содержимое освещено, мерцает. Потом то же с фонарём.
4. **Хранилища.** Склейка по 2 секунды: двойной сундук, эндер-сундук, бочка стоя, бочка на боку, шалкер.
5. **Полный сундук.** Открыть забитый доверху: куча, красная подпись «27 / 27, full».
6. **Клики.** Раскидать стопку протяжкой ЛКМ, собрать двойным кликом (предметы слетаются в руку), shift-клик — предмет улетает в шторку инвентаря.
7. **Шейдеры.** Та же обложка с Complementary: тени и свет внутри сундука.
8. **Настройки** (не обязательно): размер 1.0 → 1.5 → 2.2 на одном сундуке; рука скрыта.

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

- File: `build/libs/hollowchests-1.0.0.jar`
- Display Name: `Hollow Chests 1.0.0` (по умолчанию подставится имя файла — тоже годится)
- Release Type: **Release**
- Game Versions: **1.21.1**; Mod Loader: **NeoForge**; Environment: **Client**; Java: **21**
- Related Projects: ничего (мод ни от чего не зависит)
- Changelog:

```
First release.
```
