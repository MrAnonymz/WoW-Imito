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
-- Persistent native item tooltips. No polling, copied item data or hover required.
-- This module uses the same API on original TBC and Wrath clients.
local E=WoWImito or ImitoLegacy
local D={};E.ItemDetails=D
local slotNames={"HeadSlot","NeckSlot","ShoulderSlot","ShirtSlot","ChestSlot","WaistSlot",
    "LegsSlot","FeetSlot","WristSlot","HandsSlot","Finger0Slot","Finger1Slot","Trinket0Slot",
    "Trinket1Slot","BackSlot","MainHandSlot","SecondaryHandSlot","RangedSlot","TabardSlot"}
local function publish()
    if E.UI then E.UI:Publish() elseif E.ready then E:UpdateStatus();E:Publish() end
end
local function socketAPI(selection)
    if selection and selection.inventory then return SocketInventoryItem end
    return (C_Container and C_Container.SocketContainerItem) or SocketContainerItem
end
function D:CanSocket(selection)
    if not selection or type(socketAPI(selection))~="function" then return false end
    local _,_,_,_,_,_,_,_,equip=GetItemInfo(selection.link)
    if not equip or equip=="" or equip=="INVTYPE_BAG" then return false end
    local getStats=(C_Item and C_Item.GetItemStats) or GetItemStats
    local stats=getStats and getStats(selection.link)
    if type(stats)=="table" then
        for name,count in pairs(stats) do
            if type(name)=="string" and string.find(name,"^EMPTY_SOCKET_") and (tonumber(count) or 0)>0 then return true end
        end
        -- Some clients report only unfilled sockets in the stat table.
        local getGem=(C_Item and C_Item.GetItemGem) or GetItemGem
        if getGem then for index=1,4 do if getGem(selection.link,index) then return true end end end
        return false
    end
    -- Original TBC has no item-stat API. Its native socket UI checks the item.
    return true
end
function D:OpenSockets(selection)
    if not self:CanSocket(selection) or InCombatLockdown() or GetCursorInfo() or
        (SpellCanTargetItem and SpellCanTargetItem()) then return end
    local link,locked
    if selection.inventory then
        link=GetInventoryItemLink("player",selection.inventory)
        locked=IsInventoryItemLocked and IsInventoryItemLocked(selection.inventory)
    else
        link=GetContainerItemLink(selection.bag,selection.slot)
        local _,_,busy=GetContainerItemInfo(selection.bag,selection.slot);locked=busy
    end
    if link~=selection.link or locked then E:Message("The item changed or is busy. Tap it again.");return end
    local open=socketAPI(selection)
    if E.Inventory then E.Inventory:Close() end
    self:Close()
    if selection.inventory then open(selection.inventory) else open(selection.bag,selection.slot) end
    -- The native window can cover the touch bag button, especially when opened
    -- from equipped gear. Keep the player's gems reachable without a keyboard.
    if OpenAllBags then OpenAllBags() end
    -- Only open Blizzard's native window. The player places and confirms gems.
end
function D:InstallEquipmentButtons()
    for _,slot in ipairs(slotNames) do
        local b=getglobal("Character"..slot)
        if b and not b.imitoDetailsHook then
            b.imitoDetailsHook=true
            b:HookScript("OnMouseDown",function(frame,mouse)
                frame,mouse=frame or this,mouse or arg1
                if E.Inventory and E.Inventory.CancelDeleteRequest then E.Inventory:CancelDeleteRequest() end
                if not (E.touchUI or E==ImitoLegacy) or mouse~="LeftButton" or GetCursorInfo() or
                    IsModifiedClick() or SpellCanTargetItem() or InCombatLockdown() or
                    (ItemSocketingFrame and ItemSocketingFrame:IsShown()) then return end
                local id=frame:GetID();local link=GetInventoryItemLink("player",id)
                if not link then return end
                E.Inventory:SuppressPickupClick(frame)
                D:Show({inventory=id,link=link})
            end)
        end
    end
end
function D:Close()
    if self.frame then self.frame:Hide() end
