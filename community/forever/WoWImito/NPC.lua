-- Forever-scoped API adapters; shared source remains unchanged.
local CreateFrame = WoWImitoForever.CreateFrame or CreateFrame
local GetAddOnInfo = WoWImitoForever.GetAddOnInfo or GetAddOnInfo
local GetNumAddOns = WoWImitoForever.GetNumAddOns or GetNumAddOns
local IsAddOnLoaded = WoWImitoForever.IsAddOnLoaded or IsAddOnLoaded
local LoadAddOn = WoWImitoForever.LoadAddOn or LoadAddOn
local EnableAddOn = WoWImitoForever.EnableAddOn or EnableAddOn
local DisableAddOn = WoWImitoForever.DisableAddOn or DisableAddOn
local GetContainerItemInfo = WoWImitoForever.GetContainerItemInfo or GetContainerItemInfo
local GetContainerItemLink = WoWImitoForever.GetContainerItemLink or GetContainerItemLink
local GetContainerNumSlots = WoWImitoForever.GetContainerNumSlots or GetContainerNumSlots
local GetContainerItemCooldown = WoWImitoForever.GetContainerItemCooldown or GetContainerItemCooldown
local PickupContainerItem = WoWImitoForever.PickupContainerItem or PickupContainerItem
local ContainerIDToInventoryID = WoWImitoForever.ContainerIDToInventoryID or ContainerIDToInventoryID
local GetItemInfo = WoWImitoForever.GetItemInfo or GetItemInfo
local GetItemCount = WoWImitoForever.GetItemCount or GetItemCount
local GetItemCooldown = WoWImitoForever.GetItemCooldown or GetItemCooldown
local GetItemSpell = WoWImitoForever.GetItemSpell or GetItemSpell
local IsUsableItem = WoWImitoForever.IsUsableItem or IsUsableItem
local PickupItem = WoWImitoForever.PickupItem or PickupItem
local GetSpellInfo = WoWImitoForever.GetSpellInfo or GetSpellInfo
local GetNumSpellTabs = WoWImitoForever.GetNumSpellTabs or GetNumSpellTabs
local GetSpellTabInfo = WoWImitoForever.GetSpellTabInfo or GetSpellTabInfo
local GetSpellName = WoWImitoForever.GetSpellName or GetSpellName
local PickupSpell = WoWImitoForever.PickupSpell or PickupSpell
local IsPassiveSpell = WoWImitoForever.IsPassiveSpell or IsPassiveSpell
local SpellIsTargeting = WoWImitoForever.SpellIsTargeting or SpellIsTargeting
local SpellCanTargetItem = WoWImitoForever.SpellCanTargetItem or SpellCanTargetItem
local getglobal = WoWImitoForever.getglobal or getglobal
local CooldownFrame_SetTimer = WoWImitoForever.CooldownFrame_SetTimer or CooldownFrame_SetTimer
local PlaySound = WoWImitoForever.PlaySound or PlaySound
local GetActionTexture = WoWImitoForever.GetActionTexture or GetActionTexture
local IsUsableAction = WoWImitoForever.IsUsableAction or IsUsableAction
local HasAction = WoWImitoForever.HasAction or HasAction
local IsCurrentAction = WoWImitoForever.IsCurrentAction or IsCurrentAction
local IsAutoRepeatAction = WoWImitoForever.IsAutoRepeatAction or IsAutoRepeatAction
local GetActionBarPage = WoWImitoForever.GetActionBarPage or GetActionBarPage
local GetBonusBarOffset = WoWImitoForever.GetBonusBarOffset or GetBonusBarOffset
local GetActionCount = WoWImitoForever.GetActionCount or GetActionCount
local GetActionCooldown = WoWImitoForever.GetActionCooldown or GetActionCooldown
local IsActionInRange = WoWImitoForever.IsActionInRange or IsActionInRange
local GetPlayerMapPosition = WoWImitoForever.GetPlayerMapPosition or GetPlayerMapPosition
-- Touch sizing for Blizzard panels; their own scripts/buttons stay intact.
local E = WoWImito or ImitoLegacy
local N = {}
E.NPC = N
local global=getglobal or function(name) return _G[name] end
local panels = {"CharacterFrame", "SpellBookFrame", "QuestLogFrame", "FriendsFrame",
    "TalentFrame", "PlayerTalentFrame", "MerchantFrame", "GossipFrame", "QuestFrame", "ClassTrainerFrame", "TaxiFrame",
    "BankFrame", "TradeFrame", "MailFrame", "AuctionFrame", "GuildBankFrame", "LootFrame",
    "TradeSkillFrame", "CraftFrame", "ItemTextFrame", "ItemSocketingFrame", "DressUpFrame", "PetStableFrame",
    "LFGParentFrame", "LFDParentFrame", "LFRParentFrame", "PVPParentFrame", "PVPFrame",
    "AchievementFrame", "CalendarFrame", "ReadyCheckFrame", "LFGDungeonReadyDialog",
    "GameMenuFrame", "EscapeMenu", "VideoOptionsFrame", "AudioOptionsFrame", "InterfaceOptionsFrame",
    "OptionsFrame", "UIOptionsFrame", "KeyBindingFrame", "MacroFrame", "MacroPopupFrame", "HelpFrame", "StaticPopup1", "StaticPopup2",
    "ImitoAddonOptions", "ImitoProfessions", "WoWImitoItemMenu", "WoWImitoEditor",
    "ImitoLegacyAddons", "ImitoLegacyProfessions", "ImitoLegacyItemMenu", "ImitoLegacyItemSlots",
    "ImitoLegacyMenuNotice", "ImitoLegacyActionEditor", "Bagnon", "Banknon",
    "BagnonFrameinventory", "BagnonFramebank", "BagnonFramekeys",
    "StaticPopup3", "StaticPopup4"}
