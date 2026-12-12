-- Forever-scoped API adapters; shared source remains unchanged.
local CreateFrame = WoWImitoForever.CreateFrame or CreateFrame
local GetAddOnInfo = WoWImitoForever.GetAddOnInfo or GetAddOnInfo
local GetNumAddOns = WoWImitoForever.GetNumAddOns or GetNumAddOns
local IsAddOnLoaded = WoWImitoForever.IsAddOnLoaded or IsAddOnLoaded
local LoadAddOn = WoWImitoForever.LoadAddOn or LoadAddOn
local EnableAddOn = WoWImitoForever.EnableAddOn or EnableAddOn
local DisableAddOn = WoWImitoForever.DisableAddOn or DisableAddOn
local GetContainerItemInfo = WoWImitoForever.GetContainerItemInfo or GetContainerItemInfo
local GetContainerItemLink = WoWImitoForever.GetContainerItemLink or GetContainerItemLink
local GetContainerNumSlots = WoWImitoForever.GetContainerNumSlots or GetContainerNumSlots
local GetContainerItemCooldown = WoWImitoForever.GetContainerItemCooldown or GetContainerItemCooldown
local PickupContainerItem = WoWImitoForever.PickupContainerItem or PickupContainerItem
local ContainerIDToInventoryID = WoWImitoForever.ContainerIDToInventoryID or ContainerIDToInventoryID
local GetItemInfo = WoWImitoForever.GetItemInfo or GetItemInfo
local GetItemCount = WoWImitoForever.GetItemCount or GetItemCount
local GetItemCooldown = WoWImitoForever.GetItemCooldown or GetItemCooldown
local GetItemSpell = WoWImitoForever.GetItemSpell or GetItemSpell
local IsUsableItem = WoWImitoForever.IsUsableItem or IsUsableItem
local PickupItem = WoWImitoForever.PickupItem or PickupItem
local GetSpellInfo = WoWImitoForever.GetSpellInfo or GetSpellInfo
local GetNumSpellTabs = WoWImitoForever.GetNumSpellTabs or GetNumSpellTabs
local GetSpellTabInfo = WoWImitoForever.GetSpellTabInfo or GetSpellTabInfo
local GetSpellName = WoWImitoForever.GetSpellName or GetSpellName
local PickupSpell = WoWImitoForever.PickupSpell or PickupSpell
local IsPassiveSpell = WoWImitoForever.IsPassiveSpell or IsPassiveSpell
local SpellIsTargeting = WoWImitoForever.SpellIsTargeting or SpellIsTargeting
local SpellCanTargetItem = WoWImitoForever.SpellCanTargetItem or SpellCanTargetItem
local getglobal = WoWImitoForever.getglobal or getglobal
local CooldownFrame_SetTimer = WoWImitoForever.CooldownFrame_SetTimer or CooldownFrame_SetTimer
local PlaySound = WoWImitoForever.PlaySound or PlaySound
local GetActionTexture = WoWImitoForever.GetActionTexture or GetActionTexture
local IsUsableAction = WoWImitoForever.IsUsableAction or IsUsableAction
local HasAction = WoWImitoForever.HasAction or HasAction
local IsCurrentAction = WoWImitoForever.IsCurrentAction or IsCurrentAction
local IsAutoRepeatAction = WoWImitoForever.IsAutoRepeatAction or IsAutoRepeatAction
local GetActionBarPage = WoWImitoForever.GetActionBarPage or GetActionBarPage
local GetBonusBarOffset = WoWImitoForever.GetBonusBarOffset or GetBonusBarOffset
local GetActionCount = WoWImitoForever.GetActionCount or GetActionCount
local GetActionCooldown = WoWImitoForever.GetActionCooldown or GetActionCooldown
local IsActionInRange = WoWImitoForever.IsActionInRange or IsActionInRange
local GetPlayerMapPosition = WoWImitoForever.GetPlayerMapPosition or GetPlayerMapPosition
-- Ordered teaching definitions. Persisted numeric step order is unchanged.
local E=WoWImito or ImitoLegacy
local T=E.TouchTutorial
local H=T.helpers
local shown,busy,world,touch,publish,bank,menu,bags,chat,bounds=H.shown,H.busy,H.world,H.touch,H.publish,H.bank,H.menu,H.bags,H.chat,H.bounds
local steps={
    {title="Move your character",id=17,practice="move",text="|cffffd67bDrag the joystick|r and walk a few steps.\n\n|cffb7cbd9Release it|r to stop."},
    {title="Look around",anchor="world",practice="camera",text="|cffffd67bDrag across an empty part of the world|r to turn the camera. Try it now.\n\nUse |cffffd67btwo fingers|r to pinch the camera closer or farther away."},
    {title="Jump",id=11,keepClear={10},practice="jump",text="Tap the |cff9edbffblue arrow|r to jump."},
    {title="Choose a target",id=10,keepClear={11},practice="target",text="Tap the |cffff9f8fred target|r to select a nearby enemy, or tap an NPC in the world.\n\n|cffffd67bDouble-tap an NPC|r to interact or open its quest or shop."},
    {title="Keep moving",id=18,practice="autorun",text="Tap |cffffd67bAutorun|r to keep moving without holding the joystick."},
    {title="Walk or run",id=31,practice="walk",text="Tap |cffffd67bW / R|r to switch between walking and running."},
    {title="Assign your first spell",id=2,practice="spell",route="Spellbook",
        text="Tap a |cffffd67blearned, active spell|r in your spellbook.\n\nThen tap the |cffffd67bglowing spell slot|r to place it. A filled slot can also be replaced."},
    {title="Remove a spell from a slot",id=1,practice="clear",text="Close the spellbook and tap |cffffd67bDone|r if the action editor is open. Tap a filled slot to |cffffd67bcast|r.\n\nTo remove it: |cffffd67bMenu > Edit action slots|r, select the slot, then |cffffd67bClear selected|r.\n\nYou keep the spell."},
    {title="Three sets of actions",id=12,keepClear={7,8,9},practice="bank",text="Tap |cffffd67bA / B / C|r to change pages.\n\nSpells and all three item slots switch together."},
    {title="Turn the second spell row on and off",id=14,practice="rows",route="Touch UI",text="Try |cffffd67bSecond spell row|r in both directions: hide the extra spell slots and show them again. Your assigned spells stay saved.\n\nThen leave one or two rows visible and tap |cff8ee6acSave|r."},
    {title="Open your bags",id=13,practice="bags",text="Tap the |cffffd67bBags|r button now.\n\nYour |cffffd67bspell controls|r stay available while you use your inventory."},
    {title="Inspect and compare gear",id=13,practice="details",text="Tap a bag item to open its actions.\n\n|cffffd67bItem details / Compare|r shows its stats beside your equipped gear.\n|cffffd67bUse / Equip|r uses or equips it.\n|cffffd67bMove|r picks it up. At a merchant, |cffffd67bSell|r is also available."},
    {title="Food, potions and other items",id=7,practice="item",
        text="1. Open |cffffd67bBags|r and tap food or a usable item.\n2. Choose |cffffd67bAssign to quick slot|r.\n3. Choose one of the |cffffd67bthree item slots|r.\n\nTry assigning one now. Food goes here, not into spell slots."},
    {title="Use your quick items",id=7,keepClear={8,9,12},practice="useItem",text="Tap a filled |cffffd67bitem slot|r to use it.\n\nTap |cffb7cbd9Skip|r if you want to keep the item for later."},
    {title="Assign a macro",id=3,practice="macro",route="Macros",
        text="1. Create and |cffffd67bsave a macro|r.\n2. Select it and tap |cffffd67bAssign to controls|r (or Assign to spell slot).\n3. Tap a spell slot.\n\nTry it now, or |cffb7cbd9Skip|r if you do not use macros."},
    {title="Open chat and write",id=16,practice="chat",text="Tap |cffffd67bChat|r now, then |cffffd67bWrite|r to open the keyboard.\n\nA |cff70e2d5glowing chat button|r means an unread private, party or guild message."},
    {title="Link an item in chat",id=13,practice="linkItem",text="Open an item's actions and choose |cffffd67bLink in chat|r.\n\nThis only adds a link to your draft; it does not send it."},
    {title="Friends and party",id=14,practice="friends",route="Friends",text="Open |cffffd67bMenu > Friends|r to see your social list.\n\nParty and raid options are also available from |cffffd67bMenu|r."},
    {title="Your game menu",id=14,practice="menu",text="Tap |cffffd67bMenu|r now. |cffffd67bSwipe the list|r to see more.\n\nHere you can open AddOns, Touch UI, spells, talents, quests, the map, professions and other features in your game version."},
    {title="Move your joystick",id=17,practice="layout",route="Touch UI",
        text="Drag the |cffffd67bMovement|r control to a comfortable position, then tap |cff8ee6acSave|r.\n\nTry moving it now. Your saved position stays after a restart."},
    {title="Resize your controls",id=14,practice="appearance",route="Touch UI",text="Open |cffffd67bMenu > Touch UI|r to adjust the rest.\n\n|cffffd67bSmaller / Larger|r changes button size. Drag each control separately, or use |cffffd67bMirror|r and |cffffd67bReset layout|r.\n\nTap |cff8ee6acSave|r to keep your changes."},
    {title="Find your quest log",id=14,practice="quest",route="Quest Log",text="Your |cffffd67bQuest Log|r lists accepted quests. Select a quest to read it, |cffffd67btrack its objectives|r or |cffffd67babandon|r it."},
    {title="Close the quest log",practice="closeQuest",text="Tap the quest log's |cffffd67bX|r to return to the world."},
    {title="Open the world map",id=14,practice="map",route="Map",text="Open the |cffffd67bworld map|r from the game menu."},
    {title="Explore the map",practice="closeMap",text="|cffffd67bPinch|r to zoom and |cffffd67bdrag|r to pan the map.\n\nWhen you are done, tap the map's |cffffd67bClose|r button."},
    {title="Experience",id=19,practice="xp",text="Tap the |cffffd67bXP bar|r to see your progress to the next level.",optional=function() return E.Experience and shown(E.Experience.frame) end},
    {title="Class and pet controls",anchor="class",practice="class",text="Tap the |cffffd67bclass / pet button|r to open its controls.",optional=function() return E.ClassBars and (shown(E.ClassBars.petToggle) or shown(E.ClassBars.formToggle)) end},
    {title="You are ready",id=14,text="|cffffd67bSingle tap|r = left click.\n|cffffd67bDouble-tap|r = right click.\n|cffffd67bSpread two fingers apart|r to zoom in.\n|cffffd67bPinch them together|r to zoom out.\n\nRestart this guide through |cffffd67bMenu > Touch UI > Show tutorial|r.\n\n|cff8ee6acEnjoy Azeroth!|r"}
}
T.steps=steps
