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
-- Saved AddOns selection owns the presentation, never controller hotplug.
-- Resolve before either presentation creates frames, hooks or bindings.
local E = WoWImito
local P = {}
E.Presentation = P
local modules = {'ConsolePort','ConsolePortBar','ConsolePortAdvanced',
    'ConsolePortHelp','ConsolePortUI_Menu','ConsolePortUI_Loot'}

function P:IsEnabled(name)
    local _,_,_,enabled = GetAddOnInfo(name)
    return enabled == true or enabled == 1
end

function P:UsesNativeTouch()
    return self.mode == 'native' and not WoWImitoForever and E.db and E.db.nativeHudTouch == true
end

local function setEnabled(name, enabled)
    if P:IsEnabled(name) == enabled then return end
    if enabled then EnableAddOn(name) else DisableAddOn(name) end
end

function P:Select(name, enabled)
    enabled = enabled == true or enabled == 1
    if name == 'ConsolePort' then
        for _, module in ipairs(modules) do setEnabled(module, enabled) end
        if enabled then setEnabled('ImitoTouchUI', false) end
    elseif name == 'ImitoTouchUI' then
        setEnabled(name, enabled)
        if enabled then
            for _, module in ipairs(modules) do setEnabled(module, false) end
        end
    else return end
    if enabled then setEnabled('WoWImito', true) end
    -- Only ReloadUI applies this choice to the running interface.
end

function P:Initialize()
    E.TouchUIRequested = false
    if self:IsEnabled('ConsolePort') then
        -- Older installs could save both as enabled. Respect the explicit
        -- ConsolePort choice instead of the default-on touch presentation.
        self:Select('ConsolePort', true)
        self.mode = 'controller'
    elseif self:IsEnabled('ImitoTouchUI') then
        self:Select('ImitoTouchUI', true)
        local loaded, reason = LoadAddOn('ImitoTouchUI')
        -- LoadAddOn succeeds without rerunning Enable.lua when another addon
        -- loaded this presentation before PLAYER_LOGIN. The saved selection
        -- above, not a one-shot side effect, owns the touch presentation.
        E.TouchUIRequested = loaded and true or false
        self.mode = loaded and E.TouchUIRequested and 'touch' or 'native'
        if not loaded then E:Message('Touch UI could not load: '..tostring(reason)) end
    else
        -- Both explicitly disabled means native WoW windows and shared input.
        self.mode = 'native'
    end
end
