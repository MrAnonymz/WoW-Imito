-- Original 2.4.3 panels and API names. The Wrath addon is never loaded here.
local E=ImitoLegacy
function E:Backdrop(frame)
    frame:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",tile=true,tileSize=16,edgeSize=14,insets={left=4,right=4,top=4,bottom=4}})
    frame:SetBackdropColor(.025,.025,.025,.96);frame:SetBackdropBorderColor(.72,.56,.27,1)
end
function E:ScrollMenu(delta)
    local limit=math.max(0,self.menuContent:GetHeight()-self.menuScroll:GetHeight())
    self.menuScroll:SetVerticalScroll(math.max(0,math.min(limit,self.menuScroll:GetVerticalScroll()-delta*(self.menuRowHeight or 38))))
end
function E:MenuNotice(text)
    local f=self.menuNotice
    if not f then
        f=self:Dialog("ImitoLegacyMenuNotice","WoW Imito",440,180);self.menuNotice=f
        f.text=f:CreateFontString(nil,"OVERLAY","GameFontHighlight")
        f.text:SetPoint("TOPLEFT",f,"TOPLEFT",24,-52);f.text:SetWidth(392)
        local close=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
        close:SetPoint("BOTTOM",f,"BOTTOM",0,18);close:SetWidth(150);close:SetHeight(32)
        E:Text(close,"Okay");close:SetScript("OnClick",function() f:Hide() end)
    end
    E:Text(f.text,text);f:Show()
end
local function nativeAddon(name)
    if IsAddOnLoaded(name) then return true end
    local loaded,reason=LoadAddOn(name)
    if not loaded then
        E:MenuNotice("This window needs "..name..". "..(getglobal("ADDON_"..tostring(reason)) or "Check the client's AddOns files."))
    end
    return loaded
end
local function talents()
    if UnitLevel("player")<10 then E:MenuNotice("Talents unlock at level 10.");return end
    if nativeAddon("Blizzard_TalentUI") then ToggleTalentFrame() end
end
local function guild()
    if not IsInGuild() then E:MenuNotice("Join a guild to view its roster and information.");return end
    ToggleFriendsFrame(3)
end
local function panel(name)
    local f=getglobal(name);if not f then E:MenuNotice("This window is not available in this client.");return end
    if f:IsShown() then HideUIPanel(f) else ShowUIPanel(f) end
end
function E:CreateMenu()
    local entries={
        {"Game Menu","Trade_Engineering",function() panel("GameMenuFrame") end},
        {"AddOns","INV_Misc_Book_09",function() E:ShowAddons() end},
        {"Touch UI","Trade_Engineering",function() E:ShowTouchSize() end},
        {"Edit action slots","INV_Misc_Book_09",function() E:ShowActionEditor() end},
        {"Talents","Ability_Marksmanship",talents},
        {"Map",E.ART.."FlatMap.tga",function() ToggleWorldMap() end},
        {"Guild","INV_Shirt_GuildTabard_01",guild},
        {"Friends","INV_Misc_GroupLooking",function() ToggleFriendsFrame(1) end},
        {"Looking for Group","INV_Misc_GroupNeedMore",function() ToggleLFGParentFrame() end},
        {"Character","INV_Chest_Plate04",function() ToggleCharacter("PaperDollFrame") end},
        {"Spellbook","INV_Misc_Book_09",function() ToggleSpellBook(BOOKTYPE_SPELL) end},
        {"Quest Log","INV_Misc_Book_07",function() ToggleQuestLog() end},
        {"Link quest","INV_Misc_Note_01",function() E.Social:Show("quests") end},
        {"Chat language","INV_Misc_Book_11",function() E.Social:Show("languages") end},
        {"Macros","INV_Misc_Note_02",function() if nativeAddon("Blizzard_MacroUI") then ShowMacroFrame();E:InstallMacroAssignment() end end},
        {"Professions","Trade_BlackSmithing",function() E:ShowProfessions() end},
        {"Battlegrounds / Arenas","INV_BannerPVP_02",function() ToggleCharacter("PVPFrame") end},
        {"Bags","INV_Misc_Bag_08",function() OpenAllBags() end},
        {"Raid","INV_Misc_GroupLooking",function() ToggleFriendsFrame(5) end},
        {"Reputation","INV_Misc_Book_11",function() ToggleCharacter("ReputationFrame") end},
        {"Help","INV_Misc_QuestionMark",function() ToggleHelpFrame() end}}
    self.menu=CreateFrame("Frame","ImitoLegacyMenu",UIParent)
    self.menu:SetFrameStrata("DIALOG");self.menu:EnableMouse(true);self:Backdrop(self.menu)
    self.menuScroll=CreateFrame("ScrollFrame",nil,self.menu)
    self.menuContent=CreateFrame("Frame",nil,self.menuScroll)
    self.menuScroll:SetScrollChild(self.menuContent);self.menuScroll:EnableMouseWheel(true)
    self.menuScroll:SetScript("OnMouseWheel",function(_,delta) E:ScrollMenu(delta or arg1) end)
    self.menuRows={}
    for i,entry in ipairs(entries) do
        local b=CreateFrame("Button",nil,self.menuContent)
        local icon=b:CreateTexture(nil,"ARTWORK")
        icon:SetTexture(string.find(entry[2],"\\",1,true) and entry[2] or "Interface\\Icons\\"..entry[2])
        icon:SetWidth(28);icon:SetHeight(28);icon:SetPoint("LEFT",b,"LEFT",8,0)
        local label=b:CreateFontString(nil,"OVERLAY","GameFontNormal")
        label:SetPoint("LEFT",icon,"RIGHT",9,0);label:SetPoint("RIGHT",b,"RIGHT",-5,0)
        label:SetJustifyH("LEFT");E:Text(label,entry[1])
        b.menuIcon,b.menuLabel=icon,label
        self:AddMenuHelp(b,entry[1])
        b:SetHighlightTexture("Interface\\QuestFrame\\UI-QuestTitleHighlight")
        local callback=entry[3];b:SetScript("OnClick",function() E.menu:Hide();callback() end)
        b.imitoMenuTitle=entry[1];self.menuRows[i]=b
    end
    table.insert(UISpecialFrames,"ImitoLegacyMenu");self.menu:Hide()