end
function D:Initialize()
    if self.frame then return end
    local f=CreateFrame("Frame","ImitoItemDetails",UIParent);self.frame=f;self.tips={};self.labels={}
    f:SetFrameStrata("DIALOG");f:SetFrameLevel(100);f:EnableMouse(true);f:SetClampedToScreen(true)
    f:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",
        tile=true,tileSize=16,edgeSize=16,insets={left=4,right=4,top=4,bottom=4}})
    f:SetBackdropColor(.025,.025,.025,.98);f:SetBackdropBorderColor(.72,.56,.27,1)
    for i=1,3 do
        local tip=CreateFrame("GameTooltip","ImitoItemDetailsTooltip"..i,f,"GameTooltipTemplate")
        tip:SetFrameStrata("DIALOG");tip:SetFrameLevel(f:GetFrameLevel()+1);tip:EnableMouse(false)
        self.tips[i]=tip
        local label=f:CreateFontString(nil,"OVERLAY","GameFontNormalLarge");self.labels[i]=label
    end
    local close=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
    close:SetWidth(130);close:SetHeight(32);close:SetPoint("BOTTOMRIGHT",f,"BOTTOMRIGHT",-18,14)
    E:Text(close,"Close");close:SetScript("OnClick",function() D:Close() end)
    local move=CreateFrame("Button",nil,f,"UIPanelButtonTemplate");self.move=move
    move:SetWidth(170);move:SetHeight(32);move:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18,14);E:Text(move,"Move equipped item")
    move:SetScript("OnClick",function()
        local s=D.selection
        if not s or not s.inventory or InCombatLockdown() or GetCursorInfo() or
            GetInventoryItemLink("player",s.inventory)~=s.link then return end
        local id=s.inventory;D:Close();PickupInventoryItem(id)
    end)
    local socket=CreateFrame("Button",nil,f,"UIPanelButtonTemplate");self.socket=socket
    socket:SetWidth(170);socket:SetHeight(32);socket:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18,52)
    E:Text(socket,"Socket gems");socket:SetScript("OnClick",function() D:OpenSockets(D.selection) end)
    f:SetScript("OnHide",function()
        D.selection=nil
        for _,tip in ipairs(D.tips) do tip:Hide() end
        f:UnregisterAllEvents();publish()
    end)
    f:SetScript("OnEvent",function(_,name,unit)
        name,unit=name or event,unit or arg1
        if name=="UNIT_INVENTORY_CHANGED" and unit~="player" then return end
        if name=="PLAYER_REGEN_DISABLED" then D:Close() else D:Refresh() end
    end)
    table.insert(UISpecialFrames,"ImitoItemDetails")
    if E.Actions then E.Actions:RegisterBlockingFrame(f) end
    f:Hide()
end
function D:Refresh()
    local s=self.selection;if not s then return end
    local link=s.inventory and GetInventoryItemLink("player",s.inventory) or GetContainerItemLink(s.bag,s.slot)
    if link~=s.link then self:Close();return end
    local f=self.frame;local active={}
    for i,tip in ipairs(self.tips) do
        tip:Hide();tip:SetOwner(f,"ANCHOR_NONE");tip:ClearLines();tip:ClearAllPoints();self.labels[i]:Hide()
    end
    local first=self.tips[1]
    if s.inventory then first:SetInventoryItem("player",s.inventory) else first:SetBagItem(s.bag,s.slot) end
    active[1]=first
    if not s.inventory then
        for i=2,3 do
            local tip=self.tips[i]
            if tip.SetHyperlinkCompareItem and tip:SetHyperlinkCompareItem(link,i-1) then active[table.getn(active)+1]=tip end
        end
    end
    local width,height=0,0
    for i,tip in ipairs(active) do
        for line=1,tip:NumLines() do
            for _,side in ipairs({"Left","Right"}) do
                local text=getglobal(tip:GetName().."Text"..side..line)
                if text then local font,_,flags=text:GetFont();if font then text:SetFont(font,line==1 and 16 or 14,flags) end end
            end
        end
        tip:Show();width=width+tip:GetWidth();height=math.max(height,tip:GetHeight())
    end
    local canSocket=self:CanSocket(s)
    width=math.max(340,width+36+(table.getn(active)-1)*14);height=height+104+(canSocket and 38 or 0)
    local scale=math.min(1.3,(UIParent:GetWidth()-60)/width,(UIParent:GetHeight()-50)/height)
    f:SetScale(scale);f:SetWidth(width);f:SetHeight(height);f:ClearAllPoints();f:SetPoint("CENTER",UIParent,"CENTER")
    local x=18
    for i,tip in ipairs(active) do
        tip:SetPoint("TOPLEFT",f,"TOPLEFT",x,-40)
        local label=self.labels[i];label:ClearAllPoints();label:SetPoint("TOPLEFT",f,"TOPLEFT",x,-16)
        E:Text(label,i==1 and (s.inventory and "Equipped item" or "Selected item") or "Currently equipped");label:Show()
        x=x+tip:GetWidth()+14
    end
    if s.inventory then self.move:Show() else self.move:Hide() end
    if canSocket then self.socket:Show() else self.socket:Hide() end
end
function D:Show(selection)
    if InCombatLockdown() then E:Message("View item details after combat.");return end
    self:Initialize();self.selection=selection
    self.frame:Show();self:Refresh()
    if not self.selection then return end
    self.frame:RegisterEvent("BAG_UPDATE");self.frame:RegisterEvent("UNIT_INVENTORY_CHANGED")
    self.frame:RegisterEvent("PLAYER_REGEN_DISABLED");publish()
end
