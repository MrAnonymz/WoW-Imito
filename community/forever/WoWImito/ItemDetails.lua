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
local E=WoWImito or ImitoLegacy
local D={};E.ItemDetails=D
local wrath=not WoWImitoForever
local slotNames={"HeadSlot","NeckSlot","ShoulderSlot","ShirtSlot","ChestSlot","WaistSlot",
    "LegsSlot","FeetSlot","WristSlot","HandsSlot","Finger0Slot","Finger1Slot","Trinket0Slot",
    "Trinket1Slot","BackSlot","MainHandSlot","SecondaryHandSlot","RangedSlot","TabardSlot"}
-- Equipment slots an item can go to, by the client's own inventory type.
local equipSlots={INVTYPE_HEAD={1},INVTYPE_NECK={2},INVTYPE_SHOULDER={3},INVTYPE_BODY={4},
    INVTYPE_CHEST={5},INVTYPE_ROBE={5},INVTYPE_WAIST={6},INVTYPE_LEGS={7},INVTYPE_FEET={8},
    INVTYPE_WRIST={9},INVTYPE_HAND={10},INVTYPE_FINGER={11,12},INVTYPE_TRINKET={13,14},
    INVTYPE_CLOAK={15},INVTYPE_WEAPON={16,17},INVTYPE_2HWEAPON={16},INVTYPE_WEAPONMAINHAND={16},
    INVTYPE_WEAPONOFFHAND={17},INVTYPE_SHIELD={17},INVTYPE_HOLDABLE={17},INVTYPE_RANGED={18},
    INVTYPE_RANGEDRIGHT={18},INVTYPE_THROWN={18},INVTYPE_RELIC={18},INVTYPE_TABARD={19}}
-- Only paired slots need a name: the player picks which one is replaced.
local pairedSlotNames={[11]="Ring 1",[12]="Ring 2",[13]="Trinket 1",[14]="Trinket 2",
    [16]="Main hand",[17]="Off hand"}
local BUTTON_WIDTH=200
local function publish()
    if E.UI then E.UI:Publish() elseif E.ready then E:UpdateStatus();E:Publish() end
end
local function socketAPI(selection)
    if selection and selection.inventory then return SocketInventoryItem end
    return (C_Container and C_Container.SocketContainerItem) or SocketContainerItem
end
local function inventoryType(link)
    if not link then return end
    local _,_,_,_,_,_,_,_,equip=GetItemInfo(link)
    return equip
end
local function twoHanded(slot)
    return inventoryType(GetInventoryItemLink("player",slot))=="INVTYPE_2HWEAPON"
end
local function canDualWield()
    if CanDualWield then return CanDualWield() and true or false end
    local offHand=inventoryType(GetInventoryItemLink("player",17))
    return offHand=="INVTYPE_WEAPON" or offHand=="INVTYPE_WEAPONOFFHAND"
end
-- Each target is one equip choice: the slot it goes to and every slot it empties.
function D:Targets(link)
    local equip=inventoryType(link);local targets={}
    local slots=equip and equipSlots[equip]
    if not slots then return targets end
    for _,slot in ipairs(slots) do
        if not (slot==17 and equip=="INVTYPE_WEAPON" and (not canDualWield() or twoHanded(16))) then
            local removes={slot}
            if equip=="INVTYPE_2HWEAPON" or (slot==17 and twoHanded(16)) then removes={16,17} end
            table.insert(targets,{slot=slot,removes=removes})
        end
    end
    return targets
end

-- Stat changes are read from the visible tooltip text, the same numbers the player
-- sees (some servers scale item stats by level, so item data APIs can disagree).
-- Formats come from the client's own GlobalStrings, so the client locale works too.
local patterns
local function plainName(format)
    local name=string.gsub(format,"%%c%%d","");name=string.gsub(name,"%%%.%df","")
    name=string.gsub(name,"%%d","");name=string.gsub(name,"^%s+","")
    name=string.gsub(name,"[%s%.:]+$","")
    return name