local managed={}
for _,name in ipairs(panels) do managed[name]=true end
local function busy() return E.Busy and E:Busy() or InCombatLockdown and InCombatLockdown() end
local function userMoved(frame)
    if E.UserMoved and E:UserMoved(frame) then return true end
    local name=frame.GetName and frame:GetName()
    local saved=name and MoveAnything_FrameOptions and MoveAnything_FrameOptions[name]
    return saved and (saved.movable or saved.hidden or saved.scale)
end

local function fitMenuLabels(frame)
    -- Original clients retain the unscaled pixel limit of menu FontStrings.
    -- After enlarging the panel this can wrap "Return to Game" into a hidden
    -- second line. Give native labels the available local width again. Runs
    -- only with panel layout/OnShow, never in an OnUpdate handler.
    if not frame.GetName or frame:GetName()~="GameMenuFrame" then return end
    if frame.GetRegions then
        for _,region in ipairs({frame:GetRegions()}) do
            if region.GetObjectType and region:GetObjectType()=="FontString" then
                region:SetWidth(math.max(24,frame:GetWidth()-40))
            end
        end
    end
    if frame.GetChildren then
        for _,button in ipairs({frame:GetChildren()}) do
            local name=button.GetName and button:GetName()
            if name and string.find(name,"^GameMenuButton") and button.GetFontString then
                local label=button:GetFontString()
                if label then label:SetWidth(math.max(24,button:GetWidth()-16)) end
            end
        end
    end
end

local function auctionBounds(frame,w,h)
    local left,right,top,bottom=0,w,0,-h
    local x,y=frame.GetLeft and frame:GetLeft(),frame.GetTop and frame:GetTop()
    local scale=frame.GetEffectiveScale and frame:GetEffectiveScale()
    if not x or not y or not scale or scale<=0 then return left,right,top,bottom end
    local function include(region)
        if not region or not region.GetLeft or not region.GetRight or not region.GetTop or not region.GetBottom then return end
        local l,r,t,b=region:GetLeft(),region:GetRight(),region:GetTop(),region:GetBottom()
        if not l or not r or not t or not b then return end
        local parent=region.GetParent and region:GetParent()
        local rs=region.GetEffectiveScale and region:GetEffectiveScale() or
            parent and parent.GetEffectiveScale and parent:GetEffectiveScale() or scale
        local factor=rs/scale
        left=math.min(left,l*factor-x);right=math.max(right,r*factor-x)
        top=math.max(top,t*factor-y);bottom=math.min(bottom,b*factor-y)
    end
    -- Native AuctionFrame is 832x447, but its artwork extends to y=512
    -- and its tabs sit below the parent. Clamp the real complete window.
    if frame.GetRegions then for _,region in ipairs({frame:GetRegions()}) do include(region) end end
    if frame.GetChildren then for _,child in ipairs({frame:GetChildren()}) do include(child) end end
    return left,right,top,bottom
end

