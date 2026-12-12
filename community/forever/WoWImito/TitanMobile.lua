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
-- Import only the selected PC display preferences, without account information.
local E = WoWImito
local T = {}
E.Titan = T
local function copy(value)
    if type(value) ~= "table" then return value end
    local result = {}
    for k, v in pairs(value) do result[k] = copy(v) end
    return result
end

if TitanVariables_InitPlayerSettings then
    local original = TitanVariables_InitPlayerSettings
    TitanVariables_InitPlayerSettings = function(...)
        local player, realm = UnitName("player"), GetCVar("realmName")
        if TitanSettings and player and player ~= UNKNOWNOBJECT and player ~= UNKNOWNBEING then
            TitanSettings.Players = TitanSettings.Players or {}
            local key = player .. "@" .. realm
            if not TitanSettings.Players[key] then
                local settings = copy(E.TitanDefaults)
                -- Ignore integrations which were installed only on the PC.
                for id in pairs(settings.Plugins) do
                    if string.sub(id, 1, 5) == "LDBT_" then settings.Plugins[id] = nil end
                end
                settings.Plugins.ImitoBattery = {DisplayOnRightSide = 1, ShowIcon = false, ShowLabelText = false}
                table.insert(settings.Panel.Buttons, "ImitoBattery")
                table.insert(settings.Panel.Location, "Bar")
                TitanSettings.Players[key] = settings
            end
            local settings = TitanSettings.Players[key]
            if not settings.ImitoTouchFont143 then
                settings.Panel.FontSize = math.max(14, tonumber(settings.Panel.FontSize) or 10)
                settings.ImitoTouchFont143 = true
            end
            if not settings.ImitoReadableDefaults then
                settings.Plugins.Performance = settings.Plugins.Performance or {}
                settings.Plugins.Performance.ShowFPS = true
                settings.ImitoReadableDefaults = true
            end
        end
        return original(...)
    end
end

-- Android paints the live battery value in this real Titan plugin's bounds.
-- No chat commands, synthetic key presses or private account data are used.
function ImitoBatteryText()
    -- Wrath ignores the alpha byte in |c colors. Hide the FontString itself,
    -- retaining its measured width for Titan's layout and Android's live value.
    local text = _G.TitanPanelImitoBatteryButtonText
    if text then text:SetAlpha(0) end
    return "100% 00"
end
function ImitoBatteryTooltip() return "Live device battery level" end
if TitanPanelButton_OnLoad then
    local button = CreateFrame("Button", "TitanPanelImitoBatteryButton", UIParent, "TitanPanelTextTemplate")
    T.battery = button
    button.registry = {
        id = "ImitoBattery", category = "Information", version = "1.0",
        menuText = "Android battery", buttonTextFunction = "ImitoBatteryText",
        tooltipTitle = "Android battery", tooltipTextFunction = "ImitoBatteryTooltip",
        savedVariables = {DisplayOnRightSide = 1, ShowIcon = false, ShowLabelText = false},
    }
end

function T:BatteryRect()
    local b = self.battery
    if not b or not b:IsVisible() or not E.state.world or E.Mobile:Cinematic() then return nil end
    -- Ordinary windows and chat do not hide Titan. Only a full-screen map or
    -- cinematic should hide the battery together with its bar.
    if WorldMapFrame and WorldMapFrame:IsVisible() then return nil end
    local left, top = b:GetLeft(), b:GetTop()
    if not left or not top then return nil end
    local ratio = b:GetEffectiveScale() / UIParent:GetEffectiveScale()
    local width, height = UIParent:GetWidth(), UIParent:GetHeight()
    return {left * ratio / width, 1 - top * ratio / height,
            b:GetWidth() * ratio / width, b:GetHeight() * ratio / height}
end

function T:TopInset()
    if not TitanPanelBarButton or not TitanPanelBarButton:IsVisible() then return 0 end
    if TitanPanelGetVar and TitanPanelGetVar("Position") == 1 then
        return TitanPanelBarButton:GetHeight() * TitanPanelBarButton:GetEffectiveScale() / UIParent:GetEffectiveScale()
    end
    return 0
end