end
local function addPattern(format,name)
    if type(format)~="string" or string.find(format,"%%s") then return end
    local _,numbers=string.gsub(format,"%%[cd%.]","")
    local _,signs=string.gsub(format,"%%c","")
    if numbers-signs~=1 then return end
    local decimals=string.find(format,"%%%.%df")~=nil
    local pattern=string.gsub(format,"%%c%%d","\1");pattern=string.gsub(pattern,"%%%.%df","\2")
    pattern=string.gsub(pattern,"%%d","\3")
    pattern=string.gsub(pattern,"([%(%)%.%%%+%-%*%?%[%]%^%$])","%%%1")
    pattern=string.gsub(pattern,"\1","([%%+%%-]%%d+)");pattern=string.gsub(pattern,"\2","(%%d+%%.?%%d*)")
    pattern=string.gsub(pattern,"\3","(%%d+)")
    name=type(name)=="string" and name~="" and name or plainName(format)
    if name~="" then table.insert(patterns,{pattern="^"..pattern.."$",name=name,decimals=decimals}) end
end
local function buildPatterns()
    patterns={}
    local globals=_G or getfenv(0)
    local keys={}
    for key,value in pairs(globals) do
        if type(key)=="string" and type(value)=="string" and string.sub(key,1,9)=="ITEM_MOD_" and
            not string.find(key,"_SHORT$") then table.insert(keys,key) end
    end
    table.sort(keys)
    for _,key in ipairs(keys) do addPattern(globals[key],globals[key.."_SHORT"]) end
    addPattern(ARMOR_TEMPLATE)
    addPattern(SHIELD_BLOCK_TEMPLATE)
    addPattern(DPS_TEMPLATE,ITEM_MOD_DAMAGE_PER_SECOND_SHORT or DAMAGE_PER_SECOND)
    addPattern(ITEM_RESIST_ALL)
    -- Any other "+N Stat" line, for example a single resistance or a server's own stat.
    table.insert(patterns,{pattern="^([%+%-]%d+) (.+)$"})
end
local function readStats(tip)
    if not patterns then buildPatterns() end
    local stats={values={},order={},decimals={}}
    local onEquip=type(ITEM_SPELL_TRIGGER_ONEQUIP)=="string" and ITEM_SPELL_TRIGGER_ONEQUIP
    for line=2,tip:NumLines() do
        local region=getglobal(tip:GetName().."TextLeft"..line)
        local text=region and region:GetText()
        if type(text)=="string" then
            if text==ITEM_DELTA_DESCRIPTION then break end
            text=string.gsub(string.gsub(text,"|c%x%x%x%x%x%x%x%x",""),"|r","")
            if onEquip and string.sub(text,1,string.len(onEquip))==onEquip then
                text=string.gsub(string.sub(text,string.len(onEquip)+1),"^%s+","")
            end
            for _,entry in ipairs(patterns) do
                local _,_,value,name=string.find(text,entry.pattern)
                value=tonumber(value);name=entry.name or name
                if value and name then
                    if not stats.values[name] then stats.values[name]=0;table.insert(stats.order,name) end
                    stats.values[name]=stats.values[name]+value
                    if entry.decimals then stats.decimals[name]=true end
                    break
                end
            end
        end
    end
    return stats
end
local function addDelta(tip,new,olds)
    local total,order,decimals={},{},{}
    local function add(stats,sign)
        for _,name in ipairs(stats.order) do
            if not total[name] then total[name]=0;table.insert(order,name) end
            total[name]=total[name]+sign*stats.values[name]
            if stats.decimals[name] then decimals[name]=true end
        end
    end
    add(new,1)
    for _,old in ipairs(olds) do add(old,-1) end
    local first=true
    for _,name in ipairs(order) do
        local value=total[name]
        if math.abs(value)>=0.05 then
            if first then
                tip:AddLine(" ")
                tip:AddLine(ITEM_DELTA_DESCRIPTION or "If you replace this item, the following stat changes will occur:",1,.82,0,1)
                first=false
            end
            local amount=decimals[name] and string.format("%+.1f",value) or string.format("%+d",math.floor(value+.5))
            if value>0 then tip:AddLine(amount.." "..name,0,1,0) else tip:AddLine(amount.." "..name,1,.13,.13) end
        end
    end
end

