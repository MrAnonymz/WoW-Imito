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
-- Keep native secure actions, but never leave invisible stock hit targets alive.
-- Shared by original Vanilla, TBC and Wrath; no per-frame enforcement.
local E = WoWImito or ImitoLegacy
local N = {}; E.NativeBars = N
local function busy() return (InCombatLockdown and InCombatLockdown()) or (E.Busy and E:Busy()) end
local events=CreateFrame("Frame")
local function touch() return E.db and (E==ImitoLegacy or E.touchUI) end

local function externalLayout(bar,name)
    return (MovAny and MovAny.IsModified and
        (MovAny:IsModified(name) or MovAny:IsModified(name.."HorizontalMover"))) or
        (bar.systemInfo and bar.IsInDefaultPosition and not bar:IsInDefaultPosition())
end
local function cursorKind()
    if E.Cursor then return E.Cursor() end
    if GetCursorInfo then return GetCursorInfo() end
end
local assignable={spell=true,macro=true,item=true,companion=true,mount=true,flyout=true}
local function stopWatching()
    N.source=nil
    if N.waiter then N.waiter:SetScript("OnUpdate",nil) end
end
local function finishSelection()
    stopWatching()
    if N.openedEditor and not busy() then
        if E.state.editMode then E.Actions:SetEditMode(false,true) end
        N.openedEditor=nil
    end
end
local function sourceVisible(label)
    if label=="Bags" then
        for _,name in ipairs({"ContainerFrame1","ContainerFrameCombinedBags","Bagnon","BagnonFrameinventory"}) do
            local bags=getglobal(name)
            if bags and bags.IsVisible and bags:IsVisible() then return true end
        end
        for i=2,13 do
            local bag=getglobal("ContainerFrame"..i)
            if bag and bag:IsVisible() then return true end
        end
        return false
    end
    local frame
    if label=="Macros" then frame=MacroFrame
    elseif label=="Professions" then frame=ProfessionsFrame
    elseif label=="Mounts" then frame=CollectionsJournal
    else frame=E.Actions and E.Actions:GetSpellbookFrame() or SpellBookFrame end
    return frame and frame:IsVisible()
end
local function extraAction(bar,i)
    local b=getglobal(bar:GetName().."Button"..i)
    if not b then return end
    if ActionButton_CalculateAction then return ActionButton_CalculateAction(b,"LeftButton") end
    return b.action or (ActionButton_GetPagedID and ActionButton_GetPagedID(b))
end
function N:AssignExtra(bar,i)
    if busy() or not bar or not bar:IsVisible() then return end
    local kind=cursorKind()
    if not assignable[kind] then return end
    local action=extraAction(bar,i)
    if action then PlaceAction(action);return HasAction(action) end
