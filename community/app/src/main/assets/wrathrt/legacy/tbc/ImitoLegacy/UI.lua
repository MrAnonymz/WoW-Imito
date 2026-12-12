local E=ImitoLegacy
local windows={"GameMenuFrame","OptionsFrame","UIOptionsFrame","CharacterFrame","SpellBookFrame",
    "TalentFrame","PlayerTalentFrame","QuestLogFrame","WorldMapFrame","FriendsFrame","MerchantFrame","GossipFrame",
    "QuestFrame","TradeFrame","BankFrame","MailFrame","AuctionFrame","MacroFrame","LootFrame",
    "MacroPopupFrame","TradeSkillFrame","CraftFrame","ClassTrainerFrame","GuildBankFrame",
    "LFGParentFrame","PVPFrame","ItemTextFrame","ItemSocketingFrame","TaxiFrame","HelpFrame","CinematicFrame",
    "ImitoLegacyTouchSize","ImitoTouchLayoutEditor","ImitoLegacyAddons","ImitoLegacyProfessions","ImitoLegacyItemMenu","ImitoItemDetails","ImitoLegacyMenuNotice",
    "BagnonFramebank","Banknon","BagnonMenu","InterfaceOptionsFrame","ColorPickerFrame",
    "AtlasLootDefaultFrame","DBM_GUI_OptionsFrame","MAOptions","MAFrameEditor","ResizingNudger",
    "XPerl_Options","XPerl_Custom_Config","XPerl_OptionsQuestionDialog",
    "MBB_ContainerFrame","MBB_OptionsFrame","DropDownList1","DropDownList2","DropDownList3",
    "ImitoExtraBarSlots", "StaticPopup1","StaticPopup2","StaticPopup3","StaticPopup4","ImitoLegacyActionEditor","ImitoSocialDialog"}
local function shown(name)
    local frame=getglobal(name)
    -- Bagnon is a Frame in 1.12 and an AceAddon table in 2.4.3.
    return frame and frame.IsVisible and frame:IsVisible()
end
-- These notices leave the world interactive while a corpse/instance timer is
-- visible. Keep their native buttons and secure-action guards untouched.
local WORLD_NOTICES={DEATH=true,RECOVER_CORPSE=true,RECOVER_CORPSE_INSTANCE=true,
    RESURRECT=true,RESURRECT_NO_SICKNESS=true,RESURRECT_NO_TIMER=true,
    INSTANCE_BOOT=true,INSTANCE_LOCK=true}
-- Stock 3.3.5a shows this text while the ghost runs to the instance entrance.
-- Other clients/addons may attach actions to the same dialog name.
local corpseTextFields={text=true,timeout=true,whileDead=true,interruptCinematic=true,notClosableByLogout=true}
local function isInstanceCorpseText(popup)
    if popup.which~="RECOVER_CORPSE_INSTANCE" then return false end
    local dialog=StaticPopupDialogs and StaticPopupDialogs[popup.which]
    if not dialog or not dialog.text then return false end
    for key in pairs(dialog) do
        if not corpseTextFields[key] then return false end
    end
    return true
end
function E:KeepsWorldNoticeControls(popup)
    if not popup or not WORLD_NOTICES[popup.which] then return false end
    local edit=popup.editBox
    if edit and ((edit.IsVisible and edit:IsVisible()) or (edit.HasFocus and edit:HasFocus())) then return false end
    if isInstanceCorpseText(popup) then return true end
    local layout=self.LayoutEditor
    if not layout or not layout.NativePosition then return false end
    local left,top,width,height=popup:GetLeft(),popup:GetTop(),popup:GetWidth(),popup:GetHeight()
    if not left or not top or width<=0 or height<=0 then return false end
    local ratio=popup:GetEffectiveScale()/UIParent:GetEffectiveScale()
    left,top,width,height=left*ratio,UIParent:GetHeight()-top*ratio,width*ratio,height*ratio
    -- Android owns these three movement hitboxes. If a player moved one under
    -- the notice, keep native pointer routing rather than move through a button.
    for _,id in ipairs({17,18,31}) do
        local x,y,radius=layout:NativePosition(id)
        if not x or not y or not radius then return false end
        local dx=x-math.max(left,math.min(left+width,x))
        local dy=y-math.max(top,math.min(top+height,y))
        if dx*dx+dy*dy<=(radius+2)*(radius+2) then return false end
    end
    return true
