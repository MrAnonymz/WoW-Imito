-- Scoped adapters for shared Imito Lua. Blizzard globals are never replaced.
WoWImitoForever = {}
local F = WoWImitoForever

function F.SelectedMacroIndex()
    local index = MacroFrame and MacroFrame:GetSelectedIndex()
    if index then return MacroFrame:GetMacroDataIndex(index) end
end

-- Resolve callbacks when clicked: these panels are loaded on demand by WoW.
function F.ConfigureMenu(menu)
    local actions = {
        ["Move UI"] = function() WoWImito.LayoutEditor:Open() end,
        ["Talents"] = function() PlayerSpellsUtil.TogglePlayerSpellsFrame(PlayerSpellsUtil.FrameTabs.ClassTalents) end,
        ["Dungeon Finder"] = function() ToggleGroupFinderFrame() end,
        ["Raid Browser"] = function() ToggleGroupFinderFrame() end,
        ["Guild"] = function() ToggleGuildFrame() end,
        ["Friends"] = function() ToggleFriendsFrame(FRIEND_TAB_FRIENDS or 1) end,
        ["Raid"] = function() ToggleFriendsFrame(FRIEND_TAB_RAID) end,
        ["Battlegrounds / Arenas"] = function() ToggleCharacter("PVPFrame") end,
    }
    for _, entry in ipairs(menu) do entry[3] = actions[entry[1]] or entry[3] end
    -- Use this client's own micro-menu catalog, including its game rules and
    -- unlock checks. This includes Forever's Legacy progression, not just the
    -- older Wrath list. Opening a panel remains a single explicit player click.
    if not MicroMenu or not MicroMenu.GenerateButtonInfos then return end
    local labels = {
        CharacterMicroButton="Character", ProfessionMicroButton="Professions",
        SpellbookMicroButton="Spellbook", TalentMicroButton="Talents",
        PlayerSpellsMicroButton="Talents", LegacyMicroButton="Legacy",
        QuestLogMicroButton="Quest Log", HousingMicroButton="Housing",
        GuildMicroButton="Guild", LFDMicroButton="Dungeon Finder",
        CollectionsMicroButton="Collections", EJMicroButton="Adventure Guide",
        HelpMicroButton="Help", StoreMicroButton="Shop", MainMenuMicroButton="Game Menu",
    }
    local icons = {
        Legacy="Interface\\Icons\\Achievement_General",
        Collections="Interface\\Icons\\INV_Misc_Book_09",
        Housing="Interface\\Icons\\INV_Misc_StoneTablet_05",
        ["Adventure Guide"]="Interface\\Icons\\INV_Misc_Map_01",
        Shop="Interface\\Icons\\INV_Misc_Coin_01",
    }
    local entries = {}; for _, entry in ipairs(menu) do entries[entry[1]] = entry end
    for _, info in ipairs(MicroMenu:GenerateButtonInfos()) do
        local button = info.button
        local name = button and button.GetName and button:GetName()
        if name and button.Click then
            local label = labels[name] or button.tooltipText or name
            label = label:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", ""):gsub("%s*%b()", "")
            local entry = entries[label]
            if not entry and F.NativeMenuAvailable(info) then
                entry = {label, icons[label] or "Interface\\Icons\\INV_Misc_QuestionMark"}
                menu[#menu+1] = entry; entries[label] = entry
            end
            -- The Game Menu has a dedicated ordinary panel handler already.
            if entry and label ~= "Game Menu" then
                local nativeInfo, title = info, label
                entry[3] = function() F.OpenNativeMenu(nativeInfo, title) end
            end
        end
    end
end

function F.NativeMenuAvailable(info)
    if info.gameRule and C_GameRules.IsGameRuleActive(info.gameRule) then return false end
    if info.callback and info.callback() then return false end
    return true
end
function F.OpenNativeMenu(info, title)
    local button = info.button
    if not F.NativeMenuAvailable(info) or not button or
            (button.IsEnabled and not button:IsEnabled()) then
        WoWImito:Message(button and button.disabledTooltip or title .. " is not available yet.")
        return
    end
    if title == "Spellbook" and WoWImito.Actions and not InCombatLockdown() then
        WoWImito.Actions:SetEditMode(true)
    end
    button:Click("LeftButton", false)
end

function F.CreateFrame(kind, name, parent, template, ...)
    if kind ~= "GameTooltip" and not (template and template:find("BackdropTemplate", 1, true)) then
        -- Native secure/button templates must keep their own OnLoad script.
        -- Appending BackdropTemplate replaces SecureHandler_OnLoad on modern WoW.
        template = template and ("BackdropTemplate,"..template) or "BackdropTemplate"
    end
    local frame = CreateFrame(kind, name, parent, template, ...)
    if template and template:find("SecureActionButtonTemplate", 1, true) then
        -- Match the shared touch router's complete down/up click, regardless of
        -- the player's native ActionButtonUseKeyDown preference.
        frame:SetAttribute("useOnKeyDown", false)
    end
    local createTexture = frame.CreateTexture
    frame.CreateTexture = function(self, ...)
        local texture = createTexture(self, ...)
        local setTexture = texture.SetTexture
        texture.SetTexture = function(t, value, ...)
            if type(value) == "number" and select("#", ...) >= 2 then
                return t:SetColorTexture(value, ...)
            end
            return setTexture(t, value, ...)
        end
        return texture
    end
    return frame
end

local function addonCharacter(character)
    if character ~= nil then return character end
    return (UnitGUID and UnitGUID("player")) or UnitName("player")
end

function F.GetAddOnInfo(addon)
    if C_AddOns.DoesAddOnExist and not C_AddOns.DoesAddOnExist(addon) then return end
    local name, title, notes, loadable, reason, security = C_AddOns.GetAddOnInfo(addon)
    if not name then return end
    local state = C_AddOns.GetAddOnEnableState(name, addonCharacter())
    local enabled
    if state ~= nil then
        enabled = state > 0
    else
        enabled = loadable == true and reason ~= "DISABLED"
    end
    return name, title, notes, enabled, loadable, reason, security
end
F.GetNumAddOns = C_AddOns.GetNumAddOns
F.IsAddOnLoaded = C_AddOns.IsAddOnLoaded
F.LoadAddOn = C_AddOns.LoadAddOn
function F.EnableAddOn(name, character)
    local result = C_AddOns.EnableAddOn(name, addonCharacter(character))
    if C_AddOns.SaveAddOns then C_AddOns.SaveAddOns() end
    return result
end
function F.DisableAddOn(name, character)
    local result = C_AddOns.DisableAddOn(name, addonCharacter(character))
    if C_AddOns.SaveAddOns then C_AddOns.SaveAddOns() end
    return result
end

function F.GetContainerItemInfo(bag, slot)
    local item = C_Container.GetContainerItemInfo(bag, slot)
    if not item then return end
    return item.iconFileID, item.stackCount, item.isLocked, item.quality,
        item.isReadable, item.hasLoot, item.hyperlink, item.isFiltered,
        item.hasNoValue, item.itemID, item.isBound
end
for _, name in ipairs({"GetContainerItemLink", "GetContainerNumSlots", "GetContainerItemCooldown",
        "PickupContainerItem", "ContainerIDToInventoryID"}) do F[name] = C_Container[name] end
for _, name in ipairs({"GetItemInfo", "GetItemCount", "GetItemCooldown", "GetItemSpell", "IsUsableItem", "PickupItem"}) do
    F[name] = _G[name] or C_Item[name]
end
local getItemInfo = F.GetItemInfo
function F.GetItemInfo(...)
    local values = {getItemInfo(...)}
    -- Forever returns an explicit non-equipment location for consumables.
    -- Shared Wrath menus expect an empty location for Use / Read.
    if values[9] == "INVTYPE_NON_EQUIP_IGNORE" or values[9] == "INVTYPE_NON_EQUIP" then values[9] = "" end
    return unpack(values, 1, 18)
end
function F.GetSpellInfo(spell)
    local value = C_Spell.GetSpellInfo(spell)
    if not value then return end
    return value.name, nil, value.iconID, value.castTime, value.minRange, value.maxRange, value.spellID, value.originalIconID
end

-- Restore the spell name and subtext slots expected by the shared class controls.
function F.GetShapeshiftFormInfo(index)
    local texture, active, castable, spellID = GetShapeshiftFormInfo(index)
    local name
    if spellID and spellID > 0 then name = F.GetSpellInfo(spellID) end
    return texture, name, active, castable
end

function F.GetPetActionInfo(index)
    local name, texture, token, active, allowed, enabled, spellID = GetPetActionInfo(index)
    local subtext
    if spellID and spellID > 0 then subtext = C_Spell.GetSpellSubtext(spellID) end
    return name, subtext, texture, token, active, allowed, enabled
end

F.GetNumSpellTabs = GetNumSpellTabs or C_SpellBook.GetNumSpellBookSkillLines
function F.GetPlayerMapPosition(unit)
    local map = C_Map.GetBestMapForUnit(unit)
    local point = map and C_Map.GetPlayerMapPosition(map, unit)
    if point then return point:GetXY() end
end
function F.CloseButton(frame)
    local map = WoWImito and WoWImito.Map
    if frame and frame == WorldMapFrame and map and map.closeButton and map.closeButton:IsVisible() then
        return map.closeButton
    end
    return frame and (frame.CloseButton or frame.closeButton
        or frame.BorderFrame and frame.BorderFrame.CloseButton)
end
function F.SocialFrame()
    if SocialUIControl and SocialUIControl.IsEnabled() then return SocialUIFrame end
    return FriendsFrame
end
function F.GetSpellTabInfo(index)
    if GetSpellTabInfo then return GetSpellTabInfo(index) end
    local value = C_SpellBook.GetSpellBookSkillLineInfo(index)
    if value then return value.name, value.iconID, value.itemIndexOffset, value.numSpellBookItems end
end
local function bookBank(book) return book == "pet" and Enum.SpellBookSpellBank.Pet or Enum.SpellBookSpellBank.Player end
function F.GetSpellName(index, book)
    if GetSpellName then return GetSpellName(index, book) end
    return C_SpellBook.GetSpellBookItemName(index, bookBank(book))
end
function F.PickupSpell(index, book)
    if PickupSpell then return PickupSpell(index, book) end
    if book then return C_SpellBook.PickupSpellBookItem(index, bookBank(book)) end
    return C_Spell.PickupSpell(index)
end
function F.IsPassiveSpell(index, book)
    if IsPassiveSpell then return IsPassiveSpell(index, book) end
    return book and C_SpellBook.IsSpellBookItemPassive(index, bookBank(book)) or C_Spell.IsSpellPassive(index)
end
F.SpellIsTargeting = SpellIsTargeting or C_Spell.IsSpellTargeting
F.SpellCanTargetItem = SpellCanTargetItem or C_Spell.CanSpellTargetItem
F.getglobal = getglobal or function(name) return _G[name] end
for _, name in ipairs({"HasAction", "GetActionTexture", "IsUsableAction", "IsCurrentAction", "IsAutoRepeatAction",
        "GetActionBarPage", "GetBonusBarOffset"}) do F[name] = _G[name] or C_ActionBar[name] end
-- Modern combat values can be secret even when their Lua type is number or
-- boolean. The shared legacy display performs arithmetic/comparisons. Never
-- forward opaque values into it (tonumber alone does not remove secrecy).
local function secret(value) return issecretvalue and issecretvalue(value) end
local nativeActionCount, nativeActionCooldown, nativeActionRange = GetActionCount, GetActionCooldown, IsActionInRange
function F.GetActionCount(action)
    local value
    if nativeActionCount then value = nativeActionCount(action)
    else value = C_ActionBar.GetActionDisplayCount(action) end
    if secret(value) then return 0 end
    return tonumber(value) or 0
end
function F.GetActionCooldown(action)
    local start, duration, enabled, rate
    if nativeActionCooldown then start, duration, enabled, rate = nativeActionCooldown(action)
    else
        local value = C_ActionBar.GetActionCooldown(action)
        if secret(value) or not value then return 0, 0, 0 end
        start, duration, enabled, rate = value.startTime, value.duration, value.isEnabled, value.modRate
        if not secret(enabled) then enabled = enabled and 1 or 0 end
    end
    -- Hide only unavailable timer text; the secure action button stays active.
    if secret(start) or secret(duration) or secret(enabled) then return 0, 0, 0 end
    return start or 0, duration or 0, enabled or 0, secret(rate) and 1 or rate
end
function F.IsActionInRange(action)
    if nativeActionRange then
        local value = nativeActionRange(action)
        if not secret(value) then return value end
        return
    end
    local value = C_ActionBar.IsActionInRange(action)
    if secret(value) or value == nil then return end
    return value and 1 or 0
end
function F.CooldownFrame_SetTimer(frame, start, duration, enabled)
    if enabled == 0 or not start or not duration or duration <= 0 then frame:Clear()
    else frame:SetCooldown(start, duration) end
end
function F.PlaySound(sound, ...)
    local sounds = {igMainMenuOptionCheckBoxOn = SOUNDKIT.IG_MAINMENU_OPTION_CHECKBOX_ON,
        igMainMenuOptionCheckBoxOff = SOUNDKIT.IG_MAINMENU_OPTION_CHECKBOX_OFF,
        igMainMenuOpen = SOUNDKIT.IG_MAINMENU_OPEN, igMainMenuClose = SOUNDKIT.IG_MAINMENU_CLOSE,
        igMainMenuQuit = SOUNDKIT.IG_MAINMENU_QUIT}
    return PlaySound(type(sound) == "string" and sounds[sound] or sound, ...)
end

-- Modern virtualized lists keep their scroll position in ScrollBox, not in a
-- legacy ScrollFrame's vertical offset. Keep the shared drag's pixel units.
function F.ScrollRange(frame)
    if not (frame.GetDerivedScrollRange and frame.GetDerivedScrollOffset and frame.ScrollToOffset) then return end
    local range = frame:GetDerivedScrollRange()
    if range <= 0 then return end
    local adapter = frame.imitoScrollAdapter
    if not adapter then
        adapter = {SetValue = function(_, value)
            frame:ScrollToOffset(value, ScrollBoxConstants.NoScrollInterpolation)
        end}
        frame.imitoScrollAdapter = adapter
    end
    return 0, range, frame:GetDerivedScrollOffset(), adapter
end

-- Modern panels populate empty scroll children after their parent's OnShow,
-- and ScrollBox creates/recycles rows when the player changes category.
-- Discover that content once after the native callback, never every frame.
function F.WatchScrollContent(frame)
    if frame.imitoScrollWatch then return end
    local watch = {}
    frame.imitoScrollWatch = watch
    local function refresh()
        if watch.queued then return end
        watch.queued = true
        C_Timer.After(0, function()
            watch.queued = nil
            local e = WoWImito
            if frame:IsVisible() and e and e.NativeScroll then e.NativeScroll:Track(frame) end
        end)
    end
    frame:HookScript("OnShow", refresh)
    if frame.GetScrollTarget and frame.RegisterCallback and frame.Event and frame.Event.OnAcquiredFrame then
        frame:RegisterCallback(frame.Event.OnAcquiredFrame, refresh, watch)
    end
    if frame:IsVisible() then refresh() end
end
