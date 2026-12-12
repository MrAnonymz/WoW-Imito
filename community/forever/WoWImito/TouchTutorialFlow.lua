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
-- Start/stop, observed completion and event scheduling.
local E=WoWImito or ImitoLegacy
local T=E.TouchTutorial
local H=T.helpers
local shown,busy,world,touch,publish,bank,menu,bags,chat,bounds=H.shown,H.busy,H.world,H.touch,H.publish,H.bank,H.menu,H.bags,H.chat,H.bounds
local steps=T.steps
function T:Stop()
    if not self.visible then return end
    self.visible=false;self.prompt=false;self.rect=nil;self.positionKey=nil
    self:SyncMenuHover()
    self:BindFeedback(false)
    self.frame:SetScript("OnUpdate",nil);self.frame:Hide();self.highlight:Hide();self.tail:Hide()
    publish()
end
function T:BeginPolling()
    self.elapsed=0;self.pulse=0
    self.frame:SetScript("OnUpdate",function(_,elapsed)
        local dt=elapsed or arg1 or 0
        T.pulse=T.pulse+dt;if T.pulse>2 then T.pulse=T.pulse-2 end
        if T.highlight:IsShown() then T.highlight:SetAlpha(.8+.2*math.cos(T.pulse*math.pi)) end
        T.elapsed=T.elapsed+dt;if T.elapsed<.2 then return end;T.elapsed=0
        if not touch() or busy() then T:Stop();return end
        if not T.prompt then T:Check() end
        if T.visible then T:Position() end
    end)
end
function T:ShowPrompt()
    if not touch() or busy() then return end
    local save=self:Saved()
    if save.resumeAfterSave then save.resumeAfterSave=nil;self:Start();return end
    if save.prompted==self.version or save.complete==self.version then return end
    save.prompted=self.version
    self:Create();self.prompt=true;self.visible=true;self.positionKey=nil
    local f=self.frame;E:Text(f.title,"Welcome to WoW Imito")
    E:Text(f.text,"I'll guide you through the |cffffd67btouch controls|r, one step at a time.\n\nTry moving, assigning |cffffd67bspells and items|r, using chat and arranging your UI.\n\nStart now, or return through |cffffd67bMenu > Touch UI|r.")
    f.status:SetText("");f.back:Hide();f.skip:Hide();f.next:Show();f.next:Enable();E:Text(f.next,"Show tutorial");E:Text(f.later,"Later")
    f:Show();self:Position();self:BeginPolling();publish()
end
function T:Start()
    if not touch() or busy() then E:Message("Start the tutorial outside combat with Touch UI enabled.");return end
    self:Create();local save=self:Saved();save.prompted=self.version
    self.visible=true;self.prompt=false
    self.index=(save.flow~=self.version or save.complete==self.version) and 1 or math.max(1,math.min(table.getn(steps),tonumber(save.step) or 1))
    -- A replay is a new run. Leaving the previous completion marker set would
    -- restart it at step 1 after the required Save lessons.
    save.complete=nil
    self:BindFeedback(true)
    self.frame:Show();self:ShowStep();self:BeginPolling()
end
function T:Restart()
    if not touch() or busy() then E:Message("Start the tutorial outside combat with Touch UI enabled.");return false end
    self:Stop()
    local save=self:Saved()
    save.step=1;save.flow=self.version;save.complete=nil;save.resumeAfterSave=nil
    self.lastAssignedSlot=nil
    self:Start()
    return true
end
function T:ShowStep()
    local step=steps[self.index];self:Saved().step=self.index;self:Saved().flow=self.version
    self.assignmentKind=step.practice
    self.assignmentFirst=1
    self.before=(step.practice=="spell" or step.practice=="item" or step.practice=="macro") and self:Assignments(self.assignmentKind) or nil
    self.nativeActions=0;self.sawXP=false;self.sawClass=false
    self.jumpGrounded=not (IsFalling and IsFalling())
    self.quickItem=nil;self.quickBefore=nil
    self.beforeRows=E:IsSecondSpellRowEnabled()
    self.rowsShown=false;self.rowsHidden=false
    self.beforeScale=E:GetTouchScale();self.appearanceChanged=false;self.sawDetails=false
    self.beforeBank=bank();self.done=not step.practice;self.positionKey=nil;self.targetID=nil;self.lastDone=nil
    self.beforeTarget=UnitGUID and UnitGUID("target") or UnitName and UnitName("target")
    self.advanceAt=nil;self.motionSamples=0;self.routeReady=false;self.hintText=nil;self.targetRect=nil;self.focusID=nil
    if GetPlayerMapPosition then self.beforeX,self.beforeY=GetPlayerMapPosition("player") end
    local p=E.db.controlLayout and E.db.controlLayout[17]
    self.beforeMovement=p and tostring(p[1])..":"..tostring(p[2]) or "default"
    if self.before then
        for slot=self.assignmentFirst,(step.practice=="item" and 3 or (E:IsSecondSpellRowEnabled() and 11 or 6)) do
            local empty
            if step.practice=="item" then empty=self.before[self.beforeBank..":"..slot]==""
            else
                local action=E.Actions and E.Actions:GetAction(slot,self.beforeBank) or E:RawAction(slot,self.beforeBank)
                if GetActionInfo then empty=not action or not GetActionInfo(action)
                else empty=not action or not HasAction(action) end
            end
            if empty then
                self.targetID=step.practice=="item" and slot+6 or slot>6 and slot+19 or slot;break
            end
        end
    end
    if step.practice=="useItem" then
        local items=E.Actions and E.Actions:GetItems(bank()) or E.db.items and E.db.items[bank()]
        for slot=1,3 do if items and items[slot] then
            local state=self:QuickItemState(items[slot])
            if state and state[1]>0 and state[3]==0 then
                self.quickItem=items[slot];self.quickBefore=state;self.targetID=slot+6;break
            end
        end end
    end
    local f=self.frame;E:FormatText(f.title,"%d / %d  %s",self.index,table.getn(steps),E.Locale:Translate(step.title));E:Text(f.text,step.text)
    f.back:Show();if self.index==1 then f.back:Disable() else f.back:Enable() end
    E:Text(f.next,self.index==table.getn(steps) and "Finish" or "Next");E:Text(f.later,"Stop")
    if step.practice then f.next:Hide() else f.next:Show() end
    f.skip:Show()
    self:Check();self:Position();publish()
