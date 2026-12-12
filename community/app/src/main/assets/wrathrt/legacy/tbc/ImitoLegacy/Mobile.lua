local E=ImitoLegacy
function E:RefreshCursorMode()
    -- Both original FrameXML versions expose hardware cursor support as result7.
    local hardware
    if GetVideoCaps then
        local a,b,c,d,e,f,value=GetVideoCaps();hardware=value
    end
    self.hardwareCursor=(hardware==1 or hardware==true) and GetCVar("gxCursor")=="1"
end
function E:UpdateCursor()
    if self.hardwareCursor or not self.world or not SetCursor then return end
    -- A software cursor is already part of the game image, so hiding the host
    -- pointer cannot hide it. Preserve native held objects and targeting.
    if (self.Cursor and self.Cursor()) or (GetCursorInfo and GetCursorInfo()) or
            (CursorHasItem and CursorHasItem()) or (CursorHasSpell and CursorHasSpell()) or
            (CursorHasMacro and CursorHasMacro()) or (SpellIsTargeting and SpellIsTargeting()) then return end
    SetCursor("Interface\\AddOns\\ImitoLegacy\\Art\\TransparentCursor")
end
local function userLayout(frame)
    local name=frame and frame:GetName()
    local saved=name and MoveAnything_FrameOptions and MoveAnything_FrameOptions[name]
    return saved and (saved.movable or saved.hidden or saved.scale)
end
function E:LayoutNativeHUD()
    if self:Busy() then self.layoutPending=true;return end
    local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
    local top=self.Titan and self.Titan:TopInset() or 0
    local function scale(f,value)
        -- These original-client frames have unit scale. Multiplying a scale
        -- restored by MoveAnything on each reload would grow the HUD repeatedly.
        if f and not userLayout(f) then f:SetScale(value) end
    end
    scale(PlayerFrame,1.5);scale(MinimapCluster,1.15);scale(BuffFrame,1.18);scale(TemporaryEnchantFrame,1.18)
    for _,bar in pairs({PlayerFrameHealthBar,PlayerFrameManaBar}) do
        -- The portrait already identifies health/power. Prefixes overflow the
        -- narrow bars on the original TBC client when numbers are forced on.
        bar.prefix=nil
        bar.forceShow=true
        if bar.TextString then
            local font=bar.TextString:GetFont();if font then bar.TextString:SetFont(font,13,"OUTLINE") end
            TextStatusBar_UpdateTextString(bar)
        end
    end
    if PlayerFrame and not userLayout(PlayerFrame) then
        PlayerFrame:ClearAllPoints();PlayerFrame:SetPoint("TOPLEFT",UIParent,"TOPLEFT",8*sx/PlayerFrame:GetScale(),-(8*sy+top)/PlayerFrame:GetScale())
    end
    if TargetFrame then
        TargetFrame:SetAttribute("*type1","menu")
        if not userLayout(TargetFrame) then
            TargetFrame:ClearAllPoints();TargetFrame:SetPoint("TOPLEFT",UIParent,"TOPLEFT",430*sx/TargetFrame:GetScale(),-(8*sy+top)/TargetFrame:GetScale())
        end
    end
    if MinimapCluster and not userLayout(MinimapCluster) then
        MinimapCluster:ClearAllPoints();MinimapCluster:SetPoint("TOPRIGHT",UIParent,"TOPRIGHT",-4*sx/MinimapCluster:GetScale(),-(4*sy+top)/MinimapCluster:GetScale())
    end
    if self.NPC then self.NPC:Layout() end
    if self.dismount then self:Position(self.dismount,56,354,68,68);self.dismount:LayoutIcon() end
end
function E:InstallMacroAssignment()
    if not MacroFrame or MacroFrame.imitoAssign then return end
    local b=CreateFrame("Button",nil,MacroFrame,"UIPanelButtonTemplate");MacroFrame.imitoAssign=b
    b:SetWidth(170);b:SetHeight(28);b:SetPoint("TOPLEFT",MacroFrame,"TOPRIGHT",-25,-68)
    E:Text(b,"Assign to spell slot")
    local function updateAssignment()
        -- Modified clients can place the native name/icon popup over this action.
        if MacroFrame:IsShown() and not (MacroPopupFrame and MacroPopupFrame:IsShown()) then b:Show()
        else b:Hide() end
    end
    E:Hook(MacroFrame,"OnShow",updateAssignment)
    E:Hook(MacroFrame,"OnHide",updateAssignment)
    if MacroPopupFrame then
        E:Hook(MacroPopupFrame,"OnShow",updateAssignment)
        E:Hook(MacroPopupFrame,"OnHide",updateAssignment)
    end
    updateAssignment()
    b:SetScript("OnClick",function()
        if MacroPopupFrame and MacroPopupFrame:IsShown() then return end
        if E:Busy() then E:Message("Assign actions outside combat.");return end
        local id=MacroFrame.selectedMacro
        if not id or not GetMacroInfo(id) then E:Message("Select or create a macro first.");return end
        MacroFrame_SaveMacro();MacroFrameText:ClearFocus();MacroFrame:Hide();PickupMacro(id)
        E:Message("Tap a spell slot in set A, B or C.")
    end)
