# Fetch!

## Setup

For setup instructions, please see the [Fabric Documentation page](https://docs.fabricmc.net/develop/getting-started/creating-a-project#setting-up) related to the IDE that you are using.

## License

This template is available under the CC0 license. Feel free to learn from it and incorporate it in your own projects.

## Recipes tab

Click the crafting table tab (in the Fetch screen or the inventory side panel) to browse every craftable item,
sorted into one tab per recipe type: crafting table, furnace, blast furnace, smoker, campfire, stonecutter,
smithing table, and any station added by other mods. Click an item to plan it: the right-hand panel lists the
crafting steps grouped by recipe type plus the base materials to gather, and every item involved is selected so
containers holding it are highlighted. Items that are missing but craftable are expanded recursively.

Recipes are read on the server through the vanilla recipe display API, so any mod that exposes recipe displays
shows up automatically (no JEI/REI/EMI required). Fetch must be installed on the server (or play single player).