function D:CanSocket(selection)
    if not selection or selection.quest or type(socketAPI(selection))~="function" then return false end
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
-- Equip from the comparison. The client's own rules and confirmations apply
-- (bind on equip, level, proficiency); a refused item stays in the bag.
function D:Equip(index)
    local s=self.selection;local target=s and s.bag and self.targets and self.targets[index]
    if not target or InCombatLockdown() or GetCursorInfo() then return end
    local _,_,locked=GetContainerItemInfo(s.bag,s.slot)
    if GetContainerItemLink(s.bag,s.slot)~=s.link or locked then E:Message("The item changed or is busy. Tap it again.");return end
    -- The worn slots may have changed since we drew the comparison.
    local live
    for _,candidate in ipairs(self:Targets(s.link)) do
        if candidate.slot==target.slot then live=candidate;break end
    end
    if not live then self:Refresh();return end
    for _,slot in ipairs(live.removes) do
        if IsInventoryItemLocked and IsInventoryItemLocked(slot) then E:Message("The item changed or is busy. Tap it again.");return end
    end
    self:Close()
    if E.Inventory and E.Inventory.Close then E.Inventory:Close() end
    if EquipItemByName then EquipItemByName(s.link,target.slot);return end
    if PickupContainerItem and CursorHasItem and EquipCursorItem then
        PickupContainerItem(s.bag,s.slot)
        if CursorHasItem() then EquipCursorItem(target.slot) end
    end
end
-- Picks the compared reward and completes through the native button, so its
-- checks and confirmations (missing choice, quest money) stay in charge.
function D:TakeReward()
    local s=self.selection
    if not s or not s.choose or not QuestInfoFrame or not QuestInfoFrame.chooseItems or
        QuestInfoFrame.questLog or InCombatLockdown() then return end
    if GetQuestItemLink(s.kind,s.index)~=s.link then self:Close();return end
    local button,complete=s.button,QuestFrameCompleteQuestButton
    if not button or not button:IsVisible() or button.type~=s.kind or button:GetID()~=s.index or
        not complete or not complete:IsVisible() or not complete:IsEnabled() then return end
    self:Close()
    if QuestInfoItem_OnClick then QuestInfoItem_OnClick(button) else QuestInfoFrame.itemChoice=s.index end
    if complete:IsVisible() and complete:IsEnabled() then complete:Click() end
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
    if wrath then self:InstallQuestButtons() end
end
-- A tap on a quest reward keeps the native selection and opens the comparison.
-- A held finger is only a hover; it cannot be repeated on the same reward.
function D:InstallQuestButtons()
    if not QuestInfoFrame then return end
    for index=1,10 do
        local b=getglobal("QuestInfoItem"..index)
        if b and not b.imitoDetailsHook then
            b.imitoDetailsHook=true
            b:HookScript("OnClick",function(button,mouse)
                button,mouse=button or this,mouse or arg1
                if not (E.touchUI or E==ImitoLegacy) or (mouse and mouse~="LeftButton") or IsModifiedClick() or
                    button.rewardType~="item" or not button:IsVisible() then return end
                D:ShowQuestItem(button)
            end)
        end
    end
    for _,name in ipairs({"QuestFrame","QuestLogFrame","QuestLogDetailFrame"}) do
        local frame=getglobal(name)
        if frame and not frame.imitoDetailsHook then
            frame.imitoDetailsHook=true
            frame:HookScript("OnHide",function() if D.selection and D.selection.quest then D:Close() end end)
        end
    end
end
function D:ShowQuestItem(button)
    local log=QuestInfoFrame.questLog and true or false
    local kind,index=button.type,button:GetID()
    local link
    if log then link=GetQuestLogItemLink(kind,index) else link=GetQuestItemLink(kind,index) end
    if not link then return end
    -- The finger may still hover the reward; its native tooltip would cover the dialog.
    local hover=GameTooltip
    if QuestInfoFrame.tooltip then hover=getglobal(QuestInfoFrame.tooltip) or hover end
    for _,tip in ipairs({hover,GameTooltip}) do
        if tip then
            if tip.shoppingTooltips then for _,shopping in ipairs(tip.shoppingTooltips) do shopping:Hide() end end
            tip:Hide()
        end
    end
    self:Show({quest=true,log=log,kind=kind,index=index,link=link,button=button,
        choose=not log and QuestInfoFrame.chooseItems and kind=="choice" and true or false})
