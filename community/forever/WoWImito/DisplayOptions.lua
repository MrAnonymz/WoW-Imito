-- Extend only the native resolution control. Its Apply / Cancel / Revert
-- transaction and C_VideoOptions.SetGameWindowSize remain Blizzard's own.
local E, F = WoWImito, WoWImitoForever
function F.InstallDisplayOptions()
    if F.displayOptionsInstalled or not SettingsControlMixin or not Settings then return end
    F.displayOptionsInstalled = true
    hooksecurefunc(SettingsControlMixin, "Init", function(control, initializer)
        local setting = initializer.GetSetting and initializer:GetSetting()
        if not setting or setting:GetVariable() ~= "PROXY_RESOLUTION" or
                not initializer.data or initializer.imitoDisplayOptions then return end
        initializer.imitoDisplayOptions = true
        local original = initializer.data.options
        initializer.data.options = function()
            local display = E.Display
            if not display or not display.resolutions then
                return type(original) == "function" and original() or original
            end
            local container = Settings.CreateControlTextContainer()
            local seen = {}
            local function add(value)
                if type(value) ~= "string" or seen[value] then return end
                seen[value] = true
                container:Add(value, value)
            end
            for _, value in ipairs(display.resolutions) do add(value) end
            -- Keep a deliberate custom size selectable as well.
            add(setting:GetValue())
            return container:GetData()
        end
    end)
end
F.InstallDisplayOptions()
local events = CreateFrame("Frame")
events:RegisterEvent("ADDON_LOADED")
events:SetScript("OnEvent", F.InstallDisplayOptions)
