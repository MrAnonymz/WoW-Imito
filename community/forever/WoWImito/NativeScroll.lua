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
-- Drag native scrollable text/backgrounds. Native buttons, edits, sliders and
-- item drags keep their own mouse handlers; no Android hitbox or wheel guess.
local E=WoWImito or ImitoLegacy
local S={};E.NativeScroll=S
local global=getglobal or function(name) return _G[name] end
local abs,min,max=math.abs,math.min,math.max
local function busy() return E.Busy and E:Busy() or InCombatLockdown and InCombatLockdown() end
local function occupied()
    -- Read live cursor ownership; cached item metadata can outlive a native drop.
    local readCursor=E.Cursor or GetCursorInfo
    return (readCursor and readCursor()) or (CursorHasItem and CursorHasItem()) or
        (CursorHasSpell and CursorHasSpell())
end
local function script(frame,name)
    local ok,value=pcall(frame.GetScript,frame,name)
    if ok then return value end
end
local function hook(frame,name,callback)
    if E.Hook then E:Hook(frame,name,callback) else frame:HookScript(name,callback) end
end
local function range(frame)
    if frame.GetDerivedScrollRange then return WoWImitoForever.ScrollRange(frame) end
    local name=frame.GetName and frame:GetName()
    local bar=frame.ScrollBar or (name and global(name.."ScrollBar"))
    if bar and bar.GetMinMaxValues and bar.GetValue and bar.SetValue then
        local lo,hi=bar:GetMinMaxValues()
        if type(lo)=="number" and type(hi)=="number" and hi>lo then
            return lo,hi,bar:GetValue(),bar
        end
    end
    if frame.GetVerticalScrollRange and frame.GetVerticalScroll and frame.SetVerticalScroll then
        local hi=frame:GetVerticalScrollRange()
        if type(hi)=="number" and hi>0 then return 0,hi,frame:GetVerticalScroll() end
    end
end
local function inside(owner,viewport)
    for i=1,13 do
        if owner==viewport then return true end
        owner=owner and owner.GetParent and owner:GetParent()
        if not owner then return false end
    end
    return false
end
function S:Stop(owner)
    local active=self.active
    if active and (not owner or owner==active.owner or owner==active.viewport) then
        self.active=nil;self.pump:SetScript("OnUpdate",nil)
    end
end
function S:Begin(owner,viewport,button)
    self:Stop()
    if button~="LeftButton" or busy() or occupied() or not viewport:IsVisible() or not inside(owner,viewport) then return end
    local lo,hi,value=range(viewport)
    local scale=viewport:GetEffectiveScale()
    if not lo or type(value)~="number" or not scale or scale<=0 then return end
    local x,y=GetCursorPosition()
    if not x or not y then return end
    self.active={owner=owner,viewport=viewport,x=x,y=y,value=value,scale=scale,started=GetTime()}
    if not self.pump then self.pump=CreateFrame("Frame") end
    self.pump:SetScript("OnUpdate",function() S:Update() end)
end
function S:Update()
    local a=self.active
    if not a then return end
    if busy() or occupied() or not a.owner:IsVisible() or not a.viewport:IsVisible() or not inside(a.owner,a.viewport) or
            a.viewport:GetEffectiveScale()~=a.scale or GetTime()-a.started>15 or
            (IsMouseButtonDown and not IsMouseButtonDown("LeftButton")) then self:Stop();return end
    local x,y=GetCursorPosition()
    if not x or not y then self:Stop();return end
    if not a.dragging then
        -- Small taps and horizontal text gestures do not scroll.
        if abs(y-a.y)<8 or abs(y-a.y)<=abs(x-a.x) then return end
        a.dragging=true
    end
    local lo,hi,current,bar=range(a.viewport)
    if not lo then self:Stop();return end
    -- Cursor Y grows upwards. Dragging content upwards reveals lower text.
    local value=max(lo,min(hi,a.value+(y-a.y)/a.scale))
    if value~=current then
        if bar then bar:SetValue(value) else a.viewport:SetVerticalScroll(value) end
    end
end
-- Appended to the shared drag engine in the Forever package only.
-- Observe mouse events without turning native decorative frames into hitboxes.
-- Quest buttons, NineSlice borders, dropdowns and recycled Settings rows keep
-- exactly the mouse handlers and input flags supplied by the client.
local viewports=setmetatable({}, {__mode="k"})
local function forbidden(frame)
    return not frame or (frame.IsForbidden and frame:IsForbidden())
end
local function control(frame)
    if forbidden(frame) then return true end
    local kind=frame.GetObjectType and frame:GetObjectType()
    return (frame.IsObjectType and frame:IsObjectType("Button")) or
        kind=="Button" or kind=="CheckButton" or kind=="DropdownButton" or
        kind=="EditBox" or kind=="Slider" or script(frame,"OnClick") or
        script(frame,"OnMouseDown") or script(frame,"OnMouseUp") or
        script(frame,"OnDragStart") or script(frame,"OnReceiveDrag") or
        script(frame,"OnHyperlinkClick")
