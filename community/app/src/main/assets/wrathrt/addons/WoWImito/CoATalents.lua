-- CoA talents on touch. CATalentBaseMixin:OnClick learns a rank on a left click
-- and removes one on a right click. On a phone the first tap therefore spends the point before
-- the tooltip can be read, and Imito turns a double tap into a right click (= remove).
-- Touch UI here: one tap = tooltip + Learn / Unlearn button under it, double tap = learn,
-- a tap elsewhere hides both.
-- Mouse/controller clicks, chat links and the build creator keep the native behaviour.
local E=WoWImito
if not E then return end
local DOUBLE_TAP=0.8          -- seconds; Imito sends the second tap of a double tap as a right click
local wrapped={}
local armed,armedAt,armedClick
local panel
local learn,remove

local function touch() return E.touchUI and true or false end
local function canAdd(b) return b.entry and C_CharacterAdvancement and C_CharacterAdvancement.CanAddByEntryID and
    C_CharacterAdvancement.CanAddByEntryID(b.entry.ID,1) and true or false end
local function canRemove(b) return b.entry and C_CharacterAdvancement and C_CharacterAdvancement.CanRemoveByEntryID and
    C_CharacterAdvancement.CanRemoveByEntryID(b.entry.ID) and true or false end

local function show(frame,value) if value then frame:Show() else frame:Hide() end end
local function hidePanel()
    armed,armedAt,armedClick=nil,nil,nil
    if panel then panel:Hide() end
end
local function newButton(parent,label,onClick)
    local b=CreateFrame("Button",nil,parent,"UIPanelButtonTemplate")
    b:SetWidth(120);b:SetHeight(28);b:RegisterForClicks("LeftButtonUp");E:Text(b,label);b:SetScript("OnClick",onClick)
    if E.FitButtonLabel then E:FitButtonLabel(b) end
    return b
end
local function over(frame)
    if not frame or not frame:IsVisible() then return false end
    if frame.IsMouseOver then return frame:IsMouseOver() and true or false end
    local left,right,top,bottom=frame:GetLeft(),frame:GetRight(),frame:GetTop(),frame:GetBottom()
    if not left then return false end
    local x,y=GetCursorPosition();local scale=frame:GetEffectiveScale()
    x,y=x/scale,y/scale
    return x>=left and x<=right and y>=bottom and y<=top
end
-- Only the buttons, right under the talent tooltip. No panel background.
local function createPanel()
    panel=CreateFrame("Frame","ImitoTalentButtons",UIParent)
    panel:SetFrameStrata("TOOLTIP");panel:SetFrameLevel(50);panel:SetClampedToScreen(true)
    panel:SetWidth(244);panel:SetHeight(28)
    panel.learn=newButton(panel,"Learn",function() if armed then learn(armed) end end)
    panel.remove=newButton(panel,"Unlearn",function() if armed then remove(armed) end end)
    local elapsed=0
    panel:SetScript("OnUpdate",function(_,dt)
        elapsed=elapsed+(dt or arg1 or 0);if elapsed<.1 then return end;elapsed=0
        -- A tap elsewhere moves the cursor off the talent and off these buttons.
        if not armed or not armed:IsVisible() or (InCombatLockdown and InCombatLockdown()) or
            not (over(armed) or over(panel.learn) or over(panel.remove)) then
            if armed and GameTooltip:IsShown() and GameTooltip:IsOwned(armed) then GameTooltip:Hide() end
            hidePanel()
        end
    end)
    panel:Hide()
end
local function refresh(b)
    if not panel then createPanel() end
    local add,rem=canAdd(b),canRemove(b)
    show(panel.learn,add);show(panel.remove,rem)
    panel.learn:ClearAllPoints();panel.remove:ClearAllPoints()
    panel.learn:SetPoint("TOPLEFT",panel,"TOPLEFT",0,0)
    if add then panel.remove:SetPoint("TOPLEFT",panel.learn,"TOPRIGHT",4,0)
    else panel.remove:SetPoint("TOPLEFT",panel,"TOPLEFT",0,0) end
    panel:ClearAllPoints()
    if GameTooltip:IsShown() and GameTooltip:IsOwned(b) then
        panel:SetPoint("TOPLEFT",GameTooltip,"BOTTOMLEFT",0,-2)
    else panel:SetPoint("TOPLEFT",b,"BOTTOMLEFT",0,-2) end
    show(panel,add or rem)
end
local function preview(b,click)
    armed,armedAt,armedClick=b,GetTime(),click
    if b.OnEnter then b:OnEnter() end   -- the talent's own tooltip
    refresh(b)
end
-- After a learn/remove the node updates from the server; show its new rank and tooltip.
local pending
local function refreshSoon(b)
    pending=pending or CreateFrame("Frame")
    local wait=0
    pending:SetScript("OnUpdate",function(self,dt)
        wait=wait+(dt or arg1 or 0);if wait<.3 then return end
        self:SetScript("OnUpdate",nil)
        if armed==b and b:IsVisible() then
            if b.OnEnter then b:OnEnter() end
            refresh(b)
        end
    end)
end
learn=function(b)
    local click=armed==b and armedClick
    if not click then return end
    click(b,"LeftButton")
    armedAt=nil            -- a further quick tap previews again instead of learning twice
    refreshSoon(b)
end
remove=function(b)
    local click=armed==b and armedClick
    if not click then return end
    click(b,"RightButton")
    armedAt=nil
    refreshSoon(b)
end

local function touchClick(self,original,button,...)
    if not touch() or not self.entry or IsModifiedClick() or
        (BuildCreatorUtil and BuildCreatorUtil.IsPickingSpells and BuildCreatorUtil.IsPickingSpells()) then
        return original(self,button,...)
    end
    local quick=armed==self and armedAt and GetTime()-armedAt<=DOUBLE_TAP
    if quick then
        armedClick=original
        if canAdd(self) then learn(self) else preview(self,original) end
        return
    end
    if button=="RightButton" then
        if panel and panel:IsShown() then hidePanel() end
        return original(self,button,...)
    end
    preview(self,original)
end
local function patch(name)
    local mixin=_G[name]
    if type(mixin)~="table" or type(mixin.OnClick)~="function" or wrapped[mixin.OnClick] then return end
    local original=mixin.OnClick
    local function onClick(self,button,...) return touchClick(self,original,button,...) end
    wrapped[onClick]=true
    mixin.OnClick=onClick
end
local NAMES={"CATalentBaseMixin","CATalentChoiceBaseMixin","CoATalentButtonMixin","CoATalentButtonSquareMixin",
    "CoATalentButtonCircleMixin","CoATalentButtonHexMixin","CoATalentButtonDiamondMixin","CoATalentChoiceButtonMixin"}
local function patchAll() for _,name in ipairs(NAMES) do patch(name) end end
patchAll()
-- The CoA talent window loads on demand and copies these mixins into its buttons;
-- patch again in case a login hot patch replaced the base mixin before that.
local events=CreateFrame("Frame")
events:RegisterEvent("ADDON_LOADED");events:RegisterEvent("PLAYER_LOGIN")
events:SetScript("OnEvent",function() patchAll() end)
