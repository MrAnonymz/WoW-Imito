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
-- Extend the existing Wrath Video > Resolution dropdown. Render a smaller
-- window; Android fits its client surface and maps touch coordinates to it.
local E = WoWImito
local Video = {}
E.Video = Video
local allowCoaUnlimitedForeground

local function valid(value)
    if type(value) ~= "string" then return nil end
    local w, h = value:match("^(%d+)x(%d+)$")
    w, h = tonumber(w), tonumber(h)
    local display = E.Display or { width = 3840, height = 2160 }
    return w and w >= 640 and w <= math.min(3840, display.width) and h >= 360 and h <= math.min(2160, display.height)
end

function Video:Resolutions()
    local choices, seen = {}, {}
    local function add(value)
        if valid(value) and not seen[value] then
            seen[value] = true
            choices[#choices + 1] = value
        end
    end
    for _, value in ipairs(E.Display and E.Display.resolutions or
            {"640x360", "800x450", "960x540", "1280x720", "1600x900", "1920x1080", "2560x1440"}) do
        add(value)
    end
    if E.Display then
        add(E.Display.width .. "x" .. E.Display.height)
    else
        for _, value in ipairs({GetScreenResolutions()}) do add(value) end
    end
    add(GetCVar("gxResolution"))
    table.sort(choices, function(a, b)
        local aw, ah = a:match("(%d+)x(%d+)")
        local bw, bh = b:match("(%d+)x(%d+)")
        return tonumber(aw) == tonumber(bw) and tonumber(ah) < tonumber(bh) or tonumber(aw) < tonumber(bw)
    end)
    return choices
end

local function buildMenu()
    local dropdown = VideoOptionsResolutionPanelResolutionDropDown
    local selected = dropdown.newValue or dropdown.value
    for _, value in ipairs(Video:Resolutions()) do
        local choice = value
        local info = UIDropDownMenu_CreateInfo()
        info.text, info.value, info.checked = choice, choice, choice == selected
        info.func = function()
            UIDropDownMenu_SetSelectedValue(dropdown, choice)
            UIDropDownMenu_SetText(dropdown, choice)
            dropdown.newValue = choice ~= dropdown.value and choice or nil
            VideoOptionsFrameApply:Enable()
        end
        UIDropDownMenu_AddButton(info)
    end
end

local function refresh(dropdown)
    local value = GetCVar("gxResolution")
    dropdown.value, dropdown.newValue = value, nil
    UIDropDownMenu_Initialize(dropdown, buildMenu)
    UIDropDownMenu_SetSelectedValue(dropdown, value)
    UIDropDownMenu_SetText(dropdown, value)
end

local function syncWindowControl(control, value)
    if not control then return end
    control.value, control.newValue = value, nil
    control:SetChecked(value == "1")
end

local function setResolution(value)
    if not valid(value) or value == GetCVar("gxResolution") then return end
    -- Wrath's native dropdown applies an enumerated mode by index. Updating
    -- the CVar alone can leave the previous surface active for these modes.
    if type(GetScreenResolutions) == "function" and type(SetScreenResolution) == "function" then
        for index, resolution in ipairs({GetScreenResolutions()}) do
            if resolution == value then
                SetScreenResolution(index)
                return
            end
        end
    end
    SetCVar("gxResolution", value)
end

-- Modified 3.3.5 clients can replace GraphicsQualityLevels with their own
-- controls. Use their native setters: texture sliders may be inverted and
-- raid settings are a separate group. Never invent unsupported CVars.
local function customLowControls()
    if not GraphicsPresets or not GraphicsPresets.Quality or not Options or
       type(Options.GetControlForCVar) ~= "function" then return nil end
    local quality = GraphicsPresets.Quality.Low
    if not GraphicsPresets.Global or not GraphicsPresets.Global[quality] then return nil end
    local controls = {}
    for _, group in ipairs({GraphicsPresets.Global, GraphicsPresets.Raid or {}}) do
        for key, value in pairs(group[quality] or {}) do
            local control = Options.GetControlForCVar(key)
            if control then
                -- Checkbox setters are installed after game data is loaded.
                -- Leave the reset pending until all available controls are ready.
                if type(control.SetValue) ~= "function" then return nil end
                controls[#controls + 1] = { control = control, value = value }
            end
        end
    end
    return #controls > 0 and controls or nil
end

local function readOptionalCVar(getter, key)
    if type(getter) ~= "function" then return nil end
    local ok, value = pcall(getter, key)
    if ok then return value end
end

-- EpochEnvironmentDetail.lua (distributed in patch-D.MPQ) forces scenery=4
-- on PLAYER_LOGIN, including /reload. Addons load before that event, so retain
-- the user's actual CVar here, then undo only that known login override once.
-- No saved preference cache, global SetCVar hook, or recurring enforcement.
local loginScenery = E.Display and E.Display.preserveEpochScenery and
    tonumber(readOptionalCVar(GetCVar, "environmentDetail"))
function Video:PreserveLoginScenery()
    if self.loginSceneryHandled then return end
    self.loginSceneryHandled = true
    if type(loginScenery) == "number" and loginScenery >= 0 and loginScenery <= 10000 and
       loginScenery ~= 4 and tonumber(readOptionalCVar(GetCVar, "environmentDetail")) == 4 then
        SetCVar("environmentDetail", loginScenery)
        -- A panel initialized earlier may still cache the forced value. Its
        -- native Apply/Cancel callbacks must not write that stale value back.
        local control = VideoOptionsEffectsPanelEnvironmentDetail
        if control and type(BlizzardOptionsPanel_Slider_Refresh) == "function" then
            BlizzardOptionsPanel_Slider_Refresh(control)
            control.newValue = nil
        end
    end
end

function Video:EnteredWorld()
    -- All PLAYER_LOGIN callbacks have finished; registration order cannot let
    -- Epoch's handler run after this restoration. Runs once per Lua session.
    self:PreserveLoginScenery()
    self:ApplyDefaults()
    if E.Display and E.Display.coaUnlimitedForeground == true and not self.coaFpsDeferred then
        self.coaFpsDeferred = true
        -- CoA installs slider bounds in its own PLAYER_ENTERING_WORLD handler,
        -- after PLAYER_LOGIN. Wait one frame so event-handler order cannot
        -- restore15 after our fix. This callback runs once per Lua session.
        local frame = CreateFrame("Frame")
        frame:SetScript("OnUpdate", function(deferred)
            deferred:SetScript("OnUpdate", nil)
            deferred:Hide()
            allowCoaUnlimitedForeground()
        end)
    end
end

function Video:ApplyDefaults()
    local token = E.Display and E.Display.resetToken
    if not token or token == "" or token == ImitoGraphicsDefaultsApplied then return end
    -- The launcher requested this reset BEFORE the login menu. A player may
    -- have changed graphics there since then. Never overwrite that newer edit
    -- when the addon first loads, or retry an obsolete reset after /reload.
    local expected = E.Display.expected
    local observed = false
    for key, value in pairs(type(expected) == "table" and expected or {}) do
        local current = readOptionalCVar(GetCVar, key)
        if current ~= nil then
            observed = true
            local wanted, actual = tonumber(value), tonumber(current)
            if wanted and actual then
                local minimum = tonumber(readOptionalCVar(GetCVarMin, key))
                local maximum = tonumber(readOptionalCVar(GetCVarMax, key))
                if minimum then wanted = math.max(minimum, wanted) end
                if maximum then wanted = math.min(maximum, wanted) end
                if math.abs(actual-wanted) > .00001 * math.max(1, math.abs(wanted)) then
                    ImitoGraphicsDefaultsApplied = token
                    return
                end
            elseif tostring(value) ~= tostring(current) then
                ImitoGraphicsDefaultsApplied = token
                return
            end
        end
    end
    -- Older APKs did not record the request's baseline. Preserve the player's
    -- settings instead of guessing whether their unconsumed token is current.
    if not observed then ImitoGraphicsDefaultsApplied = token; return end
    local low = GraphicsQualityLevels and GraphicsQualityLevels[1]
    local custom = not low and customLowControls()
    if not low and not custom then return end
    for name in pairs(low or {}) do
        if not _G[name] or type(_G[name].SetValue) ~= "function" then return end
    end
    -- Defaults restores UI preferences changed only by the optional Low specs
    -- profile. Ordinary startup and subsequent player edits are never forced.
    if not E.Display.lowSpecs and ImitoLowSpecsPrevious then
        for key, value in pairs(ImitoLowSpecsPrevious) do
            if GetCVar(key) ~= nil then SetCVar(key, value) end
        end
        ImitoLowSpecsPrevious = nil
    end
    local function apply(control, value, updateStoredValue)
        if type(value) == "boolean" then
            if updateStoredValue and control.SetChecked then control:SetChecked(value) end
            value = value and "1" or "0"
        elseif type(control.GetMinMaxValues) == "function" then
            -- Use the actual client/driver slider range. Its setter handles
            -- inverted texture detail and TerrainMip, unlike raw CVar guesses.
            local minimum = control:GetMinMaxValues()
            if type(minimum) == "number" then value = minimum end
        end
        control:SetValue(value)
        -- CoA's Apply/Cancel iterates control.value even with no newValue.
        -- Keep it synchronized so opening the menu cannot restore old quality.
        if updateStoredValue then control.value = value end
        control.newValue = nil
    end
    for name, value in pairs(low or {}) do apply(_G[name], value, false) end
    for _, entry in ipairs(custom or {}) do apply(entry.control, entry.value, true) end
    -- Some modified clients expose scene scaling; original 1.12/2.4/3.3.5 do
    -- not. Apply only a real CVar during first-use/Defaults, never on each login.
    if tonumber(readOptionalCVar(GetCVar, "RenderScale")) then
        SetCVar("RenderScale", .8)
        local control = custom and Options.GetControlForCVar("RenderScale")
        if control then control.value = GetCVar("RenderScale"); control.newValue = nil end
    end
    if E.Display.lowSpecs then
        local function syncCustomOverride(key)
            local control = custom and Options.GetControlForCVar(key)
            if control then
                control.value = control.GetCurrentValue and control:GetCurrentValue() or GetCVar(key)
                control.newValue = nil
            end
        end
        ImitoLowSpecsPrevious = ImitoLowSpecsPrevious or {}
        for key, value in pairs(E.Display.overrides or {}) do
            local previous = GetCVar(key)
            if previous ~= nil then
                if ImitoLowSpecsPrevious[key] == nil then ImitoLowSpecsPrevious[key] = previous end
                SetCVar(key, value)
                syncCustomOverride(key)
            end
        end
        if custom and GetCVar("groundEffectDist_raid") ~= nil then
            SetCVar("groundEffectDist_raid", "0")
            syncCustomOverride("groundEffectDist_raid")
        end
    end
    if VideoOptionsEffectsPanel_Refresh then VideoOptionsEffectsPanel_Refresh(VideoOptionsEffectsPanel) end
    ImitoGraphicsDefaultsApplied = token
end

allowCoaUnlimitedForeground = function()
    if not (E.Display and E.Display.coaUnlimitedForeground == true) or not Options or
       type(Options.GetControlForCVar) ~= "function" then return end
    local control = Options.GetControlForCVar("MaxFPS")
    if not control or control.cvar ~= "MaxFPS" or
       type(control.GetMinMaxValues) ~= "function" or
       type(control.SetMinMaxValues) ~= "function" or
       type(control.SetDisplayValue) ~= "function" then return end
    local minimum, maximum = control:GetMinMaxValues()
    if minimum ~= 15 or maximum ~= 300 then return end
    -- CoA's native refresh clamps engine0 to15 and queues it for Apply, even
    -- when only resolution changed. Represent0 so that refresh stays faithful
    -- to the CVar. Keep native Apply/Cancel and deliberate FPS choices intact.
    control:SetMinMaxValues(0, maximum)
    local low = _G[control:GetName() .. "Low"]
    if low then low:SetText("0") end
end

function Video:Initialize()
    if self.initialized then return end
    local dropdown = VideoOptionsResolutionPanelResolutionDropDown
    local panel = VideoOptionsResolutionPanel
    if not dropdown or not panel or type(panel.okay) ~= "function" then return end
    self.initialized = true
    allowCoaUnlimitedForeground()
    dropdown.restart = true
    dropdown.GetValue = function() return GetCVar("gxResolution") end
    dropdown.SetValue = function(_, value)
        setResolution(value)
    end
    dropdown.RefreshValue = refresh
    -- The original panel applies controls in unspecified table order. Set the
    -- window flags afterwards so a stale Maximized checkbox cannot undo them.
    local originalOkay = panel.okay
    panel.okay = function(...)
        local requested = dropdown.newValue
        local changed = valid(requested) and requested ~= GetCVar("gxResolution")
        local windowPending = GetCVar("gxWindow")~="1" or GetCVar("gxMaximize")~="0" or
            VideoOptionsResolutionPanelWindowed and VideoOptionsResolutionPanelWindowed.newValue~=nil or
            VideoOptionsResolutionPanelMaximized and VideoOptionsResolutionPanelMaximized.newValue~=nil
        if (changed or windowPending) and E.DualHud and E.DualHud.active and
                E.DualHud.BeforeDisplayChange and not E.DualHud:BeforeDisplayChange() then return end
        originalOkay(...)
        local windowChanged = GetCVar("gxWindow") ~= "1" or GetCVar("gxMaximize") ~= "0"
        if changed or windowChanged then
            SetCVar("gxWindow", "1")
            SetCVar("gxMaximize", "0")
            setResolution(requested)
            syncWindowControl(VideoOptionsResolutionPanelWindowed, "1")
            syncWindowControl(VideoOptionsResolutionPanelMaximized, "0")
            VideoOptionsFrame.gxRestart = true
        end
    end
    -- These desktop window switches conflict with the Android fitted viewport.
    -- Keep resolution and quality controls; window management is automatic.
    for _, name in ipairs({"VideoOptionsResolutionPanelWindowed", "VideoOptionsResolutionPanelMaximized",
                          "VideoOptionsResolutionPanelDisableResize"}) do
        local control = _G[name]
        if control then control:Hide() end
    end
    refresh(dropdown)
end
