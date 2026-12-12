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
-- Short, visible descriptions. No hover, extra window or update loop required.
local E=WoWImito or ImitoLegacy
local descriptions={
    ["Game Menu"]="Settings, log out or exit the game.",
    ["AddOns"]="Enable add-ons, then apply and reload.",
    ["Touch UI"]="Size, move or mirror controls. Start the guide.",
    ["Move UI"]="Reposition the game's other windows.",
    ["Edit action slots"]="Replace or remove assigned spells and macros.",
    ["Talents"]="Choose talents to develop your character.",
    ["Map"]="Find your location. Pinch to zoom.",
    ["Guild"]="View guild members and information.",
    ["Dungeon Finder"]="Find a group for a dungeon.",
    ["Looking for Group"]="Find players for group adventures.",
    ["Character"]="View equipped gear, attributes and stats.",
    ["Spellbook"]="Browse learned spells and assign them to slots.",
    ["Quest Log"]="Read accepted quests, track or abandon them.",
    ["Link quest"]="Insert a quest into your chat draft.",
    ["Draw / sheath weapons"]="Draw or put away your equipped weapons.",
    ["Chat language"]="Choose a language your character knows.",
    ["Macros"]="Create shortcuts and assign them to spell slots.",
    ["Professions"]="Open crafting, gathering and profession skills.",
    ["Battlegrounds / Arenas"]="View PvP options, teams and queues.",
    ["Battlegrounds"]="View PvP options and battleground queues.",
    ["Bags"]="Use, equip, compare or link your items.",
    ["Friends"]="See friends, send whispers and invite players.",
    ["Raid"]="Manage your raid group and members.",
    ["Raid Browser"]="Browse and join raid groups.",
    ["Reputation"]="Check your standing with each faction.",
    ["Currency"]="View the tokens and currencies you own.",
    ["Achievements"]="Browse completed achievements and goals.",
    ["Calendar"]="View and manage scheduled events.",
    ["Help"]="Open the game's help and support options.",
    ["Legacy"]="Open the Legacy progression panel.",
    ["Collections"]="Open your collection journal.",
    ["Housing"]="Open the housing panel.",
    ["Adventure Guide"]="Open the game's adventure guide.",
    ["Shop"]="Open the game's shop.",
}
function E:AddMenuHelp(button,title)
    local text=descriptions[title]
    if not text then return end
    local description=button:CreateFontString(nil,"OVERLAY","GameFontHighlightSmall")
    E:Text(description,text);description:SetTextColor(.78,.84,.90)
    description:SetJustifyH("LEFT");description:SetJustifyV("TOP")
    button.menuDescription=description
end
function E:LayoutMenuHelp(button,unit)
    local description=button.menuDescription
    if not description then return end
    local title=button.menuLabel;local icon=button.menuIcon
    local width=math.max(80,button:GetWidth()-icon:GetWidth()-25)
    title:ClearAllPoints();title:SetPoint("TOPLEFT",button,"TOPLEFT",icon:GetWidth()+17,-8)
    title:SetWidth(width)
    -- Labels may have been created before their parent had a width. Reflow
    -- only after layout so right-to-left titles do not retain tiny old lines.
    if E.Locale and title.imitoEnglishLabel then E:Text(title,title.imitoEnglishLabel) end
    description:ClearAllPoints();description:SetPoint("TOPLEFT",title,"BOTTOMLEFT",0,-4)
    description:SetWidth(width)
    local font,_,flags=description:GetFont()
    if font then description:SetFont(font,math.max(12,16*unit),flags) end
    description:SetHeight(math.max(28,36*unit))
    -- Reflow translated paragraphs after the actual row width is known.
    if E.Locale and description.imitoEnglishLabel then E:Text(description,description.imitoEnglishLabel) end
end