end
function D:Close()
    if self.frame then self.frame:Hide() end
end
local function newButton(parent,width,label,onClick)
    local b=CreateFrame("Button",nil,parent,"UIPanelButtonTemplate")
    b:SetWidth(width);b:SetHeight(32);E:Text(b,label);b:SetScript("OnClick",onClick)
    return b
end
local function translate(text)
    if E.Locale and E.Locale.Translate then return (E.Locale:Translate(text)) end
    return text
end
local function setLabel(region,key,name)
    if name then E:FormatText(region,key,translate(name));region.imitoEnglishLabel=string.format(key,name)
    else E:Text(region,key) end
    if region.GetFontString and E.FitButtonLabel then E:FitButtonLabel(region) end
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
    local close=newButton(f,130,"Close",function() D:Close() end)
    close:SetPoint("BOTTOMRIGHT",f,"BOTTOMRIGHT",-18,14)
    local move=newButton(f,170,"Move equipped item",function()
        local s=D.selection
        if not s or not s.inventory or InCombatLockdown() or GetCursorInfo() or
            GetInventoryItemLink("player",s.inventory)~=s.link then return end
        local id=s.inventory;D:Close();PickupInventoryItem(id)
    end)
    self.move=move;move:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18,14)
    local socket=newButton(f,170,"Socket gems",function() D:OpenSockets(D.selection) end)
    self.socket=socket;socket:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18,52)
    self.equip={}
    if wrath then
        for i=1,2 do
            local index=i
            local equip=newButton(f,BUTTON_WIDTH,"Equip",function() D:Equip(index) end);self.equip[i]=equip
            equip:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18+(i-1)*(BUTTON_WIDTH+10),14)
        end
        local take=newButton(f,BUTTON_WIDTH,"Take this reward",function() D:TakeReward() end)
        self.take=take;take:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",18,14)
    end
    f:SetScript("OnHide",function()
        D.selection=nil;D.targets=nil
        for _,tip in ipairs(D.tips) do tip:Hide() end
        f:UnregisterAllEvents();publish()
    end)
    f:SetScript("OnEvent",function(_,name,unit)
        name,unit=name or event,unit or arg1
        if name=="UNIT_INVENTORY_CHANGED" and unit~="player" then return end
        if name=="PLAYER_REGEN_DISABLED" or name=="QUEST_FINISHED" then D:Close() else D:Refresh() end
    end)
    table.insert(UISpecialFrames,"ImitoItemDetails")
    if E.Actions then E.Actions:RegisterBlockingFrame(f) end
    f:Hide()
end
local function currentLink(s)
    if s.quest then
        if s.log then return GetQuestLogItemLink(s.kind,s.index) end
        return GetQuestItemLink(s.kind,s.index)
    end
    if s.inventory then return GetInventoryItemLink("player",s.inventory) end
    return GetContainerItemLink(s.bag,s.slot)
end
-- Quest rewards open beside the quest window, so the other rewards stay tappable.
local function questAnchor()
    for _,name in ipairs({"QuestFrame","QuestLogFrame","QuestLogDetailFrame"}) do
        local frame=getglobal(name)
        if frame and frame:IsVisible() and frame:GetRight() then return frame end
    end
