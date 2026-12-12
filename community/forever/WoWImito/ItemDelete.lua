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
-- Explicit touch request only. Blizzard owns confirmation, cancellation and deletion.
local E=WoWImito or ImitoLegacy
local I=E.Inventory
local function shown(frame) return frame and frame:IsVisible() end
local function confirmation(name)
    local dialog=StaticPopupDialogs and StaticPopupDialogs[name]
    return dialog and type(dialog.OnAccept or dialog.OnButton1)=="function" and dialog
end
function I:CanDelete()
    -- Original 1.12 has no cursor identity API. Keep its native inventory path
    -- instead of offering a destructive action that cannot verify ownership.
    return type(GetCursorInfo)=="function" and type(GetContainerNumSlots)=="function" and
        type(StaticPopup_Show)=="function" and StaticPopupDialogs and
        confirmation("DELETE_ITEM") and confirmation("DELETE_GOOD_ITEM") and
        not shown(MerchantFrame) and not shown(BankFrame) and not shown(TradeFrame)
end
function I:DeleteInventorySignature()
    local values={}
    for bag=0,4 do
        local slots=GetContainerNumSlots(bag)
        if type(slots)~="number" or slots<0 or slots>200 or slots~=math.floor(slots) then return end
        table.insert(values,tostring(slots))
        for slot=1,slots do
            local link=GetContainerItemLink(bag,slot)
            local count=0
            if link then
                local icon,number=GetContainerItemInfo(bag,slot);count=number
                if type(count)~="number" or count<1 then return end
            end
            table.insert(values,link or "");table.insert(values,tostring(count))
        end
    end
    return table.concat(values,"\001")
end
function I:DeleteCursorMatches(p,light)
    if not p or type(GetCursorInfo)~="function" then return false end
    local kind,id,link=GetCursorInfo()
    return kind=="item" and id==p.id and link==p.link and
        (light or (p.signature and p.signature==self:DeleteInventorySignature()))
end
function I:CancelDeleteRequest()
    local p=self.deletePending;self.deletePending=nil
    if p and p.dialog and p.dialog.which==p.which and shown(p.dialog) then
        -- Hiding does not call the native Cancel/ClearCursor handler. A foreign
        -- cursor always remains owned by the player who picked it up.
        StaticPopup_Hide(p.which)
    end
end
function I:CheckDeleteRequest(light)
    local p=self.deletePending
    if not p then return false end
    if not p.dialog or p.dialog.which~=p.which or not shown(p.dialog) then
        self.deletePending=nil;return false
    end
    if not self:DeleteCursorMatches(p,light) or
        (InCombatLockdown and InCombatLockdown()) then self:CancelDeleteRequest();return false end
    return true
end
function I:DeleteConfirmation(nativeName)
    local which="IMITO_"..nativeName
    if StaticPopupDialogs[which] then return which end
    local native=StaticPopupDialogs[nativeName]
    local copy={};for key,value in pairs(native) do copy[key]=value end
    -- Use the native text, layout, typed requirement and handlers unchanged
    -- inside an owned dialog. Validate identity at the actual Yes/Enter/No,
    -- not just at an event that may arrive after another inventory action.
    local accept=native.OnAccept or native.OnButton1
    local cancel=native.OnCancel or native.OnButton2
    copy.OnAccept=function(a,b,c)
        if I:CheckDeleteRequest() then I.deletePending=nil;return accept(a,b,c) end
    end
    copy.OnCancel=function(a,b,c)
        if I:CheckDeleteRequest() then I.deletePending=nil;if cancel then return cancel(a,b,c) end end
    end
    if native.EditBoxOnEnterPressed then
        copy.EditBoxOnEnterPressed=function(a,b,c)
            if I:CheckDeleteRequest() then return native.EditBoxOnEnterPressed(a,b,c) end
        end
    end
    if native.EditBoxOnEscapePressed then
        copy.EditBoxOnEscapePressed=function(a,b,c)
            if I:CheckDeleteRequest() then return native.EditBoxOnEscapePressed(a,b,c) end
        end
    end
    copy.OnUpdate=function(a,b,c)
        -- Full bag comparisons happen at events and actual actions, never every frame.
        if I:CheckDeleteRequest(true) and native.OnUpdate then return native.OnUpdate(a,b,c) end
    end
    StaticPopupDialogs[which]=copy
    return which
end
function I:RequestDelete()
    local s=self.selection
    if not s or not self:CanDelete() then return end
    if (E.Busy and E:Busy()) or (InCombatLockdown and InCombatLockdown()) then
        E:Message("Use your quick slots during combat. Item setup is available after combat.");return
    end
    local readCursor=E.Cursor or GetCursorInfo
    if (readCursor and readCursor()) or CursorHasItem() or CursorHasSpell() or
        (SpellIsTargeting and SpellIsTargeting()) then
        E:Message("The item changed or is busy. Tap it again.");return
    end
    if type(s.bag)~="number" or s.bag<0 or s.bag>4 or s.bag~=math.floor(s.bag) or
        type(s.slot)~="number" or s.slot<1 or s.slot~=math.floor(s.slot) then return end
    local _,count,locked=GetContainerItemInfo(s.bag,s.slot)
    if locked or GetContainerItemLink(s.bag,s.slot)~=s.link then
        E:Message("The item changed or is busy. Tap it again.");self:Close();return
    end
    local name,link,quality
    if E.ItemInfo then name,link,quality=E.ItemInfo(s.id)
    else name,link,quality=GetItemInfo(s.link) end
    if not name or type(quality)~="number" then
        E:Message("The item changed or is busy. Tap it again.");return
    end
    -- Same rarity rule as native UIParent DELETE_ITEM_CONFIRM. Rare and better
    -- retain the native typed DELETE requirement; no popup callback is replaced.
    local which=self:DeleteConfirmation(quality>=3 and "DELETE_GOOD_ITEM" or "DELETE_ITEM")
    self:Close()
    PickupContainerItem(s.bag,s.slot)
    if not CursorHasItem() then return end
    local pending={id=s.id,link=s.link,which=which,signature=self:DeleteInventorySignature()}
    if not self:DeleteCursorMatches(pending) then
        E:Message("An item is on the cursor. Place it in a bag slot or cancel normally.");return
    end
    -- The player selected this exact live slot with an initially empty cursor.
    -- A failed popup leaves the item on its normal cursor for manual placement.
    local label=s.link
    if type(count)=="number" and count>1 then label=label.." x"..count end
    pending.dialog=StaticPopup_Show(which,label)
    if pending.dialog then self.deletePending=pending else
        E:Message("An item is on the cursor. Place it in a bag slot or cancel normally.")
    end
end
if type(GetCursorInfo)=="function" then
    local events=CreateFrame("Frame")
    events:RegisterEvent(WoWImitoForever and "CURSOR_CHANGED" or "CURSOR_UPDATE")
    events:RegisterEvent("BAG_UPDATE");events:RegisterEvent("PLAYER_REGEN_DISABLED")
    events:SetScript("OnEvent",function() I:CheckDeleteRequest() end)
end