end
function E:LayoutMenu()
    if not self.menu then return end
    local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
    local unit=math.min(sx,sy);local size=self:GetTouchScale()
    -- Keep comfortable menu targets even with the action buttons at 50%.
    local menuUnit=unit*math.max(1,size)
    local step=math.max(76,88*menuUnit)
    local cardWidth=math.max(240,320*menuUnit)
    local maxWidth=UIParent:GetWidth()-24
    local columns=math.max(1,math.min(3,math.floor((maxWidth-14)/cardWidth)))
    local rows=math.ceil(table.getn(self.menuRows)/columns)
    local menuWidth=math.min(maxWidth,columns*cardWidth+14)
    local menuHeight=math.min(UIParent:GetHeight()-24,rows*step+14)
    local padding=12*unit
    local x=math.max(padding,math.min(112*unit*size,UIParent:GetWidth()-menuWidth-padding))
    local y=math.max(padding,math.min(UIParent:GetHeight()+(260-self.HEIGHT)*unit*size,UIParent:GetHeight()-menuHeight-padding))
    self.menu:ClearAllPoints()
    self.menu:SetPoint("TOPLEFT",UIParent,"TOPLEFT",x,-y)
    self.menu:SetWidth(menuWidth);self.menu:SetHeight(menuHeight)
    if self.LayoutEditor then self.LayoutEditor:Popup(self.menu) end
    self.menuScroll:SetPoint("TOPLEFT",self.menu,"TOPLEFT",7,-7)
    self.menuScroll:SetPoint("BOTTOMRIGHT",self.menu,"BOTTOMRIGHT",-7,7)
    local width=math.max(100,self.menu:GetWidth()-14)
    local cellWidth=width/columns
    self.menuRowHeight,self.menuColumns=step,columns
    self.menuContent:SetWidth(width);self.menuContent:SetHeight(step*rows)
    for i,b in ipairs(self.menuRows) do
        local row=math.floor((i-1)/columns)
        local column=i-1-row*columns
        b:ClearAllPoints();b:SetPoint("TOPLEFT",self.menuContent,"TOPLEFT",column*cellWidth,-row*step)
        b:SetWidth(cellWidth);b:SetHeight(step)
        local iconSize=math.min(step-12,math.max(28,38*menuUnit))
        b.menuIcon:SetWidth(iconSize);b.menuIcon:SetHeight(iconSize)
        local face,_,flags=b.menuLabel:GetFont()
        if face then b.menuLabel:SetFont(face,math.max(14,22*menuUnit),flags) end
        self:LayoutMenuHelp(b,menuUnit)
    end
    self:ScrollMenu(0)
end
function E:SetTouchScale(value)
    if self:Busy() then self:Message("Change UI size after combat.");return false end
    value=tonumber(value);if not value or value~=value then return false end
    self.db.touchScale=math.max(.5,math.min(1.25,math.floor(value*100+.5)/100))
    self:Layout();self:Publish()
    if self.sizeDialog then self.sizeDialog.value:SetText(math.floor(self:GetTouchScale()*100+.5).."%") end
    return true
end
function E:SetSecondSpellRow(enabled)
    if self:Busy() then self:Message("Change UI after combat.");return false end
    self.db.secondSpellRow=not not enabled
    self.selectedAction=nil
    self:Layout();self:Refresh();self:Publish()
    if self.LayoutEditor then self.LayoutEditor:RefreshHandles() end
    return true
end
function E:ShowTouchSize()
    self.LayoutEditor:Open()
end