end
function D:Refresh()
    local s=self.selection;if not s then return end
    local link=currentLink(s)
    if link~=s.link then self:Close();return end
    local f=self.frame;local active={}
    for i,tip in ipairs(self.tips) do
        tip:Hide();tip:SetOwner(f,"ANCHOR_NONE");tip:ClearLines();tip:ClearAllPoints();self.labels[i]:Hide()
    end
    local first=self.tips[1]
    if s.quest then
        if s.log then first:SetQuestLogItem(s.kind,s.index) else first:SetQuestItem(s.kind,s.index) end
    elseif s.inventory then first:SetInventoryItem("player",s.inventory) else first:SetBagItem(s.bag,s.slot) end
    active[1]={tip=first}
    -- Compare with each worn item the selection would replace (both rings, both hands).
    local targets=wrath and not s.inventory and self:Targets(link) or {}
    local bySlot={}
    for _,target in ipairs(targets) do
        for _,slot in ipairs(target.removes) do
            if not bySlot[slot] and table.getn(active)<3 and GetInventoryItemLink("player",slot) then
                local tip=self.tips[table.getn(active)+1]
                tip:SetInventoryItem("player",slot)
                bySlot[slot]={tip=tip,slot=slot,stats=readStats(tip)}
                table.insert(active,bySlot[slot])
            end
        end
    end
    if #targets==0 and not s.inventory and not s.quest then
        for i=2,3 do
            local tip=self.tips[i]
            if tip.SetHyperlinkCompareItem and tip:SetHyperlinkCompareItem(link,i-1) then
                table.insert(active,{tip=tip})
            end
        end
    end
    if #targets>0 and table.getn(active)>1 then
        local new=readStats(first);local done={}
        for _,target in ipairs(targets) do
            local olds,owner={},bySlot[target.slot]
            for _,slot in ipairs(target.removes) do
                if bySlot[slot] then table.insert(olds,bySlot[slot].stats);owner=owner or bySlot[slot] end
            end
            if owner and not done[owner.tip] then done[owner.tip]=true;addDelta(owner.tip,new,olds) end
        end
    end
    self.targets=s.bag and targets or nil
    local width,height=0,0
    for _,entry in ipairs(active) do
        local tip=entry.tip
        for line=1,tip:NumLines() do
            for _,side in ipairs({"Left","Right"}) do
                local text=getglobal(tip:GetName().."Text"..side..line)
                if text then local font,_,flags=text:GetFont();if font then text:SetFont(font,line==1 and 16 or 14,flags) end end
            end
        end
        tip:Show();width=width+tip:GetWidth();height=math.max(height,tip:GetHeight())
    end
    local equipCount=self.targets and math.min(2,table.getn(self.targets)) or 0
    local buttons=math.max(equipCount,s.choose and 1 or 0)
    local canSocket=self:CanSocket(s)
    width=math.max(340,width+36+(table.getn(active)-1)*14,18+buttons*(BUTTON_WIDTH+10)+130+28)
    height=height+104+(canSocket and 38 or 0)
    local uiWidth,uiHeight=UIParent:GetWidth(),UIParent:GetHeight()
    local scale=math.min(1.3,(uiWidth-60)/width,(uiHeight-50)/height)
    f:SetWidth(width);f:SetHeight(height);f:ClearAllPoints()
    local anchor=s.quest and questAnchor()
    local right=anchor and anchor:GetRight()*anchor:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local beside=right and math.min(1.3,(uiWidth-right-24)/width,(uiHeight-50)/height)
    if beside and beside>=.6 then
        f:SetScale(beside);f:SetPoint("LEFT",UIParent,"LEFT",(right+12)/beside,0)
    else
        f:SetScale(scale);f:SetPoint("CENTER",UIParent,"CENTER")
    end
    local x=18;local named=table.getn(active)>2 or table.getn(targets)>1
    for i,entry in ipairs(active) do
        entry.tip:SetPoint("TOPLEFT",f,"TOPLEFT",x,-40)
        local label=self.labels[i];label:ClearAllPoints();label:SetPoint("TOPLEFT",f,"TOPLEFT",x,-16)
        if i==1 then
            E:Text(label,s.quest and "Quest reward" or s.inventory and "Equipped item" or "Selected item")
        elseif named and pairedSlotNames[entry.slot] then
            setLabel(label,"Currently equipped: %s",pairedSlotNames[entry.slot])
        else E:Text(label,"Currently equipped") end
        label:Show()
        x=x+entry.tip:GetWidth()+14
    end
    for i,button in ipairs(self.equip) do
        local target=i<=equipCount and self.targets[i]
        if target then
            if equipCount>1 and pairedSlotNames[target.slot] then setLabel(button,"Equip: %s",pairedSlotNames[target.slot])
            else setLabel(button,"Equip") end
            button:Show()
        else button:Hide() end
    end
    if self.take then
        if s.choose then self.take:Show() else self.take:Hide() end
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
    self.frame:RegisterEvent("PLAYER_REGEN_DISABLED")
    if selection.quest then
        self.frame:RegisterEvent("QUEST_FINISHED");self.frame:RegisterEvent("QUEST_ITEM_UPDATE")
        if selection.log then self.frame:RegisterEvent("QUEST_LOG_UPDATE") end
    end
    publish()
end
