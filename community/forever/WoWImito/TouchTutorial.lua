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
-- Shared, optional walkthrough. Lua 5.0-compatible; never casts, equips or
-- changes assignments on the player's behalf. No polling while dismissed.
local E=WoWImito or ImitoLegacy
local T={version=4};E.TouchTutorial=T
local function shown(f) return f and f.IsVisible and f:IsVisible() end
local function busy() return InCombatLockdown and InCombatLockdown() or UnitAffectingCombat("player") end
local function world() return E.state and E.state.world or E.world end
local function touch()
    return world() and E.db and (E~=WoWImito or E.touchUI) and not (E.Controller and E.Controller.cpActive)
end
local function publish() if E.UpdateBridge then E:UpdateBridge() elseif E.Publish then E:Publish() end end
local function bank() return E.Actions and E.Actions:GetBank() or E:GetBank() end
local function menu() return E.UI and E.UI.menuPanel or E.menu end
local function bags()
    for _,name in ipairs({"Bagnon","BagnonFrameinventory","ContainerFrame1","ContainerFrame2","ContainerFrame3","ContainerFrame4","ContainerFrame5","ContainerFrameCombinedBags"}) do
        if shown(getglobal(name)) then return true end
    end
    return false
end
local function chat() return E.state and E.state.chatOpen or E.chatOpen end
local function bounds(f)
    if not shown(f) then return end
    local x,y=f:GetCenter();if not x or not y then return end
    local s=f:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local w,h=f:GetWidth()*s,f:GetHeight()*s
    return {x*s-w/2,UIParent:GetHeight()-y*s-h/2,w,h}
end
-- Small shared adapter surface; each module owns one tutorial concern.
T.helpers={shown=shown,busy=busy,world=world,touch=touch,publish=publish,
    bank=bank,menu=menu,bags=bags,chat=chat,bounds=bounds}
local feedback={"IMITOTUTORIALJUMP","IMITOTUTORIALAUTORUN","IMITOTUTORIALWALK","IMITOTUTORIALSTOP"}
function T:BindFeedback(enabled)
    if busy() then if not enabled then self.restoreFeedback=true end;return end
    self.restoreFeedback=nil
    if not enabled then
        if self.feedbackBound and ClearOverrideBindings then ClearOverrideBindings(self.frame) end
        for key,old in pairs(self.oldFeedback or {}) do
            if string.find(GetBindingAction(key) or "","^IMITOTUTORIAL") then SetBinding(key,old~="" and old or nil) end
        end
        self.feedbackBound=nil;self.oldFeedback=nil;return
    end
    if self.feedbackBound then return end
    for i,command in ipairs(feedback) do
        -- Use keys supported by the original clients' DirectInput path.
        -- Injected VK_F13..F16 are accepted as bindings but lost by that path.
        local key="CTRL-SHIFT-F"..i
        if SetOverrideBinding then SetOverrideBinding(self.frame,true,key,command)
        elseif SetBinding and GetBindingAction then
            self.oldFeedback=self.oldFeedback or {};self.oldFeedback[key]=GetBindingAction(key) or "";SetBinding(key,command)
        end
    end
    self.feedbackBound=true
end
function ImitoTutorialNativeInput(action) T:NativeAction(action) end
function T:NativeAction(action)
    if not self.visible or self.prompt or busy() then return end
    local step=self.steps[self.index]
    if step and step.practice=="autorun" and action=="autorunStop" then
        self.done=self.nativeActions>0;return
    end
    if not step or step.practice~=action then return end
    self.nativeActions=(self.nativeActions or 0)+1
    if action=="jump" or action=="walk" and self.nativeActions>=2 then self.done=true end
    self.positionKey=nil
end
function T:Assignments(kind)
    local result={}
    for page=1,3 do
        for slot=1,(kind=="item" and 3 or 11) do
            local key=page..":"..slot
            if kind=="item" then
                local items=E.Actions and E.Actions:GetItems(page) or E.db.items and E.db.items[page]
                result[key]=items and items[slot] and tostring(items[slot]) or ""
            elseif not GetActionInfo and E.RawAction then
                local action=E:RawAction(slot,page)
                local macro=GetActionText(action)
                result[key]=(kind=="macro" and macro) or (kind=="spell" and not macro and GetActionTexture(action)) or ""
            else
                -- GetAction's optional bank argument keeps the visible page untouched.
                local action=E.Actions and E.Actions:GetAction(slot,page) or E:RawAction(slot,page)
                local typ,id,sub
                if action then typ,id,sub=GetActionInfo(action) end
                result[key]=typ==kind and tostring(id)..":"..tostring(sub) or ""
            end
        end
    end
    return result
end
function T:Assigned(kind)
    for key,value in pairs(self:Assignments(kind)) do
        local _,_,slot=string.find(key,":(%d+)$")
        if value~="" and value~=self.before[key] and (not self.assignmentFirst or tonumber(slot)>=self.assignmentFirst) then return true end
    end
    return false
end
function T:QuickItemState(id)
    if not id or not GetContainerNumSlots or not GetContainerItemLink then return end
    local count,start,duration=0,0,0
    for bag=0,4 do for slot=1,GetContainerNumSlots(bag) do
        local link=GetContainerItemLink(bag,slot)
        local _,_,item=string.find(link or "","item:(%d+)")
        if tonumber(item)==tonumber(id) then
            local _,amount=GetContainerItemInfo(bag,slot);count=count+(amount or 1)
            local s,d=GetContainerItemCooldown(bag,slot)
            if (s or 0)>start then start=s;duration=d or 0 end
        end
    end end
    return {count,start,duration}
end
