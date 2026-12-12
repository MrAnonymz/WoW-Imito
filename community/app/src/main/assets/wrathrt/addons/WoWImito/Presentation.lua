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