end
function N:OpenSlots(bar,number)
    if busy() or not bar:IsVisible() then return end
    if not self.picker then
        local f=CreateFrame("Frame","ImitoExtraBarSlots",UIParent);self.picker=f
        f:SetFrameStrata("FULLSCREEN_DIALOG");f:EnableMouse(true);f:SetWidth(340);f:SetHeight(190)
        f:SetPoint("CENTER",UIParent,"CENTER",0,0)
        f:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",edgeSize=14})
        f:SetBackdropColor(.03,.03,.04,.98)
        f.title=f:CreateFontString(nil,"OVERLAY","GameFontNormal");f.title:SetPoint("TOP",f,"TOP",0,-12)
        local hint=f:CreateFontString(nil,"OVERLAY","GameFontHighlightSmall")
        hint:SetWidth(316);hint:SetPoint("TOP",f,"TOP",0,-32);E:Text(hint,"Choose a spell, macro or item, then tap a slot")
        f.cells={}
        for i=1,12 do
            local slot=i
            local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
            local row=math.floor((i-1)/6)
            b:SetWidth(46);b:SetHeight(38);b:SetPoint("TOPLEFT",f,"TOPLEFT",14+(i-1-row*6)*53,-61-row*40)
            b.icon=b:CreateTexture(nil,"ARTWORK");b.icon:SetAllPoints(b)
            b:SetText(tostring(i));f.cells[i]=b
            b:SetScript("OnClick",function() if N:AssignExtra(f.bar,slot) then f:Hide() end end)
            b:SetScript("OnReceiveDrag",b:GetScript("OnClick"))
        end
        local function source(label,x,callback,y)
            local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
            b:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",x,y or 10);b:SetWidth(78);b:SetHeight(30);E:Text(b,label)
            b:SetScript("OnClick",function()
                if busy() then return end
                if callback and cursorKind() then return end
                f.openingSource=callback
                f:Hide()
                f.openingSource=nil
                if not callback then return end
                local selectedBar,selectedNumber=f.bar,f.number
                local editing=E.state and E.state.editMode
                N.source=label
                callback()
                if not editing and E.state and E.state.editMode then N.openedEditor=true end
                -- Only wait while selecting from a source. Placement itself
                -- always runs on the player's tap, never a timer/combat event.
                local elapsed,age=0,0
                N.waiter:SetScript("OnUpdate",function(_,dt)
                    local delta=dt or arg1 or 0
                    age=age+delta;elapsed=elapsed+delta
                    if elapsed<.15 then return end
                    elapsed=0
                    if busy() or not selectedBar:IsVisible() then finishSelection()
                    elseif assignable[cursorKind()] then N:OpenSlots(selectedBar,selectedNumber)
                    elseif age>1 and not sourceVisible(label) then finishSelection() end
                end)
            end)
        end
        N.waiter=CreateFrame("Frame")
        source("Spells",10,function()
            if E.Actions then E.Actions:SetEditMode(true) end
            if not sourceVisible("Spells") then
                if WoWImitoForever then WoWImitoForever.ToggleSpellBook(BOOKTYPE_SPELL)
                else ToggleSpellBook(BOOKTYPE_SPELL) end
            end
            if E.TrackSpellbook then
                E:TrackSpellbook()
                if not E.spellPicking and SpellBookFrame.imitoAssign then SpellBookFrame.imitoAssign:Click() end
            end
        end)
        source("Macros",90,function()
            if not ShowMacroFrame and LoadAddOn then LoadAddOn("Blizzard_MacroUI") end
            if ShowMacroFrame then ShowMacroFrame() end
            if E.InstallMacroAssignment then E:InstallMacroAssignment() end
        end)
        source("Bags",170,function() OpenAllBags() end)
        source("Cancel",250,nil)
        if WoWImitoForever then
            f:SetHeight(222)
            source("Professions",10,WoWImitoForever.OpenProfessionAssignment,44)
            if CollectionsJournal_LoadUI then
                source("Mounts",90,function()
                    CollectionsJournal_LoadUI()
                    if CollectionsJournal and CollectionsJournal_SetTab then
                        ShowUIPanel(CollectionsJournal)
                        CollectionsJournal_SetTab(CollectionsJournal,COLLECTIONS_JOURNAL_TAB_INDEX_MOUNTS or 1)
                    end
                end,44)
            end
        end
        table.insert(UISpecialFrames,"ImitoExtraBarSlots")
        f:RegisterEvent("PLAYER_REGEN_DISABLED");f:RegisterEvent("PLAYER_LEAVING_WORLD")
        f:RegisterEvent("PLAYER_REGEN_ENABLED")
        f:SetScript("OnHide",function() if not f.openingSource then finishSelection() end end)
        f:SetScript("OnEvent",function(_,ev)
            if (ev or event)=="PLAYER_REGEN_ENABLED" then
                if N.openedEditor and not N.source and not f:IsShown() then finishSelection() end
            else
                f:Hide();finishSelection()
            end
        end)
    end
    stopWatching()
    local f=self.picker;f.bar=bar;f.number=number
    E:FormatText(f.title,"Action bar %s",number)
    for i,b in ipairs(f.cells) do
        local action=extraAction(bar,i)
        b.icon:SetTexture(action and GetActionTexture(action))
        if i<=(bar.numButtonsShowable or 12) then b:Show() else b:Hide() end
    end
    f:Show()
