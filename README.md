# Fetch!

## Setup

For setup instructions, please see the [Fabric Documentation page](https://docs.fabricmc.net/develop/getting-started/creating-a-project#setting-up) related to the IDE that you are using.

## License

This template is available under the CC0 license. Feel free to learn from it and incorporate it in your own projects.

## Recipes tab

Click the crafting table tab in the inventory side panel (survival or creative) to switch the panel into recipe mode and browse every craftable item,
sorted into one tab per recipe type: crafting table, furnace, blast furnace, smoker, campfire, stonecutter,
smithing table, and any station added by other mods. Click an item to plan it: the item and everything needed to craft it is selected, and anything that is missing (and craftable) is expanded
recursively into the materials for that, so containers holding any of them are highlighted. The Selected tab (first tab)
groups this per picked item as a tree: the item, its materials, and below each missing material the materials to craft
it. Red slots are missing and cannot be crafted, orange slots are crafted from the materials listed beneath them.
When an item can be made several ways (sugar from honey bottles or from sugar cane) the way that suits what you own
comes first and every other way follows under an "or" row; every item an ingredient slot accepts is selected too.
Each branch has a +/- toggle to fold it, and "Fold" / "Unfold" in the header folds every branch at once.
Click an item there to open JEI's recipes for it (Shift+click: uses); the small x removes a picked item. JEI is
optional: without it the Selected tab still works, clicking just does nothing. In recipe mode the crafting table tab turns into a magnifying-glass "Fetch" tab that
switches back to normal item search. Items that are missing but craftable are expanded recursively.

Recipes are read on the server through the vanilla recipe display API, so any mod that exposes recipe displays
shows up automatically (no JEI/REI/EMI required). Fetch must be installed on the server (or play single player).