end
function T:Check()
    local s=steps[self.index];if not s then return end
    if not self.done then
        if self.before then self.done=self:Assigned(self.assignmentKind)
        elseif s.practice=="jump" and IsFalling then
            local falling=IsFalling()
            if not falling then self.jumpGrounded=true end
            self.done=self.jumpGrounded and falling
        elseif s.practice=="useItem" and self.quickBefore then
            local current=self:QuickItemState(self.quickItem)
            self.done=current and (current[1]<self.quickBefore[1] or current[2]>self.quickBefore[2] and current[3]>0)
        elseif s.practice=="bank" then self.done=bank()~=self.beforeBank
        elseif s.practice=="target" then
            local selected=UnitGUID and UnitGUID("target") or UnitName and UnitName("target")
            self.done=selected~=nil and selected~=self.beforeTarget
        elseif s.practice=="bags" then self.done=bags()
        elseif s.practice=="chat" then -- opening Write is checked by the routed hint
        elseif s.practice=="friends" then self.done=shown(WoWImitoForever.SocialFrame())
        elseif s.practice=="menu" then self.done=shown(menu())
        elseif s.practice=="move" and GetPlayerMapPosition then
            local x,y=GetPlayerMapPosition("player")
            if GetUnitSpeed and GetUnitSpeed("player")>0 then self.motionSamples=self.motionSamples+1 end
            if x and y and x>0 and y>0 and self.beforeX and self.beforeX>0 then
                local d=(x-self.beforeX)^2+(y-self.beforeY)^2
                if d>.0004^2 then self.motionSamples=self.motionSamples+1 end
            elseif x and x>0 then self.beforeX,self.beforeY=x,y end
            self.done=self.motionSamples>=4
        elseif s.practice=="camera" and IsMouselooking then
            if IsMouselooking() then self.motionSamples=self.motionSamples+1 end
            self.done=self.motionSamples>=3
        elseif s.practice=="layout" and not E.LayoutEditor.editing then
            local p=E.db.controlLayout and E.db.controlLayout[17]
            local current=p and tostring(p[1])..":"..tostring(p[2]) or "default"
            self.done=current~=self.beforeMovement
        end
    end
    -- Original clients return nil for hidden frames, rather than false.
    -- Keep the gate boolean so a new step cannot retain the previous success text.
    self:Hint()
    self.done=not not self.done
    if self.done and s.practice then
        if not self.advanceAt then self.advanceAt=GetTime()+.8 end
        if GetTime()>=self.advanceAt then self:Advance(1);return end
    end
    if self.lastDone==self.done then return end
    self.lastDone=self.done
    if self.done then self.frame.next:Enable();E:Text(self.frame.status,s.practice and "|cff7ce6a0Well done! Moving to the next step...|r" or "")
    else self.frame.next:Disable();E:Text(self.frame.status,"|cffffd67bTry this step, or tap Skip to continue.|r") end
end
function T:Advance(direction,skip)
    if self.prompt or not self.visible then return end
    if direction>0 and not skip and not self.done then return end
    local index=self.index+direction
    while index>=1 and index<=table.getn(steps) and steps[index].optional and not steps[index].optional() do index=index+direction end
    if index>table.getn(steps) then self:Saved().complete=self.version;self:Stop();return end
    self.index=math.max(1,index);self:ShowStep()
end
local events=CreateFrame("Frame")
events:RegisterEvent("PLAYER_ENTERING_WORLD");events:RegisterEvent("PLAYER_LEAVING_WORLD");events:RegisterEvent("PLAYER_REGEN_DISABLED");events:RegisterEvent("PLAYER_REGEN_ENABLED")
events:RegisterEvent("PLAYER_TARGET_CHANGED")
events:SetScript("OnEvent",function(_,ev)
    ev=ev or event
    -- Vanilla has no GUID API; two different wolves can have the same name.
    if ev=="PLAYER_TARGET_CHANGED" then if UnitName and UnitName("target") then T:Notify("target") end;return end
    if ev=="PLAYER_REGEN_ENABLED" then if T.restoreFeedback then T:BindFeedback(false) end;return end
    if ev~="PLAYER_ENTERING_WORLD" then events:SetScript("OnUpdate",nil);T:Stop();return end
    local elapsed=0
    events:SetScript("OnUpdate",function(_,dt)
        elapsed=elapsed+(dt or arg1 or 0)
        if elapsed<4 then return end
        if touch() then events:SetScript("OnUpdate",nil);T:ShowPrompt()
        elseif elapsed>30 then events:SetScript("OnUpdate",nil) end
    end)
end)