end
local function attachGrip(bar,number)
    local grip=CreateFrame("Button",nil,bar,"UIPanelButtonTemplate")
    bar.imitoGrip=grip
    grip:SetWidth(30);grip:SetHeight(30);grip:SetText(tostring(number))
    grip:SetPoint("RIGHT",bar,"LEFT",-2,0)
    grip:SetMovable(true);grip:RegisterForDrag("LeftButton")
    grip:SetScript("OnClick",function() if not (E.LayoutEditor and E.LayoutEditor.editing) then N:OpenSlots(bar,number) end end)
    grip:SetScript("OnDragStart",function()
        if busy() then return end
        grip.startX,grip.startY=GetCursorPosition()
        grip:StartMoving()
    end)
    grip:SetScript("OnDragStop",function()
        if not grip.startX then return end
        grip:StopMovingOrSizing()
        if not busy() then
            local x,y=GetCursorPosition()
            local cx,cy=bar:GetCenter()
            if cx and cy then
                local s=bar:GetEffectiveScale()/UIParent:GetEffectiveScale()
                local ui=UIParent:GetEffectiveScale()
                E.db.extraBarPositions=E.db.extraBarPositions or {}
                E.db.extraBarPositions[number]={(cx*s+(x-grip.startX)/ui)/UIParent:GetWidth(),
                    (cy*s+(y-grip.startY)/ui)/UIParent:GetHeight()}
            end
        end
        grip.startX=nil
        grip:ClearAllPoints();grip:SetPoint("RIGHT",bar,"LEFT",-2,0)
        N:ScheduleExtras()
    end)
end
local function anchor(frame,point,parent,relative,x,y)
    local p,r,rp,dx,dy=frame:GetPoint(1)
    if p==point and r==parent and rp==relative and math.abs((dx or 0)-x)<.05
            and math.abs((dy or 0)-y)<.05 and frame:GetNumPoints()==1 then return end
    frame:ClearAllPoints();frame:SetPoint(point,parent,relative,x,y)
end
local function addFrame(rects,frame)
    if not frame or not frame:IsVisible() or frame:GetAlpha()==0 then return end
    local x,y=frame:GetCenter()
    if not x or not y then return end
    local s=frame:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local w,h=frame:GetWidth()/2,frame:GetHeight()/2
    table.insert(rects,{(x-w)*s,(y-h)*s,(x+w)*s,(y+h)*s})
end
local function addAuras(rects,frame)
    -- Modern aura frames reserve a large, mostly empty edit-mode rectangle.
    -- Reserve visible icons instead of that empty canvas; otherwise one buff
    -- can push a centered action bar halfway across the display.
    local container=frame and frame.AuraContainer
    if container and container.GetChildren then
        for _,button in ipairs({container:GetChildren()}) do addFrame(rects,button) end
        addFrame(rects,frame.CollapseAndExpandButton)
    else addFrame(rects,frame) end
end
local function occupied()
    local rects={}
    local editor=E.LayoutEditor
    if editor then
        for _,frame in pairs(editor.frames) do addFrame(rects,frame) end
        for _,id in ipairs({17,18,31}) do
            local x,y,r=editor:NativePosition(id)
            y=UIParent:GetHeight()-y
            table.insert(rects,{x-r,y-r,x+r,y+r})
        end
    end
    if E.ClassBars then
        addFrame(rects,E.ClassBars.petDrawer)
        addFrame(rects,E.ClassBars.formDrawer)
    end
    for _,name in ipairs({"PlayerFrame","TargetFrame","MinimapCluster","ImitoExperience",
            "TitanPanelBarButton","TitanPanelBottomBarButton"}) do
        addFrame(rects,getglobal(name))
    end
    return rects
