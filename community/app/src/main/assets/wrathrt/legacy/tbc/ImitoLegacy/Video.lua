-- Native 1.12 / 2.4 Options with device-sized window choices. No changes to
-- combat input or global video APIs; Cancel never commits a pending size.
local E = ImitoLegacy
local dropdown = OptionsFrameResolutionDropDown
if not dropdown or not OptionsFrame_Save or not OptionsFrameResolutionDropDown_OnLoad then return end
local pending
local function choices()
    local values, seen = {}, {}
    for _, value in ipairs(E.Display and E.Display.resolutions or {GetScreenResolutions()}) do
        if not seen[value] then table.insert(values, value); seen[value] = true end
    end
    local current = GetCVar("gxResolution")
    if current and not seen[current] then table.insert(values, current) end
    return values
end
local function menu()
    for _, value in ipairs(choices()) do
        local size = value
        local info = {text=size, value=size, checked=size==(pending or GetCVar("gxResolution"))}
        info.func = function()
            pending = size
            UIDropDownMenu_SetText(size, dropdown)
        end
        UIDropDownMenu_AddButton(info)
    end
end
local onLoad = OptionsFrameResolutionDropDown_OnLoad
function OptionsFrameResolutionDropDown_OnLoad()
    onLoad()
    pending = nil
    UIDropDownMenu_Initialize(dropdown, menu)
    UIDropDownMenu_SetText(GetCVar("gxResolution"), dropdown)
end
local save = OptionsFrame_Save
function OptionsFrame_Save()
    local desired = pending or GetCVar("gxResolution")
    if E.DualHud and E.DualHud.active and E.DualHud.BeforeDisplayChange and
            (desired~=GetCVar("gxResolution") or GetCVar("gxWindow")~="1" or GetCVar("gxMaximize")~="0") and
            not E.DualHud:BeforeDisplayChange() then return end
    -- The original Save expects an index into the engine's mode list, not our
    -- additional window sizes. Supply a real index and then apply the window.
    local native = {GetScreenResolutions()}
    local index = GetCurrentResolution()
    dropdown.selectedID = native[index or 0] and index or 1
    save()
    local changed = desired ~= GetCVar("gxResolution") or
            GetCVar("gxWindow") ~= "1" or GetCVar("gxMaximize") ~= "0"
    SetCVar("gxWindow", "1")
    SetCVar("gxMaximize", "0")
    SetCVar("gxResolution", desired)
    pending = nil
    if changed then RestartGx() end
    UIDropDownMenu_SetText(desired, dropdown)
end
