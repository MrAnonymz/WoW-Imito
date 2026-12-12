-- Preserve native objective modules, quest buttons and event handlers inside
-- Imito's scroll viewport. No quest decisions or protected actions are replaced.
local E, F = WoWImito, WoWImitoForever
local UI = E.UI

function F.ObjectivesHeight(frame)
    local height, count = frame.topModulePadding or 38, 0
    for _, module in ipairs(frame.modules or {}) do
        local used = module:GetContentsHeight()
        if used > 0 then
            if count > 0 then height = height + (frame.moduleSpacing or 10) end
            height, count = height + used, count + 1
        end
    end
    return height + (frame.bottomModulePadding or 10), count > 0
end

function UI:UpdateTracker()
    local frame = ObjectiveTrackerFrame
    if not self.foreverTracker or not frame or self.layingOutTracker then return end
    local height, content = F.ObjectivesHeight(frame)
    local active = content and frame:IsShown()
    local scaled = height * frame:GetScale()
    local viewport = self.tracker:GetHeight()
    if self.trackerLastHeight == scaled and self.trackerLastViewport == viewport and self.trackerActive == active then return end
    self.trackerLastHeight, self.trackerLastViewport, self.trackerActive = scaled, viewport, active
    self.trackerMax = math.max(0, scaled - viewport)
    self.trackerSlider:SetMinMaxValues(0, self.trackerMax)
    self.trackerSlider:SetShown(active and self.trackerMax > 0)
    self.tracker:EnableMouse(active)
    self.tracker:EnableMouseWheel(active)
    if active then self:ScrollTracker(0)
    else self.trackerOffset = 0; self.tracker:SetVerticalScroll(0) end
    if not InCombatLockdown() and math.abs(frame:GetHeight() - height) > .1 then frame:SetHeight(height) end
end

function UI:LayoutTracker()
    local frame = ObjectiveTrackerFrame
    if not E.touchUI or not self.tracker or not frame or InCombatLockdown() or self.layingOutTracker or frame.isInEditMode then return end
    self.layingOutTracker = true
    if not self.foreverTracker then
        self.foreverTracker = true
        frame.ignoreFramePositionManager = true
        if frame.layoutParent then frame.layoutParent:RemoveManagedFrame(frame) end
        -- Native modules otherwise omit rows beyond the available height.
        -- Their full content is clipped/scrolled by our real ScrollFrame.
        local available = frame.GetAvailableHeight
        frame.GetAvailableHeight = function(f)
            if E.touchUI then return 16384 end
            return available(f)
        end
        hooksecurefunc(frame, "Update", function() UI:UpdateTracker() end)
        hooksecurefunc(frame, "UpdateHeight", function()
            if E.touchUI and not InCombatLockdown() and not UI.layingOutTracker then
                local height = F.ObjectivesHeight(frame)
                if math.abs(frame:GetHeight() - height) > .1 then frame:SetHeight(height) end
            end
        end)
        hooksecurefunc(frame, "ApplySystemAnchor", function() UI:LayoutTracker() end)
    end
    E:Point(self.tracker, 1272, 310, 400, 200)
    local sx, sy = UIParent:GetWidth() / 1672, UIParent:GetHeight() / 941
    local scale = math.min(1.14, (self.tracker:GetWidth() - 24 * sx) / 295)
    frame:SetParent(self.tracker)
    frame:SetScale(scale)
    frame:SetClampedToScreen(false)
    frame:SetWidth(260)
    self.tracker:SetScrollChild(frame)
    frame:ClearAllPoints()
    frame:SetPoint("TOPLEFT", self.tracker, "TOPLEFT", 30, 0)
    self.tracker:SetClipsChildren(true)
    self.trackerSlider:ClearAllPoints()
    self.trackerSlider:SetPoint("TOPRIGHT", self.tracker, "TOPRIGHT", 0, -12 * sy)
    self.trackerSlider:SetPoint("BOTTOMRIGHT", self.tracker, "BOTTOMRIGHT", 0, 12 * sy)
    self.trackerSlider:SetWidth(24 * sx)
    self.trackerSlider:GetThumbTexture():SetSize(24 * sx, 36 * sy)
    self.layingOutTracker = false
    frame:Update()
    self:UpdateTracker()
end

local events = CreateFrame("Frame")
events:RegisterEvent("ADDON_LOADED")
events:RegisterEvent("PLAYER_ENTERING_WORLD")
events:RegisterEvent("PLAYER_REGEN_ENABLED")
events:SetScript("OnEvent", function()
    C_Timer.After(0, function() if E.initialized then UI:LayoutTracker() end end)
end)