end
-- Work in UIParent coordinates. For each candidate row, occupied rectangles
-- rule out intervals of possible center points. Their endpoints and the
-- preferred center are sufficient to find the closest clear placement.
local function fit(rects,cols,count,unit,gap,grip,desiredX,desiredY,centered)
    local w=cols*(unit+gap)-gap
    local h=math.ceil(count/cols)*(unit+gap)-gap
    local l,r=w/2+grip,w/2
    local screenW,screenH=UIParent:GetWidth(),UIParent:GetHeight()
    if l+r+8>screenW or h+8>screenH then return end
    local dx=math.max(l+4,math.min(screenW-r-4,desiredX))
    local dy=math.max(h/2+5,math.min(screenH-h/2-5,desiredY))
    local ys={dy};local best,x,y
    for _,o in ipairs(rects) do
        table.insert(ys,o[2]-h/2-4);table.insert(ys,o[4]+h/2+4)
    end
    for _,cy in ipairs(ys) do
        if cy>=h/2+4 and cy<=screenH-h/2-4 then
            local xs={dx};local blocked={}
            for _,o in ipairs(rects) do
                if cy+h/2+3>o[2] and cy-h/2-3<o[4] then
                    table.insert(blocked,o)
                    if not centered then table.insert(xs,o[1]-r-4);table.insert(xs,o[3]+l+4) end
                end
            end
            for _,cx in ipairs(xs) do
                if cx>=l+4 and cx<=screenW-r-4 then
                    local cost=(cx-desiredX)^2+2*(cy-desiredY)^2
                    if not best or cost<best then
                        local clear=true
                        for _,o in ipairs(blocked) do
                            if cx+r+3>o[1] and cx-l-3<o[3] then clear=false;break end
                        end
                        if clear then best,x,y=cost,cx,cy end
                    end
                end
            end
        end
    end
    return best,x,y,w,h
