-- Keep the familiar touch toolbar while leaving the modern map canvas,
-- quest pins and drag handling entirely with Blizzard's native map.
local E, F = WoWImito, WoWImitoForever
local M = {}
E.Map = M

local function canvas()
    local map = WorldMapFrame
    local scroll = map and map.ScrollContainer
    if scroll and scroll.zoomLevels and #scroll.zoomLevels > 0 then return scroll end
end

function M:UpdateZoom()
    if not self.toolbar or not self.toolbar:IsShown() then return end
    local scroll = canvas()
    local text = "100%"
    if scroll then
        local minimum = scroll:GetScaleForMinZoom()
        if minimum > 0 then text = string.format("%d%%", scroll:GetCanvasScale() / minimum * 100 + .5) end
    end
    if self.label:GetText() ~= text then self.label:SetText(text) end
    self.minus:SetEnabled(scroll ~= nil and not scroll:IsAtMinZoom())
    self.plus:SetEnabled(scroll ~= nil and not scroll:IsAtMaxZoom())
    self.reset:SetEnabled(scroll ~= nil)
end

function M:Layout()
    if not self.toolbar then return end
    -- Independent of the fitted map's scale: Close remains a large touch
    -- target in both native map modes, also after changing resolution/UI scale.
    local fit = math.min(1, math.max(1, UIParent:GetWidth() - 16) / 440)
    self.toolbar:SetScale(UIParent:GetEffectiveScale() * fit)
    self.toolbar:ClearAllPoints()
    self.toolbar:SetPoint("BOTTOM", UIParent, "BOTTOM", 0, 8 / fit)
end

function M:Zoom(direction)
    if not canvas() then return end
    if direction > 0 then WorldMapFrame:ZoomIn() else WorldMapFrame:ZoomOut() end
    self:UpdateZoom()
end

function M:Initialize()
    if not self.events then
        self.events = F.CreateFrame("Frame")
        for _, event in ipairs({"ADDON_LOADED", "DISPLAY_SIZE_CHANGED", "UI_SCALE_CHANGED"}) do
            self.events:RegisterEvent(event)
        end
        self.events:SetScript("OnEvent", function()
            if not M.toolbar then M:Initialize() else M:Layout() end
        end)
    end
    local map = WorldMapFrame
    if self.toolbar or not map then return end
    local toolbar = F.CreateFrame("Frame", nil, UIParent)
    self.toolbar = toolbar
    -- Like the classic toolbar, keep it visible if the map hides UIParent.
    toolbar:SetParent(nil)
    toolbar:SetFrameStrata("TOOLTIP"); toolbar:SetFrameLevel(100)
    toolbar:EnableMouse(true); toolbar:SetSize(440, 56)
    toolbar:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",
        edgeFile="Interface\\Tooltips\\UI-Tooltip-Border", tile=true, tileSize=16, edgeSize=12,
        insets={left=3, right=3, top=3, bottom=3}})
    toolbar:SetBackdropColor(.02, .02, .02, .96)
    local function button(text, x, width, click)
        local b = F.CreateFrame("Button", nil, toolbar, "UIPanelButtonTemplate")
        b:SetPoint("LEFT", toolbar, "LEFT", x, 0); b:SetSize(width, 44)
        E:Text(b, text); b:SetScript("OnClick", click)
        return b
    end
    self.minus = button("-", 6, 54, function() M:Zoom(-1) end)
    self.plus = button("+", 66, 54, function() M:Zoom(1) end)
    self.label = toolbar:CreateFontString(nil, "OVERLAY", "GameFontNormal")
    self.label:SetPoint("LEFT", toolbar, "LEFT", 128, 0)
    self.reset = button("Reset", 190, 98, function()
        if canvas() then map:ResetZoom(); M:UpdateZoom() end
    end)
    self.closeButton = button("Close", 294, 140, function()
        -- Use the same close action as the native X, including panel cleanup.
        local close = map.CloseButton or map.closeButton or map.BorderFrame and map.BorderFrame.CloseButton
        if close and close.Click then close:Click("LeftButton", false) else HideUIPanel(map) end
    end)
    local function open()
        M:Layout(); toolbar:Show(); M:UpdateZoom()
    end
    map:HookScript("OnShow", open)
    map:HookScript("OnHide", function() toolbar:Hide() end)
    if map.OnCanvasScaleChanged then hooksecurefunc(map, "OnCanvasScaleChanged", function() M:UpdateZoom() end) end
    toolbar:Hide()
    if map:IsShown() then open() end
end
