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
is a grid of slots, one per picked item. Hover a slot for a tooltip with the item name and, below it, the recipe type icon (crafting table, furnace, any
station from other mods) next to the recipe laid out as a pattern, like JEI: shaped recipes keep their shape. Every
ingredient sits in a slot whose background shows if you have enough (green), are short but can craft it (orange) or
are short and cannot craft it (red), with the amount per slot in the corner. Slots that accept several items (all
planks, for example) cycle through them, and when the item has several recipes (other recipe types, or other ways
in the same type) the tooltip cycles through them with a "1/3" counter. Furnace fuel is never shown as a material
and never selected.
Left click opens JEI's recipes for it (Shift+click: uses),
Ctrl+click unselects it, and scrolling over it changes the quantity. "Clear" unselects everything.
When an item can be made several ways the way that suits what you own is the one listed; every other way, and every
item an ingredient slot accepts, is still selected so containers holding them are highlighted. JEI is optional:
without it the Selected tab still works, clicking just does nothing. In recipe mode the crafting table tab turns
into a magnifying-glass "Fetch" tab that switches back to normal item search.

### Choosing which recipe to use

When an item has more than one recipe, clicking it in the recipe tabs opens a small "Choose recipes" popup with one row
per recipe type. Hover a row for the recipe pattern (the same tooltip as the Selected tab), left click rows to pick one
or several recipes of that item, then press Done: the item is selected and only the materials of the picked recipes are
selected and highlighted. Picking nothing and pressing Done keeps the automatic choice. Items with a single recipe are
selected right away as before. To change the choice later, Shift+click the item (in the Selected tab or in the recipe
tabs) to reopen the popup with its current picks. Pinned items show a gold corner in the Selected tab and their tooltip
only cycles through the picked recipes. Click outside the popup or press Esc to close it without saving; Ctrl+click in the
Selected tab (or clicking a selected item in the recipe tabs) still unselects the item.

Recipes are read on the server through the vanilla recipe display API, so any mod that exposes recipe displays
shows up automatically (no JEI/REI/EMI required). Fetch must be installed on the server (or play single player).