end
local function layoutBar(bar,number,rects,external,stable)
    local name=bar:GetName()
    if external then
        if bar.imitoPositionManagerOwned then
            if bar.ignoreFramePositionManager==true then
                bar.ignoreFramePositionManager=bar.imitoPreviousPositionManager
            end
            bar.imitoPositionManagerOwned=nil
            bar.imitoPreviousPositionManager=nil
        end
        if bar.imitoGrip then bar.imitoGrip:Hide() end
        return
    end
    if not bar.imitoGrip then attachGrip(bar,number) end
    local editor=E.LayoutEditor
    local editing=editor and editor.editing
    if bar.imitoGrip.editing~=not not editing then
        bar.imitoGrip.editing=not not editing
        -- Android forwards left-button drags throughout the layout editor.
        -- Its full-screen input shield otherwise captures the handle.
        bar.imitoGrip:SetFrameStrata(editing and "DIALOG" or bar:GetFrameStrata())
        bar.imitoGrip:SetFrameLevel((editing and editor.screen or bar):GetFrameLevel()+2)
    end
    bar.imitoGrip:Show()
    if bar.imitoGrip.startX then return end
    local first=getglobal(name.."Button1")
    if not first then return end
    local scale=UIParent:GetEffectiveScale()/bar:GetEffectiveScale()
    local screenWidth,screenHeight=UIParent:GetWidth(),UIParent:GetHeight()
    local width,height=screenWidth*scale,screenHeight*scale
    local count=math.max(1,math.min(12,bar.numButtonsShowable or 12))
    local single=number==4 or number==5
    -- A modest 43.2-unit touch target in UIParent coordinates for both client
    -- families. Native managers can rescale a bar or change button geometry
    -- after login / opening panels: neither may change our default footprint.
    -- User-owned layouts and scales have already returned above.
    bar.imitoButtonSize=bar.imitoButtonSize or first:GetWidth()*first:GetScale()
    local preferred=single and 43.2*scale or bar.imitoButtonSize
    local gap,grip,edge=3*scale,32*scale,5*scale
    local size=math.min(preferred,(width-70*scale)/(single and count or math.min(6,count))-gap)
    if size<=0 then return end
    local pos=E.db.extraBarPositions and E.db.extraBarPositions[number]
    local savedX,savedY=pos and pos[1],pos and pos[2]
    local cachePlacement=stable and not (editing and editor.drag)
    -- Initialize a saved touch layout's revision before comparing it on later refreshes.
    if cachePlacement and editor and editor.revision==0 then editor:Revision() end
    local revision=cachePlacement and editor and editor.revision
    local placement=cachePlacement and bar.imitoStablePlacement
    local cols,x,y,length,tall
    if placement and placement.screenWidth==screenWidth and placement.screenHeight==screenHeight
            and placement.count==count and placement.savedX==savedX and placement.savedY==savedY
            and placement.revision==revision then
        -- Native refreshes can reset the anchor or scale while HUD obstacles appear.
        -- Restore the fitted placement in UIParent units with the current bar scale.
        cols,x,y=count,placement.x*scale,placement.y*scale
        length,tall=placement.width*scale,placement.height*scale
    else
        if stable then bar.imitoStablePlacement=nil end
        local cx,cy=width/2,number==5 and height-size/2-edge or size/2+edge
        if number==6 then cy=cy+size+8 end
        if pos then cx,cy=savedX*width,savedY*height end
        local best
        local rows=single and {count} or {count,math.ceil(count/2),math.ceil(count/3),math.ceil(count/4),math.ceil(count/6),1}
        for _,n in ipairs(rows) do
            local cost,px,py,w,h=fit(rects,n,count,size/scale,gap/scale,grip/scale,cx/scale,cy/scale,single and not pos)
            if cost then
                cost=cost+((math.ceil(count/n)-1)*size/scale)^2
                if not best or cost<best then best,cols,x,y,length,tall=cost,n,px*scale,py*scale,w*scale,h*scale end
                if cost==0 then break end
            end
        end
        if not best then return end
        if cachePlacement then
            bar.imitoStablePlacement={screenWidth=screenWidth,screenHeight=screenHeight,count=count,
                savedX=savedX,savedY=savedY,revision=revision,x=x/scale,y=y/scale,width=length/scale,height=tall/scale}
        end
    end
    -- Wrath's secure frame-position delegate also runs without the public
    -- wrapper, e.g. when mounting/dismissing a pet. Opt this touch-owned bar
    -- out of native placement before anchoring it, including during combat.
    -- Do not alter the manager's shared table or other frames. Older clients
    -- which do not read this flag retain their existing event-driven hooks.
    if UIPARENT_MANAGED_FRAME_POSITIONS and UIPARENT_MANAGED_FRAME_POSITIONS[name] then
        if not bar.imitoPositionManagerOwned then
            bar.imitoPreviousPositionManager=bar.ignoreFramePositionManager
            bar.imitoPositionManagerOwned=true
        end
        if not bar.ignoreFramePositionManager then bar.ignoreFramePositionManager=true end
    end
    table.insert(rects,{(x-length/2-grip)/scale,(y-tall/2)/scale,(x+length/2)/scale,(y+tall/2)/scale})
    if bar:GetWidth()~=length then bar:SetWidth(length) end
    if bar:GetHeight()~=tall then bar:SetHeight(tall) end
    for i=1,count do
        local button=getglobal(name.."Button"..i)
        if button then
            -- Native templates contain fixed-size border art, cooldowns and
            -- overlays. Resizing just the button stretches its icon while
            -- leaving those regions at their original dimensions. Scale the
            -- complete native button so every layer and its hit target agree.
            local parentScale=button:GetEffectiveScale()/button:GetScale()/bar:GetEffectiveScale()
            local buttonScale=size/button:GetWidth()/parentScale
            if button:GetScale()~=buttonScale then button:SetScale(buttonScale) end
            local row=math.floor((i-1)/cols)
            anchor(button,"TOPLEFT",bar,"TOPLEFT",(i-1-row*cols)*(size+gap)/(buttonScale*parentScale),
                    -row*(size+gap)/(buttonScale*parentScale))
        end
    end
    anchor(bar,"CENTER",UIParent,"BOTTOMLEFT",x,y)
