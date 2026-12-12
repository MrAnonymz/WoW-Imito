-- Zoom the native map, retaining its original textures, quest markers and clicks.
local E = ImitoLegacy
local M = {zoom=1,x=0,y=0}
E.Map = M

function M:Apply()
    if not self.original then return end
    local selected=WORLDMAP_SETTINGS and WORLDMAP_SETTINGS.selectedQuest
    local questID=WORLDMAP_SETTINGS and WORLDMAP_SETTINGS.selectedQuestId
    if selected and WorldMapBlobFrame then WorldMapBlobFrame:DrawQuestBlob(questID,false) end
    local scale=self.original.scale*self.zoom
    local limitX=UIParent:GetWidth()*(self.zoom-1)/2
    local limitY=UIParent:GetHeight()*(self.zoom-1)/2
    self.x=math.max(-limitX,math.min(limitX,self.x))
    self.y=math.max(-limitY,math.min(limitY,self.y))
    WorldMapFrame:ClearAllPoints()
    WorldMapFrame:SetScale(scale)
    WorldMapFrame:SetWidth(self.original.width); WorldMapFrame:SetHeight(self.original.height)
    local uiScale=UIParent:GetEffectiveScale()
    WorldMapFrame:SetPoint("CENTER",UIParent,"CENTER",self.x*uiScale/scale,self.y*uiScale/scale)
    -- QuestPOIFrame caches its drawn polygon in screen coordinates. The native
    -- map uses this same hide/recalculate/redraw sequence after dragging.
    if WorldMapBlobFrame then
        WorldMapBlobFrame.xRatio=nil
        if WorldMapBlobFrame_CalculateHitTranslations then WorldMapBlobFrame_CalculateHitTranslations() end
        if selected and not selected.completed then WorldMapBlobFrame:DrawQuestBlob(questID,true) end
    end
    self.label:SetText(string.format("%d%%",self.zoom*100))
    self.pan:EnableMouse(self.zoom>1)
end

function M:Zoom(delta,focusX,focusY)
    local previous=self.zoom
    self.zoom=math.max(1,math.min(3,self.zoom+delta))
    -- Keep the point under the gesture fixed in screen space, including when
    -- the player has already panned. Button zoom uses the viewport centre.
    local ratio=self.zoom/previous
    focusX,focusY=focusX or 0,focusY or 0
    self.x=focusX-(focusX-self.x)*ratio
    self.y=focusY-(focusY-self.y)*ratio
    if self.zoom==1 then self.x,self.y=0,0 end
    self:Apply()
end

function M:Open()
    if self.original then return end
    self.original={scale=WorldMapFrame:GetScale(),width=WorldMapFrame:GetWidth(),
        height=WorldMapFrame:GetHeight(),clamped=WorldMapFrame:IsClampedToScreen(),points={}}
    -- Native Wrath clamps oversized frames into the upper-right corner.
    -- Our own pan bounds replace that behaviour while zoom is active.
    WorldMapFrame:SetClampedToScreen(false)

    self.zoom,self.x,self.y=1,0,0
    self.label:SetText("100%")
    self.pan:EnableMouse(false)
    self.pan:Show();self.toolbar:Show()
    -- OnHide resets the tracker POIs to the current zone. Reopening the same
    -- zone need not produce a new map or quest event. Rebuild with the client's
    -- own quest selection, checkbox and map size on every open.
    if WorldMapFrame_DisplayQuests and WatchFrame then
        if WorldMapQuestShowObjectives and WorldMapQuestShowObjectives_Toggle and GetCVarBool then
            local enabled = GetCVarBool("questPOI")
            WorldMapQuestShowObjectives:SetChecked(enabled)
            WorldMapQuestShowObjectives_Toggle()
        end
        if WatchFrame.showObjectives then
            WorldMapFrame_DisplayQuests(WORLDMAP_SETTINGS and WORLDMAP_SETTINGS.selectedQuestId)
        end
    end
end

function M:Close()
    self.pan:Hide();self.toolbar:Hide();self.drag=nil
    local old=self.original
    if not old then return end
    self.original=nil
    WorldMapFrame:SetClampedToScreen(old.clamped)
    WorldMapFrame:SetScale(old.scale)
    WorldMapFrame:SetWidth(old.width);WorldMapFrame:SetHeight(old.height)
    WorldMapFrame:ClearAllPoints()
    WorldMapFrame:SetAllPoints(UIParent)