end
local function button(name,y,texture,callback)
    local b=CreateFrame("Button",name,UIParent);b.designY=y
    b:SetNormalTexture(texture);b:SetHighlightTexture("Interface\\Buttons\\ButtonHilight-Square","ADD")
    b:SetScript("OnClick",callback);table.insert(E.utilities,b);return b
end
function E:CreateUI()
    self.utilities={}
    self.target=self:Circle("ImitoLegacyTarget","SecureActionButtonTemplate","FlatTarget.tga")
    self.target:SetAttribute("type","macro");self.target:SetAttribute("macrotext","/targetenemy")
    self.jump=self:Circle("ImitoLegacyJump",nil,"FlatJump.tga")
    -- Jump is a native SPACE binding routed by Android. TBC forbids addon Lua
    -- from calling JumpOrAscendStart even outside combat; do not call it here.
    self.sheathButton=button("ImitoLegacySheathButton",672,E.ART.."FlatSheath.tga",function() E.Social:ToggleWeapon() end)
    self.sheathButton.designX=480.756942146
    self.sheathButton.designY=900.715334492
    self.sheathButton.designSize=60
    self.sheathButton:SetFrameStrata("LOW");self.sheathButton:SetFrameLevel(40)
    self.sheathButton:RegisterForClicks("LeftButtonUp")
    self.mapButton=button("ImitoLegacyMapButton",260,E.ART.."FlatMap.tga",function() ToggleWorldMap() end)
    self.mapButton.designX=36.0
    self.mapButton.designY=488.71540393
    self.mapButton.designSize=72
    self.mapButton:SetFrameStrata("LOW");self.mapButton:SetFrameLevel(40)
    self.mapButton:RegisterForClicks("LeftButtonUp")
    local bag=button("ImitoLegacyBagButton",448,E.ART.."FlatBag.tga",function() OpenAllBags() end)
    bag.designX=36.0;bag.designY=653.190214042
    local menu=button("ImitoLegacyMenuButton",556,E.ART.."FlatMenu.tga",function() E:ToggleMenu() end)
    menu.designX=36.0;menu.designY=570.376347521
    -- Friends is menu-only. The hidden holder prevents the native icon/count
    -- from reappearing without registering a drawable control or hit target.
    self.friendsLayout=CreateFrame("Frame","ImitoLegacyFriendsLayout",UIParent)
    self.friendsLayout:EnableMouse(false);self.friendsLayout:Hide()
    if FriendsMicroButton then
        FriendsMicroButton:SetParent(self.friendsLayout);FriendsMicroButton:EnableMouse(false)
    end
    local chat=button("ImitoLegacyChatButton",772,E.ART.."FlatChat.tga",function() E:ToggleChat() end)
    chat.designX=36.000004406;chat.designY=738.019590236
    self:CreateMenu()
    -- Keep the original secure action buttons available for delegation; suppress
    -- only their visuals, outside combat. Do not unregister their state events.
    for _,name in ipairs({"MainMenuBar","MultiBarBottomLeft","MultiBarBottomRight","BonusActionBarFrame"}) do
        local f=getglobal(name);if f then f:SetAlpha(0) end
    end
    if self.NativeBars then self.NativeBars:Suppress() end
    if self.Experience then self.Experience:Initialize() end
    self:CreateChat();self:TrackEditors();self:Bindings()
end
function E:ToggleMenu()
    self:CloseChat()
    if self.menu:IsShown() then self.menu:Hide() else self.menu:Show() end
end
function E:TrackEditor(frame)
    -- Some modified clients enumerate objects without the native frame API.
    if not frame or type(frame.GetObjectType)~="function" or
            frame:GetObjectType()~="EditBox" or type(frame.GetScript)~="function" or
            type(frame.SetScript)~="function" then return false end
    if not frame.imitoLegacyTracked then
        frame.imitoLegacyTracked=true
        self:Hook(frame,"OnEditFocusGained",function() E.edit=frame;E.focus=true end)
        self:Hook(frame,"OnEditFocusLost",function() if E.edit==frame then E.edit=nil;E.focus=false end end)
    end
    return true