end
function N:LayoutExtras()
    if not touch() then return end
    if busy() then self.extrasPending=true;return end
    self.extrasPending=false
    local rects,aurasAdded
    for number=4,6 do
        local bar=number==4 and MultiBarRight or number==5 and MultiBarLeft or number==6 and MultiBar5
        local stable=number==4 and self.stabilizeBottomBar
        local shown=bar and bar:IsShown()
        local external=bar and (shown or (stable and bar.imitoStablePlacement)) and externalLayout(bar,bar:GetName())
        if stable and external then bar.imitoStablePlacement=nil end
        if shown then
            rects=rects or occupied()
            if not aurasAdded and not stable then
                for _,name in ipairs({"BuffFrame","DebuffFrame","TemporaryEnchantFrame"}) do
                    addAuras(rects,getglobal(name))
                end
                aurasAdded=true
            end
            if external then addFrame(rects,bar) end
            layoutBar(bar,number,rects,external,stable)
        end
    end
end
-- Report measured MultiBarRight geometry only when the real Wrath touch layout
-- is active. The batch consumer must never infer a bar from a saved/default
-- rectangle: every coordinate below comes from the live native button frames.
local function finite(value)
    return type(value)=="number" and value==value and value<math.huge and value>-math.huge
end
function N:Bar4Visible()
    if E~=WoWImito or WoWImitoForever or not touch() then return end
    local editor=E.LayoutEditor
    if editor and editor.editing then return end
    local bar=MultiBarRight
    if not bar or not bar.GetName or bar:GetName()~="MultiBarRight" or not bar:IsVisible() then return end
    if externalLayout(bar,"MultiBarRight") or not bar.imitoGrip or not bar.imitoGrip:IsVisible() then return end
    if bar.numButtonsShowable and bar.numButtonsShowable~=12 then return end
    return bar
end
function N:Bar4Geometry()
    local bar=self:Bar4Visible()
    if not bar or not GetBuildInfo then return end
    local _,_,_,interface=GetBuildInfo()
    if interface~=30300 then return end
    local screenW,screenH=UIParent:GetWidth(),UIParent:GetHeight()
    local screenScale=UIParent:GetEffectiveScale()
    if not finite(screenW) or not finite(screenH) or screenW<=0 or screenH<=0 or
            not finite(screenScale) or screenScale<=0 then return end
    local tolerance=.5/512
    local points,visible={},0
    local width,height
    for i=1,12 do
        local button=getglobal("MultiBarRightButton"..i)
        if not button or button:GetParent()~=bar or not button.GetCenter then return end
        local cx,cy=button:GetCenter()
        local buttonScale=button:GetEffectiveScale()/screenScale
        local w,h=button:GetWidth()*buttonScale/screenW,button:GetHeight()*buttonScale/screenH
        local left,top=button:GetLeft(),button:GetTop()
        if not finite(cx) or not finite(cy) or not finite(left) or not finite(top) then return end
        cx,cy=cx*buttonScale/screenW,1-cy*buttonScale/screenH
        if not finite(cx) or not finite(cy) or not finite(w) or not finite(h) or
                cx<0 or cx>1 or cy<0 or cy>1 or w<=0 or h<=0 then return end
        local x1,y1=left*buttonScale/screenW,1-top*buttonScale/screenH
        if x1<0 or y1<0 or x1+w>1 or y1+h>1 or
                math.abs(cx-(x1+w/2))>tolerance or math.abs(cy-(y1+h/2))>tolerance then return end
        if i==1 then width,height=w,h
        elseif math.abs(width-w)>tolerance or math.abs(height-h)>tolerance then return end
        points[i]={cx,cy}
        if button:IsVisible() and button.IsMouseEnabled and button:IsMouseEnabled() and button.GetEffectiveAlpha then
            local alpha=button:GetEffectiveAlpha()
            if finite(alpha) and alpha>0 then visible=visible+2^(i-1) end
        end
    end
    if visible==0 then return end
    local x1,y1=points[1][1],points[1][2]
    local x12=points[12][1]
    local step=(x12-x1)/11
    if not finite(step) or step<=width*.5 or step>width*3 then return end
    for i=2,12 do
        local expected=x1+(i-1)*step
        if math.abs(points[i][1]-expected)>tolerance or math.abs(points[i][2]-y1)>tolerance then return end
    end
    return {x1=x1,y=y1,x12=x12,width=width,height=height,visible=visible}