end

function M:Initialize()
    if self.toolbar or not WorldMapFrame then return end
    -- Original 1.12 invalidates WorldMapButton's derived bounds for one
    -- update after a scale change, even though its detail frame is resolved.
    -- Defer native hover calculations until the native layout is ready. Do
    -- not hide errors or replace zone clicks/highlights with a custom map.
    if WorldMapButton then
        local update=WorldMapButton:GetScript("OnUpdate")
        if update then WorldMapButton:SetScript("OnUpdate",function()
            local x,y=WorldMapButton:GetCenter()
            if x and y then update() end
        end) end
    end
    local pan=CreateFrame("Frame",nil,UIParent)
    self.pan=pan;pan:SetAllPoints(UIParent)
    -- Wrath hides UIParent while its full map is open. These controls must
    -- remain independent, just as the native full map itself does.
    pan:SetParent(nil);pan:SetScale(UIParent:GetEffectiveScale())
    -- SetParent resets strata/level in the real 3.3.5 client.
    pan:SetFrameStrata("FULLSCREEN_DIALOG")
    pan:EnableMouseWheel(true)
    pan:SetScript("OnMouseWheel",function(_,delta)
        delta=delta or arg1
        local x,y=GetCursorPosition();local scale=UIParent:GetEffectiveScale()
        self:Zoom(delta*.25,x/scale-UIParent:GetWidth()/2,y/scale-UIParent:GetHeight()/2)
    end)
    pan:SetScript("OnMouseDown",function(_,button)
        button=button or arg1
        if button~="LeftButton" then return end
        local x,y=GetCursorPosition();self.drag={x=x,y=y,ox=self.x,oy=self.y}
    end)
    pan:SetScript("OnMouseUp",function() self.drag=nil end)
    pan:SetScript("OnUpdate",function()
        if not self.drag then return end
        local x,y=GetCursorPosition();local scale=UIParent:GetEffectiveScale()
        self.x=self.drag.ox+(x-self.drag.x)/scale
        self.y=self.drag.oy+(y-self.drag.y)/scale;self:Apply()
    end)
    local toolbar=CreateFrame("Frame",nil,UIParent)
    self.toolbar=toolbar;toolbar:EnableMouse(true)
    toolbar:SetParent(nil);toolbar:SetScale(UIParent:GetEffectiveScale())
    toolbar:SetFrameStrata("TOOLTIP");toolbar:SetFrameLevel(100)
    toolbar:SetWidth(370);toolbar:SetHeight(42);toolbar:SetPoint("BOTTOM",UIParent,"BOTTOM",0,8)
    toolbar:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",
        edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",tile=true,tileSize=16,edgeSize=12,
        insets={left=3,right=3,top=3,bottom=3}})
    toolbar:SetBackdropColor(.02,.02,.02,.96)
    local function button(text,x,width,click)
        local b=CreateFrame("Button",nil,toolbar,"UIPanelButtonTemplate")
        b:SetPoint("LEFT",toolbar,"LEFT",x,0);b:SetWidth(width);b:SetHeight(34)
        E:Text(b,text);b:SetScript("OnClick",click);return b
    end
    button("-",6,44,function() self:Zoom(-.25) end)
    button("+",54,44,function() self:Zoom(.25) end)
    self.label=toolbar:CreateFontString(nil,"OVERLAY","GameFontNormal")
    self.label:SetPoint("LEFT",toolbar,"LEFT",105,0)
    button("Reset",162,78,function() self.zoom=1;self.x=0;self.y=0;self:Apply() end)
    button("Close",246,116,function() HideUIPanel(WorldMapFrame) end)
    if WorldMapQuestShowObjectives then
        toolbar:SetWidth(474)
        button("Quests",366,102,function() WorldMapQuestShowObjectives:Click() end)
    end
    ImitoLegacy:Hook(WorldMapFrame,"OnShow",function() self:Open() end)
    ImitoLegacy:Hook(WorldMapFrame,"OnHide",function() self:Close() end)
    -- At normal size native quest/zone clicks work. Above 100%, drag moves
    -- the enlarged map; Reset restores the original native interaction.
    pan:Hide();toolbar:Hide()
    if WorldMapFrame:IsShown() then self:Open() end
end
