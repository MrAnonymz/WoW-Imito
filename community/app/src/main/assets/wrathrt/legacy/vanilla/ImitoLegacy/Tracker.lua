-- Keep the original quest text/events, bounded to the same right-edge viewport
-- as Wrath. Long watch lists scroll instead of covering the spell buttons.
local E=ImitoLegacy
local T={offset=0}
E.Tracker=T

function T:Scroll(delta)
    self.offset=math.max(0,math.min(self.limit or 0,(self.offset or 0)+delta))
    self.viewport:SetVerticalScroll(self.offset)
    if not self.settingSlider then
        self.settingSlider=true;self.slider:SetValue(self.offset);self.settingSlider=false
    end
end

function T:Update()
    if not self.viewport or self.updating then return end
    self.updating=true
    local sx,sy=UIParent:GetWidth()/E.WIDTH,UIParent:GetHeight()/E.HEIGHT
    local unit=math.min(sx,sy)
    local width,height=320*sx,200*sy
    self.viewport:ClearAllPoints()
    self.viewport:SetPoint("TOPRIGHT",UIParent,"TOPRIGHT",0,-250*sy)
    self.viewport:SetWidth(width);self.viewport:SetHeight(height)
    QuestWatchFrame:ClearAllPoints()
    QuestWatchFrame:SetPoint("TOPLEFT",self.viewport,"TOPLEFT",0,0)
    QuestWatchFrame:SetWidth(width-20*unit)
    local total=0
    for i=1,(MAX_QUESTWATCH_LINES or 30) do
        local line=getglobal("QuestWatchLine"..i)
        if line and line:IsShown() then
            local font,_,flags=line:GetFont()
            if font then line:SetFont(font,math.max(10,18*unit),flags) end
            line:SetWidth(width-22*unit);line:SetHeight(0)
            line:ClearAllPoints();line:SetPoint("TOPLEFT",QuestWatchFrame,"TOPLEFT",0,-total)
            total=total+math.max(13*unit,line:GetHeight())+3*unit
        end
    end
    QuestWatchFrame:SetHeight(math.max(1,total))
    self.limit=math.max(0,total-height)
    self.slider:ClearAllPoints()
    self.slider:SetPoint("TOPRIGHT",self.viewport,"TOPRIGHT",-2,0)
    self.slider:SetPoint("BOTTOMRIGHT",self.viewport,"BOTTOMRIGHT",-2,0)
    self.slider:SetWidth(math.max(12,16*unit));self.slider:SetMinMaxValues(0,self.limit)
    if self.limit>0 then self.slider:Show() else self.slider:Hide() end
    self:Scroll(0)
    if QuestWatchFrame:IsShown() and total>0 then self.viewport:Show() else self.viewport:Hide() end
    self.updating=false
end

function T:Initialize()
    if self.viewport or not QuestWatchFrame then return end
    local v=CreateFrame("ScrollFrame","ImitoLegacyQuestViewport",UIParent)
    self.viewport=v;v:SetFrameStrata("LOW");v:EnableMouseWheel(true)
    v:SetScript("OnMouseWheel",function(_,delta) T:Scroll(-(delta or arg1)*36) end)
    QuestWatchFrame:SetParent(v);v:SetScrollChild(QuestWatchFrame)
    local s=CreateFrame("Slider",nil,v)
    self.slider=s;s:SetOrientation("VERTICAL");s:SetValueStep(1)
    s:SetThumbTexture("Interface\\Buttons\\UI-ScrollBar-Knob")
    s:GetThumbTexture():SetWidth(14);s:GetThumbTexture():SetHeight(28)
    s:SetScript("OnValueChanged",function(_,value)
        if not T.settingSlider then T.offset=value or arg1;v:SetVerticalScroll(T.offset) end
    end)
    ImitoLegacy.HookGlobal("QuestWatch_Update",function() T:Update() end)
    ImitoLegacy.HookGlobal("UIParent_ManageFramePositions",function() T:Update() end)
    self:Update()
end