end
function E:InstallEditorTracking()
    if self.editorFactoryTracked or type(hooksecurefunc)~="function" then return end
    self.editorFactoryTracked=true
    -- Observe named lazy editors before the addon's first SetFocus. Keep the
    -- secure TBC factory intact; anonymous editors use its native focus query.
    hooksecurefunc("CreateFrame",function(kind,name)
        if kind=="EditBox" and type(name)=="string" then E:TrackEditor(getglobal(name)) end
    end)
end
function E:TrackEditors()
    self:InstallEditorTracking()
    local frame=EnumerateFrames()
    while frame do self:TrackEditor(frame);frame=EnumerateFrames(frame) end
end
function E:RefreshEditorFocus()
    if type(GetCurrentKeyBoardFocus)~="function" then return end
    local frame=GetCurrentKeyBoardFocus()
    if frame and self:TrackEditor(frame) then self.edit=frame else self.edit=nil end
end
function E:EditorRect()
    local f=self.edit
    if not f or not f:IsVisible() or not f:HasFocus() then return end
    local scale=f:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local x,y,w,h=f:GetLeft(),f:GetTop(),f:GetWidth(),f:GetHeight()
    if not x or not y or w<=0 or h<=0 then return end
    return {x*scale/UIParent:GetWidth(),1-y*scale/UIParent:GetHeight(),w*scale/UIParent:GetWidth(),h*scale/UIParent:GetHeight()}
end
function E:UpdateStatus()
    if self.PinnedChat then self.PinnedChat:Refresh() end
    self:RefreshEditorFocus()
    if self.edit and (not self.edit:IsVisible() or not self.edit:HasFocus()) then self.edit=nil end
    self.focus=self.edit~=nil
    local any,blocking,popup=false,false,false
    -- Ace3 addon options use pooled frames rather than a fixed addon name.
    -- Match the Wrath adapter so those windows receive touch/camera routing too.
    for i=1,20 do
        if shown("AceGUI30Frame"..i) or shown("MAFrameEditor"..i) or shown("MoveAnything"..i) then any,blocking=true,true end
    end
    -- Original TBC AceGUI creates anonymous windows. Its active-dialog registry
    -- is small and excludes closed windows; do not enumerate all game frames.
    if type(LibStub)=="table" and LibStub.GetLibrary then
        local dialog=LibStub:GetLibrary("AceConfigDialog-3.0",true)
        for _,widget in pairs(dialog and dialog.OpenFrames or {}) do
            local frame=widget.frame
            if frame and frame.IsVisible and frame:IsVisible() then any,blocking=true,true end
        end
    end
    -- Original MBB expands actual minimap buttons without a container frame.
    -- Its small registered-button list is authoritative on both legacy clients.
    if shown("MBB_MinimapButtonFrame") and type(MBB_Buttons)=="table" then
        for _,name in ipairs(MBB_Buttons) do
            if shown(name) then any,popup=true,true;break end
        end
    end
    for _,name in ipairs(windows) do
        if shown(name) then
            any=true
            if name=="LootFrame" or name=="MBB_ContainerFrame" or string.match(name,"^DropDownList%d+$") or
                self:KeepsWorldNoticeControls(getglobal(name)) then popup=true
            else blocking=true end
        end
    end
    local bags=shown("BagnonFrameinventory") or shown("BagnonFramekeys")
    for i=1,13 do if shown("ContainerFrame"..i) then bags=true;break end end
    -- This marker enables Android's movement hitboxes, not the Lua spell slots.
    -- Spellbook/macro/editor windows must own their whole area: an enlarged
    -- Assign button may overlap the joystick. Keep the Lua slots available for
    -- assignment while only bags/small popups retain native movement controls.
    self.inventoryOnly=(bags or popup) and
        not blocking and not self.menu:IsVisible() and not self.chatOpen and not self.focus
    self.interfaceOpen=any or bags or self.menu:IsVisible()
end
local loading=CreateFrame("Frame")
loading:RegisterEvent("ADDON_LOADED")
loading:SetScript("OnEvent",function() if E.ready then E:TrackEditors() end end)
