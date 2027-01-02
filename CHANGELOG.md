# Changelog

## 1.3.2

- The key hints are at the bottom left now, with all the keys, and only for the first 30 seconds of looking into chests: then they hide for good. Setting "Key hints" brings them back.
- Tab goes back too: from the classic chest screen to the chest in the world, however the classic one was opened.
- A chest under another chest, a slab or stairs opens in the world too: the hand lifts the lid, the camera leans in at the front, and the head turns a little after the mouse. Its floor is lower then, for more room (setting "Deeper chest under a block").
- A barrel with its lid blocked (in a stack of barrels, or lid to a wall) opens at a side, as a cupboard. An experiment, as the chests under something: setting "Look under what is on top" turns both off.
- Setting "Camera distance": the camera nearer to an open chest, or farther. Near, it moves a little after the mouse, for the chest's edges. A double chest has its own, and is seen from nearer now (0.7; 1 is as it was).
- Setting "Deeper chests everywhere": the lower floor for every chest and barrel, not only under a block. Off by default.
- A double chest is seen straight when you come to it from its front, slantwise from a little to the side, along it from its end.
- Under a corner of stairs the camera is a little lower: their edge hid a part of the chest.
- A shulker box keeps the way you laid it out when you break it and put it down, elsewhere or at the same place: you see it as you saw it last, whichever side you come from. It went by the place before.
- Fixed: at a shulker box in a row of them the camera went straight in, then back and in again from the side. It goes to its place at once.
- Fixed: an item put down on a heap beside the wall could stay lying half over the wall, and lay elsewhere the next time you opened the chest.
- Fixed: on servers without the mod some items of a chest you had laid out could fall over as you opened it, now and then.
- Fixed: a shulker box's walls: pointed at, the item was not put down or went through them, and the hand jumped to the lid. Now the item lies down by that wall.
- Fixed: with half of a double chest broken, what had lain over there hung beyond the wall of the other half. It comes back inside. Each half keeps its own layout, also when it gets another half.
- Fixed: items dealt out by dragging (with the middle button in creative mode too) came to lie in each other. Now they lie side by side.
- Fixed: with Punchy! the click that opens a chest played the use of what is in the hand (flint and steel, a bucket), and went on with it once the chest was shut.
- Somebody puts a block on the chest you have open: the camera goes in under it, to a barrel's side, or the classic screen comes, where there is no way to look in. It was left staring at the block.
- The key hints have the Latin letters also while the keyboard is in another layout.
- The keys' names in Controls are short now: they ran under the buttons.
- All keys can be changed in Controls, the search's too, and Ctrl is no longer a must: set your own key for the search or the sorting, and it works by itself. (A key you had set for the sorting is to be set once more.)
- Fixed: with yyz's backpack installed every chest, barrel and shulker box opened in the plain screen only. So with any mod that puts slots of its own into a chest's menu.

## 1.3.1

- Tab in an open chest switches to the classic chest screen; the chest stays open, with what you hold. The key can be changed.
- A key to hold while opening a chest for the classic screen can be set in Controls (Z, say). Once it is set, sneaking opens the chest in the world like any other click; not set, sneaking gives the classic screen as before.
- The mod's own test code is no longer in the files.

## 1.3.0

- The hand lifts the lid: it comes to a chest's front edge, opens it and holds it; shutting, it takes it down again. A double chest opened from its right end is opened by the right hand.
- A barrel's lid swings open on its hinge, opposite the handle its texture has, lifted by the hand (setting "Barrel lid").
- Items falling and knocking in the chest are heard, each by its own sound.
- Ctrl+G lays the chest's items out in rows by kind; only how they lie, the slots stay. The key can be changed.
- Ctrl+F: type to find items in the chest: the rest go dim. Esc lets go.
- Items that give light (a torch, glowstone, a sea lantern) light the open chest around them, also in the hand (setting "Light from the items").
- A torch or lantern in the hand is held upright.
- On Minecraft 26.4 other mods' chests open in the world too: Lootr's, Upgraded Iron Chests' and the like. Storages of more than 108 slots keep their own screen.
- Fixed: with mods that draw chests as plain blocks for more FPS (Enhanced Block Entities, Legendary Block Entities, FastChest and their ports) an open chest was black, without its items and the hand, or got the plain screen.
- Fixed: opened from the side, a hand holding the lid jumped across the chest for a moment.
- Fixed: in Lootr's chests, and others of their own kind, the items showed only after a second.
- Fixed: an open shulker box had see-through gaps: at the ends of its side teeth, and in the lifted lid's notches.
- A barrel on its side is seen from lower and nearer: its back wall and what lies by it in sight.
- Fixed: under Photon and BSL the light spot under the pointed item was bright and solid; now it lights what is under it.
- Fixed: Lootr's chest and barrel, open, were drawn gold (as not yet opened) while the rest of them was not: they flickered.

## 1.2.0

- Chests and barrels of other mods open in the world too, when they are built on the vanilla ones (Quark, Lootr, More Chest Variants and the like). The rest keep their own screen.
- The shulker box opens its own way: the hands lift its lid straight up and hold it there, one lets go to take an item. Its walls have the teeth the game's has.
- Iron Chests' chests open in the world: their items a little smaller in the iron and gold ones, more so in the diamond, crystal and obsidian ones, spread over the whole floor. Their layouts are kept by the server too.
- The crystal chest, and other mods' chests of glass, look into their own glass inside, a lower floor; shut, they show the items as you left them.
- Settings to keep the usual screen for chests, ender chests, barrels, shulker boxes or other mods' storages, and for blocks or mods by name ("excluded").
- Fixed: Lootr's chests showed a black hole when opened.
- Fixed: on 26.4 a barrel was gone for a moment after it was shut.
- On a server with the mod, the way you laid out a chest is kept by the server: other players see it the same, also after a restart.
- The free hand, and the one with a torch, hold the open lid at its top, off the inventory; the arm reaching in goes over the wall instead of through it (opened from the side, a double chest).

## 1.1.1

- Now for Forge 1.20.1, Fabric 1.20.1, 1.21.1 and 26.4, and NeoForge 26.4 as well.
- Fixed: the game crashed at a chest with Entity Model Features and a resource pack that changes the chest model (Fresh Animations extensions).
- Fixed: with Punchy! its hands were drawn over the open chest next to the mod's own.
- Fixed: with Punchy! Moves a chest opened in third person was out of view.
- Fixed: the light spot under an item was cut off at the middle of a double chest.

## 1.1.0

- Players see each other rummage in their chests: the open chest with its items, the arm reaching in, the item being moved. Needs the mod on the server too; without it everything works as before.
- An item you take is held just as it lies now. It used to snap back to a straight pose, often the one it was put down in. A tap of the turn key (R) straightens it; the old way is a setting.

## 1.0.0

First release.
