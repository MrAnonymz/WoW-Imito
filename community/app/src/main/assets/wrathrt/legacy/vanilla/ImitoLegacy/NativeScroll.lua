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
    if E.Hook then E:Hook(frame,name,callback) else ImitoLegacy:Hook(frame,name,callback) end
end
local function range(frame)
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
local function interactive(frame)
    if not frame.GetScript then return true end
    return script(frame,"OnMouseDown") or script(frame,"OnMouseUp") or
            script(frame,"OnDragStart") or script(frame,"OnReceiveDrag") or
            script(frame,"OnHyperlinkClick") or script(frame,"OnHyperlinkEnter") or
            script(frame,"OnHyperlinkLeave") or (frame.IsMovable and frame:IsMovable())
end
function S:Attach(frame,viewport)
    if frame.imitoTextDrag or not frame.EnableMouse or not frame.GetScript then return end
    local kind=frame.GetObjectType and frame:GetObjectType()
    if kind~="Frame" and kind~="ScrollFrame" and kind~="SimpleHTML" then return end
    -- Do not replace native interaction: links, draggable rows, purchase/equip
    -- buttons, text selection and scrollbar thumbs must retain their semantics.
    if interactive(frame) then return end
    frame.imitoTextDrag=true
    frame:EnableMouse(true)
    hook(frame,"OnMouseDown",function(_,button) S:Begin(frame,viewport,button or arg1) end)
    hook(frame,"OnMouseUp",function() S:Stop(frame) end)
    hook(frame,"OnHide",function() S:Stop(frame) end)
end
function S:Track(root)
    if busy() or not root then return end
    -- Called at native panel creation/show, never by a per-frame world scan.
    -- Limit both depth and total nodes for custom client/addon panel trees.
    local visited,count={},0
    local function walk(frame,viewport,depth)
        if not frame or visited[frame] or depth>12 or count>=512 then return end
        visited[frame]=true;count=count+1
        local kind=frame.GetObjectType and frame:GetObjectType()
        if kind=="Button" or kind=="CheckButton" or kind=="EditBox" or kind=="Slider" then return end
        if kind=="ScrollFrame" then
            -- Faux lists can have an empty placeholder child while their rows
            -- are siblings. Leave both mouse-transparent and keep native wheel
            -- and scrollbar handlers. A later OnShow can discover real content.
            local child=frame.GetScrollChild and frame:GetScrollChild()
            if not child then return end
            if child.GetObjectType and child:GetObjectType()=="Frame" and
                child.GetRegions and child.GetChildren and
                table.getn({child:GetRegions()})==0 and table.getn({child:GetChildren()})==0 then return end
            if frame.GetVerticalScrollRange and frame.SetVerticalScroll then viewport=frame end
        end
        if viewport then
            -- A new mouse-enabled child must not shield its interactive parent.
            -- Our own handlers are exempt so repeated OnShow can find late text.
            if not frame.imitoTextDrag and interactive(frame) then return end
            S:Attach(frame,viewport)
        end
        if frame.GetChildren then
            for _,child in ipairs({frame:GetChildren()}) do walk(child,viewport,depth+1) end
        end
    end
    walk(root,nil,0)
end