end
local function depth(frame)
    local n=0
    while frame and n<32 do n=n+1;frame=frame:GetParent() end
    return n
end
local function settingsLabel(focus)
    if not SettingsPanel or not inside(focus,SettingsPanel) then return end
    local frame=focus
    for i=1,13 do
        if not frame or forbidden(frame) then return end
        local parent=frame:GetParent()
        -- The native checkbox's text tooltip toggles it on mouse-up. Allow a
        -- vertical drag over this label without toggling the saved setting.
        -- Actual checkboxes, sliders, dropdowns and keybinding buttons retain
        -- their own gestures; quest/NPC handlers are never replaced here.
        if parent and parent.Tooltip==frame and parent.Checkbox and
                not (frame.IsProtected and frame:IsProtected()) and
                not script(frame,"OnMouseDown") and script(frame,"OnMouseUp") then return frame end
        if control(frame) then return end
        frame=parent
    end
end
local function armSettingsLabel(frame)
    frame.imitoSettingsSuppressClick=nil
    local release=script(frame,"OnMouseUp")
    if release~=frame.imitoSettingsRelease then
        frame.imitoSettingsRelease=function(f,...)
            if f.imitoSettingsSuppressClick then f.imitoSettingsSuppressClick=nil;return end
            if release then release(f,...) end
        end
        frame:SetScript("OnMouseUp",frame.imitoSettingsRelease)
    end
end
function S:MouseDown(button)
    self:Stop()
    if button~="LeftButton" or busy() or occupied() then return end
    local focus=GetMouseFoci and GetMouseFoci()[1]
    if forbidden(focus) or focus==UIParent or focus==WorldFrame then return end
    -- These rows belong to Imito, so a vertical drag may cancel their click.
    -- Native settings/quest buttons still own their gestures below.
    local ui=E.UI
    if ui and ui.menuOpen and ui.menuScroll then
        for _,row in ipairs(ui.menuRows or {}) do
            if inside(focus,row) then
                row.imitoMenuSuppressClick=nil
                if not row.imitoMenuDrag then
                    row.imitoMenuDrag=true
                    local click=row:GetScript("OnClick")
                    row:SetScript("OnClick",function(b,...)
                        if b.imitoMenuSuppressClick then b.imitoMenuSuppressClick=nil;return end
                        if click then click(b,...) end
                    end)
                end
                self:Begin(row,ui.menuScroll,button)
                return
            end
        end
    end
    local label=settingsLabel(focus)
    local best,bestDepth=nil,-1
    for viewport in pairs(viewports) do
        if not forbidden(viewport) and viewport:IsVisible() and viewport:IsMouseOver() and
                (inside(focus,viewport) or inside(viewport,focus)) then
            local frame,blocked=focus,false
            -- A native control owns the entire gesture, including its children.
            -- The scroll viewport's own wheel/drag code is left in charge too.
            for i=1,32 do
                if not frame or frame==UIParent then break end
                if frame~=label and control(frame) then blocked=true;break end
                if frame==viewport then break end
                frame=frame:GetParent()
            end
            local d=depth(viewport)
            if not blocked and d>bestDepth and range(viewport) then best,bestDepth=viewport,d end
        end
    end
    if best then
        if label then armSettingsLabel(label) end
        self:Begin(label or best,best,button)
    end
end
local update=S.Update
function S:Update()
    update(self)
    local a=self.active
    if a and a.dragging and a.owner.imitoMenuDrag then a.owner.imitoMenuSuppressClick=true end
    if a and a.dragging and a.owner.imitoSettingsRelease then a.owner.imitoSettingsSuppressClick=true end
end
function S:Track(root)
    if busy() or forbidden(root) then return end
    local visited,count={},0
    local function walk(frame,level)
        if forbidden(frame) or visited[frame] or level>12 or count>=512 then return end
        visited[frame]=true;count=count+1
        local kind=frame.GetObjectType and frame:GetObjectType()
        if (frame.IsObjectType and frame:IsObjectType("Button")) or kind=="Button" or
                kind=="CheckButton" or kind=="DropdownButton" or kind=="EditBox" or kind=="Slider" then return end
        if frame.GetScrollTarget or kind=="ScrollFrame" or kind=="EventScrollFrame" then
            if not viewports[frame] then
                viewports[frame]=true
                hook(frame,"OnHide",function() S:Stop(frame) end)
                WoWImitoForever.WatchScrollContent(frame)
            end
            local child=frame.GetScrollTarget and frame:GetScrollTarget() or
                (frame.GetScrollChild and frame:GetScrollChild())
            if child then walk(child,level+1) end
            return
        end
        if frame.GetChildren then
            for _,child in ipairs({frame:GetChildren()}) do walk(child,level+1) end
        end
    end
    walk(root,0)
end
S.observer=CreateFrame("Frame")
S.observer:RegisterEvent("GLOBAL_MOUSE_DOWN")
S.observer:RegisterEvent("GLOBAL_MOUSE_UP")
S.observer:SetScript("OnEvent",function(_,event,button)
    if event=="GLOBAL_MOUSE_DOWN" then S:MouseDown(button) else S:Stop() end
end)