end
-- Native options and position managers can both run in the same frame.
-- One deferred pass observes the final state, including when leaving a vehicle.
function N:ScheduleExtras()
    if not touch() or self.scheduled then return end
    self.scheduled=true
    events:SetScript("OnUpdate",function()
        events:SetScript("OnUpdate",nil)
        N.scheduled=false;N:LayoutExtras()
    end)
end
local function watchExtras()
    if not touch() or N.watching then return end
    N.watching=true
    for _,name in ipairs({"MultiActionBar_Update","UIParent_ManageFramePositions"}) do
        if type(getglobal(name))=="function" then
            if hooksecurefunc then hooksecurefunc(name,function() N:ScheduleExtras() end)
            elseif E.HookGlobal then E.HookGlobal(name,function() N:ScheduleExtras() end) end
        end
    end
    -- MoveAnything can clear the exemption while resetting an old position.
    -- Observe the direct Wrath delegate so its next mount/pet layout can recover.
    if type(UIParent_ManageFramePosition)=="function" and hooksecurefunc then
        hooksecurefunc("UIParent_ManageFramePosition",function(name)
            if name~="MultiBarRight" and name~="MultiBarLeft" then return end
            local bar=getglobal(name)
            if bar and bar.imitoPositionManagerOwned and not bar.ignoreFramePositionManager then
                N:ScheduleExtras()
            end
        end)
    end
    -- Forever's spellbook/bag cursor changes call SetShowGrid -> UpdateVisibility
    -- -> UpdateRightActionBarPositions directly, without UpdateGridLayout or
    -- ApplySystemAnchor. Observe the final native placement as well, otherwise
    -- the two enlarged bars remain stacked across the touch controls.
    if EditModeManagerFrame and type(EditModeManagerFrame.UpdateRightActionBarPositions)=="function"
            and hooksecurefunc then
        hooksecurefunc(EditModeManagerFrame,"UpdateRightActionBarPositions",function() N:ScheduleExtras() end)
    end
    local function auraLayoutChanged()
        if (MultiBarLeft and MultiBarLeft:IsShown()) or (MultiBarRight and MultiBarRight:IsShown()) or
                (MultiBar5 and MultiBar5:IsShown()) then N:ScheduleExtras() end
    end
    for _,name in ipairs({"BuffFrame","DebuffFrame","TemporaryEnchantFrame"}) do
        local frame=getglobal(name)
        if frame then
            for _,script in ipairs({"OnShow","OnHide","OnSizeChanged"}) do
                if frame.HookScript then frame:HookScript(script,auraLayoutChanged)
                elseif E.Hook then E:Hook(frame,script,auraLayoutChanged) end
            end
            if frame.AuraContainer and type(frame.UpdateAuraButtons)=="function" and hooksecurefunc then
                hooksecurefunc(frame,"UpdateAuraButtons",auraLayoutChanged)
            end
        end
    end
    for _,name in ipairs({"MultiBarRight","MultiBarLeft","MultiBar5"}) do
        local bar=getglobal(name)
        if bar then
            if bar.HookScript then bar:HookScript("OnShow",function() N:ScheduleExtras() end)
            elseif E.Hook then E:Hook(bar,"OnShow",function() N:ScheduleExtras() end) end
            if bar.UpdateGridLayout and hooksecurefunc then
                hooksecurefunc(bar,"UpdateGridLayout",function() N:ScheduleExtras() end)
                if bar.ApplySystemAnchor then hooksecurefunc(bar,"ApplySystemAnchor",function() N:ScheduleExtras() end) end
            end
        end
    end
    N:ScheduleExtras()