function N:LayoutPanel(frame)
    if not frame or not frame.GetWidth or userMoved(frame) then return end
    if busy() then E.layoutPending = true; return end
    -- A child window inherits its parent's enlargement. Scaling both would
    -- multiply text/button sizes and cut off tabs or confirmation buttons.
    local parent=frame.GetParent and frame:GetParent()
    local ancestor=parent
    while ancestor and ancestor~=UIParent do
        if ancestor.GetName and managed[ancestor:GetName()] then return end
        ancestor=ancestor.GetParent and ancestor:GetParent()
    end
    local h, w = frame:GetHeight(), frame:GetWidth()
    if not h or not w or h <= 0 or w <= 0 then return end
    local inset = E.Titan and E.Titan:TopInset() or 0
    local name=frame.GetName and frame:GetName() or ""
    local left,right,top,bottom=0,w,0,-h
    if name=="AuctionFrame" then left,right,top,bottom=auctionBounds(frame,w,h) end
    -- Native spellbook tabs and the macro assignment button extend past the
    -- parent rectangle. Reserve their space before computing the fit.
    local extra=name=="MacroFrame" and 150 or name=="SpellBookFrame" and 40 or 0
    local desired=string.find(name,"^Imito") or name=="WoWImitoItemMenu" or name=="WoWImitoEditor"
    desired=desired and 1.25 or 1.65
    local scale = math.min(desired, (UIParent:GetHeight() - inset - 36) / (top-bottom),
                           (UIParent:GetWidth() - 40) / (right-left+extra))
    local parentScale=parent and parent.GetEffectiveScale and UIParent.GetEffectiveScale and
        parent:GetEffectiveScale()/UIParent:GetEffectiveScale() or 1
    frame:SetScale(scale/math.max(.01,parentScale))
    frame:SetClampedToScreen(true)
    if name=="AuctionFrame" and frame.ClearAllPoints and frame.SetPoint then
        local x=(UIParent:GetWidth()-(right-left)*scale)/2-left*scale
        local y=-inset-(UIParent:GetHeight()-inset-(top-bottom)*scale)/2-top*scale
        frame:ClearAllPoints()
        frame:SetPoint("TOPLEFT",UIParent,"TOPLEFT",x/scale,y/scale)
    end
    fitMenuLabels(frame)
end

function N:Track(frame)
    if not frame or not frame.GetWidth or not frame.GetScript then return end
    if not frame.imitoNPCSizing then
        frame.imitoNPCSizing = true
        if E.NativeScroll then E.NativeScroll:Track(frame) end
        local callback=function()
            self:LayoutPanel(frame)
            if E.NativeScroll then E.NativeScroll:Track(frame) end
        end
        if E.Hook then E:Hook(frame,"OnShow",callback)
        else frame:HookScript("OnShow",callback) end
    end
    self:LayoutPanel(frame)
end
function N:Layout()
    for _, name in ipairs(panels) do self:Track(global(name)) end
    if not self.auctionPositionHook then
        local hook=E.HookGlobal or hooksecurefunc
        if hook and type(UpdateUIPanelPositions)=="function" then
            self.auctionPositionHook=true
            hook("UpdateUIPanelPositions",function()
                local frame=global("AuctionFrame")
                if frame and frame:IsShown() then N:LayoutPanel(frame) end
            end)
        end
    end
    if UpdateContainerFrameAnchors and not self.bagHook then
        self.bagHook=true
        local hook=E.HookGlobal or hooksecurefunc
        if hook then hook("UpdateContainerFrameAnchors",function() self:LayoutBags() end) end
    end
    self:LayoutBags()
end

function N:LayoutBags()
    if busy() or not ContainerFrameSettingsManager then return end
    local frames={}
    for _,frame in ipairs(ContainerFrameSettingsManager:GetBagsShown()) do
        if frame and frame.GetHeight and frame:GetHeight()>0 then
            if userMoved(frame) then return end
            table.insert(frames,frame)
        end
    end
    if table.getn(frames)==0 then return end
    local width,height=UIParent:GetWidth()-32,UIParent:GetHeight()-64-(E.Titan and E.Titan:TopInset() or 0)
    if BankFrame and BankFrame:IsShown() and BankFrame:GetRight() then
        local factor=BankFrame:GetEffectiveScale()/UIParent:GetEffectiveScale()
        width=math.max(180,UIParent:GetWidth()-BankFrame:GetRight()*factor-28)
    end
    local function pack(scale,apply)
        local x,y,column=0,0,0
        for _,frame in ipairs(frames) do
            local w,h=frame:GetWidth()*scale,frame:GetHeight()*scale
            if y>0 and y+h>height then x=x+column+8;y=0;column=0 end
            if apply then
                local parent=frame:GetParent()
                local relative=parent and parent:GetEffectiveScale()/UIParent:GetEffectiveScale() or 1
                frame:SetScale(scale/relative);frame:ClearAllPoints()
                frame:SetPoint("BOTTOMRIGHT",UIParent,"BOTTOMRIGHT",-(16+x)/scale,(32+y)/scale)
                frame:SetClampedToScreen(true)
            end
            y=y+h+8;column=math.max(column,w)
        end
        return x+column
    end
    local scale=1.35
    for _,frame in ipairs(frames) do scale=math.min(scale,height/frame:GetHeight()) end
    -- Repack when several bags or a bank are open. One bag cannot hide another.
    for i=1,16 do if pack(scale,false)<=width then break end;scale=scale*.9 end
    pack(scale,true)
end

function N:ApplyNameDefaults()
    if E.db.npcNameDefaults143 then return end
    -- Native NPC names include the profession/title which friendly plates hide.
    -- Only this one-time migration changes the options; later player edits persist.
    for key, value in pairs({nameplateShowEnemies="1", nameplateShowFriends="0", UnitNameNPC="1"}) do
        if GetCVar(key) ~= nil then SetCVar(key, value) end
    end
    E.db.npcNameDefaults143 = true
end