end
function E:Dialog(name,title,width,height)
    local f=CreateFrame("Frame",name,UIParent)
    f:SetWidth(width);f:SetHeight(height);f:SetPoint("CENTER",UIParent,"CENTER")
    f:SetFrameStrata("DIALOG");f:SetFrameLevel(100);f:EnableMouse(true);f:SetClampedToScreen(true);self:Backdrop(f)
    local text=f:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
    text:SetPoint("TOP",f,"TOP",0,-18);text:SetWidth(width-40);E:Text(text,title)
    table.insert(UISpecialFrames,name);if self.NPC then self.NPC:Track(f) end;return f
end
function E:ShowAddons()
    if self:Busy() then self:Message("AddOn changes are available after combat.");return end
    local f=self.addons
    if not f then
        f=self:Dialog("ImitoLegacyAddons","AddOns",440,480);self.addons=f;f.rows={}
        -- Both original clients resolve $parentScrollBar by the frame's name.
        local scroll=CreateFrame("ScrollFrame","ImitoLegacyAddonsScroll",f,"UIPanelScrollFrameTemplate");f.scroll=scroll
        scroll:SetPoint("TOPLEFT",f,"TOPLEFT",18,-50);scroll:SetPoint("BOTTOMRIGHT",f,"BOTTOMRIGHT",-38,62)
        local body=CreateFrame("Frame",nil,scroll);f.body=body;body:SetWidth(378);scroll:SetScrollChild(body)
        local apply=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
        apply:SetWidth(190);apply:SetHeight(32);apply:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18,16);E:Text(apply,"Apply & reload UI")
        apply:SetScript("OnClick",function()
            if E:Busy() then return end
            for _,row in ipairs(f.rows) do
                if row:IsShown() then
                    if row:GetChecked() then EnableAddOn(row.addon) else DisableAddOn(row.addon) end
                    -- Configuration modules belong to the explicitly selected
                    -- addon; otherwise its Settings button silently does nothing.
                    local options=({Bagnon="Bagnon_Config",OmniCC="OmniCC_Options"})[row.addon]
                    if options and GetAddOnInfo(options) then
                        if row:GetChecked() then EnableAddOn(options) else DisableAddOn(options) end
                    end
                end
            end
            ReloadUI()
        end)
        local close=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
        close:SetWidth(120);close:SetHeight(32);close:SetPoint("BOTTOMRIGHT",f,"BOTTOMRIGHT",-18,16)
        E:Text(close,"Cancel");close:SetScript("OnClick",function() f:Hide() end)
    end
    local count=0
    for index=1,GetNumAddOns() do
        local name,title,notes,enabled=GetAddOnInfo(index)
        if name and name~="Bagnon_Config" and name~="OmniCC_Options" and not string.find(name,"^Blizzard_") then
            count=count+1;local row=f.rows[count]
            if not row then
                row=CreateFrame("CheckButton",nil,f.body,"UICheckButtonTemplate");f.rows[count]=row
                row.label=row:CreateFontString(nil,"OVERLAY","GameFontNormal")
                row.label:SetPoint("LEFT",row,"RIGHT",6,0);row.label:SetWidth(328);row.label:SetJustifyH("LEFT")
            end
            row.addon=name;row:SetWidth(30);row:SetHeight(30);row:ClearAllPoints()
            row:SetPoint("TOPLEFT",f.body,"TOPLEFT",0,-(count-1)*36)
            row.label:SetText(title or name);row:SetChecked(enabled==true or enabled==1);row:Show()
        end
    end
    for i=count+1,table.getn(f.rows) do f.rows[i]:Hide() end
    f.body:SetHeight(math.max(1,count*36));f:Show()
end
function E:ShowProfessions()
    if self:Busy() then self:Message("Professions are available after combat.");return end
    local f=self.professions
    if not f then f=self:Dialog("ImitoLegacyProfessions","Professions",350,150);f.rows={};self.professions=f end
    local known={}
    for tab=1,GetNumSpellTabs() do
        local _,_,offset,count=GetSpellTabInfo(tab)
        for slot=offset+1,offset+count do local name=GetSpellName(slot,BOOKTYPE_SPELL);if name then known[name]=true end end
    end
    local count=0
    local function row(text,spell)
        count=count+1;local b=f.rows[count]
        if not b then b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate,SecureActionButtonTemplate");f.rows[count]=b;b:RegisterForClicks("LeftButtonUp") end
        b:ClearAllPoints();b:SetPoint("TOPLEFT",f,"TOPLEFT",20,-48-(count-1)*42);b:SetWidth(310);b:SetHeight(36);E:Text(b,text)
        b:SetAttribute("type",spell and "spell" or nil);b:SetAttribute("spell",spell)
        b:SetScript("PostClick",function() if not spell then ToggleCharacter("SkillFrame") end;if not E:Busy() then f:Hide() end end);b:Show()
    end
    for _,id in ipairs({2259,2018,7411,4036,25229,2108,3908,2656,2550,3273}) do
        local name=GetSpellInfo(id);if name and known[name] then row(name,name) end
    end
    row("All profession skills",nil)
    for i=count+1,table.getn(f.rows) do f.rows[i]:Hide() end
    f:SetHeight(70+count*42);f:Show()