end
local function initializeTouchBars()
    if not touch() or E.db.touchBarDefaults or not GetActionBarToggles or not SetActionBarToggles then return end
    if MultiBar5 and C_GameRules and C_GameRules.IsMultiActionBarVisibilityForced and
            C_GameRules.IsMultiActionBarVisibilityForced() then return end
    local _,_,four,five,six,seven,eight=GetActionBarToggles()
    if MultiBar5 then
        local function enabled(value) return value==true or value==1 or value=="1" end
        SetActionBarToggles(true,true,enabled(four),enabled(five),enabled(six),enabled(seven),enabled(eight))
    else
        SHOW_MULTI_ACTIONBAR_1,SHOW_MULTI_ACTIONBAR_2=1,1
        SetActionBarToggles(1,1,four,five,ALWAYS_SHOW_MULTIBARS)
        if MultiActionBar_Update then MultiActionBar_Update() end
    end
    E.db.touchBarDefaults=true
end
local function quiet(frame, decorative)
    if not frame then return end
    if frame.EnableMouse then frame:EnableMouse(false) end
    if frame.EnableMouseWheel then frame:EnableMouseWheel(false) end
    if GameTooltip and GameTooltip.GetOwner and GameTooltip:GetOwner()==frame then GameTooltip:Hide() end
    if decorative then
        frame:SetAlpha(0)
        -- XP hover timers and stock range/flash animation serve only hidden art.
        -- Leave OnClick, OnEvent, state drivers and native parents unchanged.
        if frame.GetScript and frame:GetScript("OnUpdate") then frame:SetScript("OnUpdate",nil) end
    end
end
local function decorativeTree(frame)
    if not frame then return end
    quiet(frame,true)
    if frame.GetChildren then for _,child in ipairs({frame:GetChildren()}) do decorativeTree(child) end end
end
function N:Suppress()
    if busy() then self.pending=true;return end
    self.pending=false
    initializeTouchBars()
    watchExtras()
    -- Do not recurse through MainMenuBar: possession, vehicle and class controls
    -- can live there and must retain their original input and state handling.
    quiet(MainMenuBar,false)
    for _,name in ipairs({"MainMenuExpBar","ExhaustionTick","ReputationWatchBar",
            "MainMenuBarMaxLevelBar","MainMenuBarPerformanceBarFrame"}) do
        decorativeTree(getglobal(name))
    end
    if ExhaustionTick then ExhaustionTick.timer=nil end
    for _,prefix in ipairs({"ActionButton","BonusActionButton","VehicleMenuBarActionButton",
            "MultiBarBottomLeftButton","MultiBarBottomRightButton"}) do
        for i=1,prefix=="VehicleMenuBarActionButton" and 6 or 12 do quiet(getglobal(prefix..i),true) end
    end
    for _,name in ipairs({"MultiBarBottomLeft","MultiBarBottomRight",
            "BonusActionBarFrame","MainMenuBarArtFrame","ActionBarUpButton","ActionBarDownButton","KeyRingButton",
            "CharacterMicroButton","SpellbookMicroButton","TalentMicroButton","QuestLogMicroButton",
            "SocialsMicroButton","LFGMicroButton","MainMenuMicroButton","HelpMicroButton","AchievementMicroButton",
            "MainMenuBarBackpackButton","CharacterBag0Slot","CharacterBag1Slot","CharacterBag2Slot","CharacterBag3Slot"}) do
        quiet(getglobal(name),false)
    end
end
events:RegisterEvent("PLAYER_REGEN_ENABLED")
events:RegisterEvent("PLAYER_ENTERING_WORLD")
events:RegisterEvent("DISPLAY_SIZE_CHANGED")
events:RegisterEvent("UI_SCALE_CHANGED")
events:SetScript("OnEvent",function()
    if N.pending and not busy() then N:Suppress() end
    N:ScheduleExtras()
end)
