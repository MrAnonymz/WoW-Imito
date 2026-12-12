-- Only the presentation of action buttons already replaced by Imito.
-- Keep native action events, attributes, parents, paging and game rules intact.
local E, F = WoWImito, WoWImitoForever
-- Keep the fitted bottom touch row in place during automatic native refreshes.
if E.NativeBars then E.NativeBars.stabilizeBottomBar = true end
local managed = setmetatable({}, {__mode="k"})
local updateManager
function F.ApplyPresentationSettings()
    if not E.touchUI or not E.db or InCombatLockdown() then return end
    if not E.db.foreverHiddenBarHints then
        local complete = true
        -- Imito has its own tutorial and bag control. Keep native cooldown
        -- numbers, quest tracking, names and class/vehicle features available.
        for _, name in ipairs({"showTutorials", "displayFreeBagSlots"}) do
            local ok, value = pcall(GetCVar, name)
            if ok and value ~= nil and value ~= "0" then
                if not pcall(SetCVar, name, "0") then complete = false end
            end
        end
        if complete then E.db.foreverHiddenBarHints = true end
    end
end
local function hidden(button)
    return E.touchUI and managed[button] and
        (not button.IsForbidden or not button:IsForbidden()) and
        button:GetEffectiveAlpha() == 0
end
local function stopUpdates(manager, button)
    if hidden(button) then manager:UnregisterFrame(button) end
end
function F.SuppressHiddenPresentation()
    if not E.touchUI or InCombatLockdown() then return end
    local manager = ActionBarButtonUpdateFrame
    if manager and manager.UnregisterFrame and manager.RegisterFrame and updateManager ~= manager then
        updateManager = manager
        -- Modern action buttons use a shared dispatcher, even when their own
        -- OnUpdate script is unset. Its callback only updates checked/flash art.
        hooksecurefunc(manager, "RegisterFrame", stopUpdates)
    end
    for _, prefix in ipairs({"ActionButton", "MultiBarBottomLeftButton", "MultiBarBottomRightButton"}) do
        for index = 1, 12 do
            local button = _G[prefix .. index]
            if button and not (button.IsForbidden and button:IsForbidden()) then
                if not managed[button] then
                    managed[button] = true
                    hooksecurefunc(button, "SetAlpha", function(b)
                        -- If another presentation makes it visible, resume the
                        -- native dispatcher rather than leaving stale visuals.
                        if updateManager and not hidden(b) and b.needsUpdate then
                            updateManager:RegisterFrame(b)
                        end
                    end)
                end
                button:SetAlpha(0)
                button:EnableMouse(false)
                if manager and manager.UnregisterFrame then stopUpdates(manager, button) end
            end
        end
    end
end