end
function E:TrackSpellbook()
    if not SpellBookFrame or SpellBookFrame.imitoAssign then return end
    local pickers={}
    local b=CreateFrame("Button",nil,SpellBookFrame,"UIPanelButtonTemplate");SpellBookFrame.imitoAssign=b
    -- Original spell/pet tabs occupy y=29..93 from the book's bottom edge.
    -- Keep the assignment action below them, including the warlock demon tab.
    b:SetWidth(170);b:SetHeight(24);b:SetPoint("BOTTOM",SpellBookFrame,"BOTTOM",0,4);E:Text(b,"Assign spells")
    local function refresh()
        for _,picker in ipairs(pickers) do
            if E.spellPicking and SpellBookFrame:IsVisible() and not E:Busy() and SpellBookFrame.bookType==BOOKTYPE_SPELL then picker:Show()
            else picker:Hide() end
        end
        E:Text(b,E.spellPicking and "Done assigning" or "Assign spells")
    end
    b:SetScript("OnClick",function()
        if E:Busy() then E:Message("Assign spells outside combat.");return end
        E.spellPicking=not E.spellPicking;refresh()
    end)
    for i=1,(SPELLS_PER_PAGE or 12) do
        local spell=getglobal("SpellButton"..i)
        if spell then
            -- A separate, temporary pickup button leaves Blizzard's protected
            -- cast handler intact. Replacing/wrapping its OnClick taints casts.
            local picker=CreateFrame("Button",nil,SpellBookFrame)
            picker:SetAllPoints(spell);picker:SetFrameLevel(spell:GetFrameLevel()+3)
            picker:RegisterForClicks("LeftButtonUp");picker:Hide()
            picker:SetScript("OnClick",function()
                if E:Busy() or not E.spellPicking or SpellBookFrame.bookType~=BOOKTYPE_SPELL then return end
                local id=SpellBook_GetSpellID(spell:GetID())
                local icon=getglobal(spell:GetName().."IconTexture")
                if GetSpellName(id,BOOKTYPE_SPELL) and icon and icon:IsShown() and not IsPassiveSpell(id,BOOKTYPE_SPELL) then
                    PickupSpell(id,BOOKTYPE_SPELL)
                end
            end)
            spell.imitoPickup=picker;table.insert(pickers,picker)
        end
    end
    SpellBookFrame:HookScript("OnHide",function() E.spellPicking=false;refresh() end)
    SpellBookFrame:HookScript("OnShow",refresh)
    hooksecurefunc("UpdateSpells",refresh)
    local events=CreateFrame("Frame");events:RegisterEvent("PLAYER_REGEN_DISABLED")
    events:SetScript("OnEvent",function() E.spellPicking=false;refresh() end)
end
function E:InitializeMobile()
    if not self.db.mobileTutorialDefaults then
        -- The original 2.4.3 client uses tutorial flags, not Wrath's CVar.
        ClearTutorials();TutorialFrame_HideAllAlerts();if TutorialFrame then TutorialFrame:Hide() end
        self.db.mobileTutorialDefaults=true
    end
    -- TBC's state header provides secure visibility without Wrath snippets.
    self.mountHeader=CreateFrame("Frame",nil,UIParent,"SecureStateHeaderTemplate")
    self.dismount=self:Circle("ImitoLegacyDismount","SecureActionButtonTemplate")
    self.dismount:SetAttribute("type","macro");self.dismount:SetAttribute("macrotext","/dismount")
    self.dismount:SetAttribute("showstates","1");self.dismount:RegisterForClicks("LeftButtonUp")
    self.dismount:SetIcon("Interface\\Icons\\Ability_Mount_RidingHorse")
    self.mountHeader:SetAttribute("addchild",self.dismount)
    self:RegisterBinaryState(self.mountHeader,"[mounted] 1; 0")
    if CinematicFrame then
        local b=CreateFrame("Button",nil,CinematicFrame,"UIPanelButtonTemplate")
        b:SetFrameStrata("FULLSCREEN_DIALOG");b:SetFrameLevel(CinematicFrame:GetFrameLevel()+10)
        b:SetWidth(170);b:SetHeight(40);b:SetPoint("BOTTOMRIGHT",CinematicFrame,"BOTTOMRIGHT",-24,28)
        E:Text(b,"Skip cinematic");b:SetScript("OnClick",function() StopCinematic() end)
    end
    self:TrackSpellbook();self:InstallMacroAssignment();self:Layout()
end
local loader=CreateFrame("Frame");loader:RegisterEvent("ADDON_LOADED")
loader:SetScript("OnEvent",function() if E.ready then E:InstallMacroAssignment();E.layoutPending=true end end)
