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
-- Bubble, highlight and connector placement. No saved-progress writes.
local E=WoWImito or ImitoLegacy
local T=E.TouchTutorial
local H=T.helpers
local shown,busy,world,touch,publish,bank,menu,bags,chat,bounds=H.shown,H.busy,H.world,H.touch,H.publish,H.bank,H.menu,H.bags,H.chat,H.bounds
local steps=T.steps
local function nineSlice(f,name,width,height)
    f.guideSlices=f.guideSlices or {}
    local u,v={0,.125,.875,1},{0,.25,.75,1}
    local corner=math.min(20,width/2,height/2)
    local xs,ys={0,corner,width-corner,width},{0,corner,height-corner,height}
    for row=1,3 do for col=1,3 do
        local id=(row-1)*3+col;local t=f.guideSlices[id]
        if not t then t=f:CreateTexture(nil,"BACKGROUND");f.guideSlices[id]=t;t:SetTexture(E.ART..name..".tga") end
        local sw,sh=xs[col+1]-xs[col],ys[row+1]-ys[row]
        -- A zero-sized texture uses its source dimensions in original clients.
        -- Small buttons have no middle strip: hide it instead of drawing a
        -- full-height border below the highlighted control.
        if sw<=0 or sh<=0 then t:Hide()
        else
            t:ClearAllPoints();t:SetPoint("TOPLEFT",f,"TOPLEFT",xs[col],-ys[row])
            t:SetWidth(sw);t:SetHeight(sh);t:SetTexCoord(u[col],u[col+1],v[row],v[row+1]);t:Show()
        end
    end end
end
function T:Create()
    if self.frame then return end
    local f=CreateFrame("Frame","ImitoTouchTutorial",nil);self.frame=f
    -- Original clients clamp/reorder levels around 128. A level-140 parent
    -- ended above its own level-128 buttons on Rebuffed: visible text, no footer.
    f:SetFrameStrata("FULLSCREEN_DIALOG");f:SetFrameLevel(40);f:EnableMouse(true)
    f:SetWidth(430);f:SetHeight(264)
    -- Keep text readable even if a client cannot load a custom texture.
    f.fill=f:CreateTexture(nil,"BACKGROUND");f.fill:SetTexture("Interface\\Buttons\\WHITE8X8")
    f.fill:SetVertexColor(15/255,21/255,30/255,1);f.fill:SetPoint("TOPLEFT",f,"TOPLEFT",12,-12);f.fill:SetWidth(406)
    f.title=f:CreateFontString(nil,"OVERLAY","GameFontNormalLarge");f.title:SetPoint("TOPLEFT",f,"TOPLEFT",20,-18);f.title:SetWidth(365);f.title:SetJustifyH("LEFT")
    f.text=f:CreateFontString(nil,"OVERLAY","GameFontHighlight");f.text:SetFont("Fonts\\FRIZQT__.TTF",16,"")
    f.text:SetPoint("TOPLEFT",f,"TOPLEFT",20,-52);f.text:SetWidth(390);f.text:SetJustifyH("LEFT");f.text:SetJustifyV("TOP")
    f.status=f:CreateFontString(nil,"OVERLAY","GameFontNormalSmall");f.status:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",20,86);f.status:SetWidth(390);f.status:SetJustifyH("LEFT")
    local function button(label,x,w,callback)
        local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate");b:SetFrameLevel(42);b:SetWidth(w);b:SetHeight(34);b:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",x,14);E:Text(b,label);b:SetScript("OnClick",callback);return b
    end
    f.back=button("Back",16,82,function() T:Advance(-1) end)
    f.skip=button("Skip",104,82,function() T:Advance(1,true) end)
    f.next=button("Next",192,112,function() if T.prompt then T:Start() else T:Advance(1) end end)
    f.later=button("Later",310,104,function() T:Stop() end)
    f:SetScript("OnHide",function()
        -- Vanilla's fullscreen map hides UIParent, firing child OnHide too.
        -- Resume with that parent instead of losing the player's tutorial.
        if T.visible and not f:IsShown() then T:Stop() end
    end)
    -- CloseWindows() also runs when the player opens the map, spellbook and
    -- other destinations. Do not register this walkthrough as a normal window:
    -- teaching those clicks must not dismiss it. Stop/Later remain explicit.
    self.highlight=CreateFrame("Frame",nil,nil);self.highlight:SetFrameStrata("FULLSCREEN_DIALOG");self.highlight:SetFrameLevel(39)
    self.highlight:EnableMouse(false)
    self.highlight.fill=self.highlight:CreateTexture(nil,"BACKGROUND")
    self.highlight.fill:SetTexture("Interface\\Buttons\\WHITE8X8")
    self.highlight.fill:SetVertexColor(1,.78,.24,.2)
    self.highlight.fill:SetPoint("CENTER",self.highlight,"CENTER");self.highlight.fill:Hide()
    self.highlight.ring=self.highlight:CreateTexture(nil,"ARTWORK");self.highlight.ring:SetTexture(E.ART.."GuideRing.tga");self.highlight.ring:SetAllPoints(self.highlight)
    self.highlight.pill=self.highlight:CreateTexture(nil,"ARTWORK");self.highlight.pill:SetTexture(E.ART.."GuidePill.tga");self.highlight.pill:SetAllPoints(self.highlight)
    self.tail=CreateFrame("Frame",nil,nil);self.tail:SetFrameStrata("FULLSCREEN_DIALOG");self.tail:SetFrameLevel(41);self.tail:EnableMouse(false)
    self.tail.texture=self.tail:CreateTexture(nil,"ARTWORK");self.tail.texture:SetTexture(E.ART.."GuideTail.tga");self.tail.texture:SetAllPoints(self.tail)
    self.tail.lines={}
    for i=1,3 do
        local line=self.tail:CreateTexture(nil,"BACKGROUND");line:SetTexture("Interface\\Buttons\\WHITE8X8")
        line:SetVertexColor(1,.84,.37,1);self.tail.lines[i]=line
    end
    f:Hide();self.highlight:Hide();self.tail:Hide()
end
local function overlap(a,b)
    if not b then return 0 end
    return math.max(0,math.min(a[1]+a[3],b[1]+b[3])-math.max(a[1],b[1]))*math.max(0,math.min(a[2]+a[4],b[2]+b[4])-math.max(a[2],b[2]))
end
function T:Position()
    self:SyncMenuHover()
    local f=self.frame;local w,h=UIParent:GetWidth(),UIParent:GetHeight()
    -- The map's independent pan/zoom toolbar lives in TOOLTIP strata. Keep
    -- the guide above it, with room below the legacy frame-level limit of 128.
    local mapLayer=not not shown(WorldMapFrame)
    if self.mapLayer~=mapLayer then
        self.mapLayer=mapLayer
        local strata=mapLayer and "TOOLTIP" or "FULLSCREEN_DIALOG"
        local level=mapLayer and 110 or 40
        f:SetFrameStrata(strata);f:SetFrameLevel(level)
        self.highlight:SetFrameStrata(strata);self.highlight:SetFrameLevel(level-1)
        self.tail:SetFrameStrata(strata);self.tail:SetFrameLevel(level+1)
        for _,button in ipairs({f.back,f.skip,f.next,f.later}) do
            button:SetFrameStrata(strata);button:SetFrameLevel(level+2)
        end
        self.positionKey=nil
    end
    local scale=math.min(1,w/1000,h/600)
    local parentScale=UIParent:GetEffectiveScale()
    f:SetScale(scale*parentScale)
    local titleHeight=f.title.GetStringHeight and f.title:GetStringHeight() or 22
    local titleExtra=math.max(0,math.ceil(titleHeight)-22)
    f.text:ClearAllPoints();f.text:SetPoint("TOPLEFT",f,"TOPLEFT",20,-52-titleExtra)
    local textHeight=f.text.GetStringHeight and f.text:GetStringHeight() or f.text:GetHeight()
    local height=math.max(172,math.ceil(textHeight)+118+titleExtra)
    -- A replacement text renderer may measure differently. Footer must always
    -- fit; do not assume one font height or a fixed desktop UI scale.
    scale=math.min(scale,(h-24)/height);f:SetScale(scale*parentScale)
    self.highlight:SetScale(parentScale);self.tail:SetScale(parentScale)
    if f.guideHeight~=height then f.guideHeight=height;f:SetHeight(height);f.fill:SetHeight(height-24);nineSlice(f,"GuidePanel",430,height) end
    f.status:ClearAllPoints();f.status:SetPoint("BOTTOMLEFT",f,"BOTTOMLEFT",20,54)
    self.anchorRound=false
    local bw,bh=430*scale,height*scale;local target=not self.prompt and self:Target(steps[self.index])
    local candidates={};local native={}
    if E.LayoutEditor then for _,id in ipairs({17,18,31}) do
        local nx,ny,nr=E.LayoutEditor:NativePosition(id)
        if nx and ny and nr then table.insert(native,{nx-nr,ny-nr,nr*2,nr*2}) end
    end end
    local function candidate(x,y,side)
        table.insert(candidates,{math.max(10,math.min(w-bw-10,x)),math.max(10,math.min(h-bh-10,y)),side})
    end
    if target then
        local cx,cy=target[1]+target[3]/2,target[2]+target[4]/2
        candidate(cx-bw/2,target[2]-bh-24*scale,"down")
        candidate(cx-bw/2,target[2]+target[4]+24*scale,"up")
        candidate(target[1]-bw-24*scale,cy-bh/2,"right")
        candidate(target[1]+target[3]+24*scale,cy-bh/2,"left")
        -- A moved joystick can sit beside the target. Try both aligned edges
        -- before accepting a bubble over a native Android control.
        candidate(target[1]+target[3]-bw,target[2]-bh-24*scale,"down")
        candidate(target[1],target[2]-bh-24*scale,"down")
        candidate(target[1]+target[3]-bw,target[2]+target[4]+24*scale,"up")
        candidate(target[1],target[2]+target[4]+24*scale,"up")
        candidate(target[1]-bw-24*scale,target[2],"right")
        candidate(target[1]+target[3]+24*scale,target[2],"left")
        candidate(target[1]-bw-24*scale,target[2]+target[4]-bh,"right")
        candidate(target[1]+target[3]+24*scale,target[2]+target[4]-bh,"left")
        for _,r in ipairs(native) do
            if r[2]<target[2] then candidate(cx-bw/2,r[2]-bh-24*scale,"down") end
            if r[2]+r[4]>target[2]+target[4] then candidate(cx-bw/2,r[2]+r[4]+24*scale,"up") end
            candidate(r[1]+r[3]+24*scale,cy-bh/2,"left")
            candidate(r[1]-bw-24*scale,cy-bh/2,"right")
        end
    else candidate((w-bw)/2,30,"down") end
    candidate(10,10,"down");candidate(w-bw-10,10,"down")
    candidate(10,h-bh-10,"up");candidate(w-bw-10,h-bh-10,"up")
    local panels={}
    for _,name in ipairs({"PlayerSpellsFrame","AscensionSpellbookFrame","MacroFrame","MacroPopupFrame","GameMenuFrame","FriendsFrame","SocialUIFrame","WorldMapFrame","Bagnon","BagnonFrameinventory","ContainerFrame1","ContainerFrame2","ContainerFrame3","ContainerFrame4","ContainerFrame5","ContainerFrameCombinedBags","WoWImitoEditor","ImitoLegacyActionEditor","WoWImitoItemMenu","ImitoLegacyItemSlots","ImitoItemDetails"}) do
        local r=bounds(getglobal(name));if r then table.insert(panels,r) end
    end
    local mr=bounds(menu());if mr then table.insert(panels,mr) end
    local lr=E.LayoutEditor and bounds(E.LayoutEditor.toolbar);if lr then table.insert(panels,lr) end
    local required={}
    if mapLayer then
        local m=E.Map or E
        local toolbar=bounds(m.toolbar or E.mapToolbar)
        if toolbar then table.insert(required,toolbar) end
    end
    -- Keep the opened class/pet actions and XP details visible while teaching
    -- them. Protecting only their small toggle put the bubble over the drawer.
    local step=steps[self.index]
    if not self.prompt and step and step.anchor=="class" and E.ClassBars then
        for _,drawer in pairs({forms=E.ClassBars.formDrawer,pets=E.ClassBars.petDrawer}) do
            local r=bounds(drawer);if r then table.insert(required,r) end
        end
    elseif not self.prompt and step and step.practice=="xp" then
        local r=bounds(GameTooltip);if r then table.insert(required,r) end
    end
    if self.phase=="explain" and E.LayoutEditor then
        for _,id in ipairs(steps[self.index].keepClear or {}) do
            local r=bounds(E.LayoutEditor.frames[id]);if r then table.insert(required,r) end
        end
    end
    local controls={}
    if E.LayoutEditor then for _,control in pairs(E.LayoutEditor.frames) do
        local r=bounds(control);if r then table.insert(controls,r) end
    end end
    local best,score
    for _,p in ipairs(candidates) do
        local rect={p[1],p[2],bw,bh}
        -- Never trade away the clickable target to cover less decoration.
        local n=overlap(rect,target)>0 and w*h*100 or 0
        for _,r in ipairs(required) do if overlap(rect,r)>0 then n=n+w*h*100 end end
        if target then
            local dx=math.max(0,target[1]-(p[1]+bw),p[1]-(target[1]+target[3]))
            local dy=math.max(0,target[2]-(p[2]+bh),p[2]-(target[2]+target[4]))
            n=n+(dx*dx+dy*dy)*8
        end
        for _,r in ipairs(panels) do n=n+overlap(rect,r)*.5 end
        local nativeArea=0
        for _,r in ipairs(native) do nativeArea=nativeArea+overlap(rect,r) end
        if nativeArea>0 then n=n+w*h*50+nativeArea*20 end
        for _,r in ipairs(controls) do n=n+overlap(rect,r)*.15 end
        if not score or n<score then best,score=p,n end
    end
    local x,y=best[1],best[2]
    if self.prompt then x,y=(w-bw)/2,(h-bh)/2 end
    local key=x..":"..y..":"..w..":"..h..":"..height..":"..(self.phase or "")..":"..(target and table.concat(target,":") or "")
    if key==self.positionKey then return end
    self.positionKey=key
    f:ClearAllPoints();f:SetPoint("TOPLEFT",UIParent,"TOPLEFT",x/scale,-y/scale)
    self.rect={x/w,y/h,bw/w,bh/h}
    if not target then self.highlight:Hide();self.tail:Hide();return end
    local id=self.focusID or self.targetID or steps[self.index].id
    local round=self.focusRound~=false and (self.anchorRound or not self.targetRect and id and (id<=11 or id==17 or id==18 or id>=20))
    self.highlight.pill:Hide()
    local hw,hh=round and (target[3]+8)*256/218 or target[3]+14,round and (target[4]+8)*256/218 or target[4]+14
    self.highlight:ClearAllPoints();self.highlight:SetPoint("CENTER",UIParent,"TOPLEFT",target[1]+target[3]/2,-target[2]-target[4]/2)
    self.highlight:SetWidth(hw);self.highlight:SetHeight(hh)
    if self.phase=="menu-entry" then
        self.highlight.fill:SetWidth(math.max(1,target[3]-4));self.highlight.fill:SetHeight(math.max(1,target[4]-4));self.highlight.fill:Show()
    else self.highlight.fill:Hide() end
    if round then
        for _,t in ipairs(self.highlight.guideSlices or {}) do t:Hide() end
        self.highlight.ring:Show()
    elseif id==12 and not self.targetRect then
        self.highlight.ring:Hide()
        for _,t in ipairs(self.highlight.guideSlices or {}) do t:Hide() end
        self.highlight.pill:Show()
    else self.highlight.ring:Hide();nineSlice(self.highlight,"GuideOutline",hw,hh) end
    self.highlight:Show()
    local cx,cy=target[1]+target[3]/2,target[2]+target[4]/2
    local side=best[3];local tip=24*scale;local width=26*scale
    if y+bh<=target[2] then side="down" elseif y>=target[2]+target[4] then side="up"
    elseif x+bw<=target[1] then side="right" elseif x>=target[1]+target[3] then side="left"
    else self.tail:Hide();return end
    local ax,ay,sx,sy,ex,ey,tw,th
    if side=="down" or side=="up" then
        ax=math.max(x+24*scale,math.min(x+bw-24*scale,cx))-width/2
        tw,th=width,tip
        if side=="down" then
            ay=y+bh-6*scale;sx,sy=ax+width/2,ay+tip-2*scale;ex,ey=cx,target[2]
            self.tail.texture:SetTexCoord(0,1,0,1)
        else
            ay=y+6*scale-tip;sx,sy=ax+width/2,ay+2*scale;ex,ey=cx,target[2]+target[4]
            self.tail.texture:SetTexCoord(0,1,1,0)
        end
    else
        ay=math.max(y+24*scale,math.min(y+bh-24*scale,cy))-width/2
        tw,th=tip,width
        if side=="right" then
            ax=x+bw-6*scale;sx,sy=ax+tip-2*scale,ay+width/2;ex,ey=target[1],cy
            self.tail.texture:SetTexCoord(0,0,1,0,0,1,1,1)
        else
            ax=x+6*scale-tip;sx,sy=ax+2*scale,ay+width/2;ex,ey=target[1]+target[3],cy
            self.tail.texture:SetTexCoord(0,1,1,1,0,0,1,0)
        end
    end
    self.tail:ClearAllPoints();self.tail:SetPoint("TOPLEFT",UIParent,"TOPLEFT",ax,-ay)
    self.tail:SetWidth(tw);self.tail:SetHeight(th)
    self.tail.texture:ClearAllPoints();self.tail.texture:SetAllPoints(self.tail)
    -- Reuse three axis-aligned segments. All three original clients support
    -- WHITE8X8 without rotated UV behaviour varying between graphics drivers.
    local segments
    if side=="up" or side=="down" then
        local mid=(sy+ey)/2;segments={{sx,sy,sx,mid},{sx,mid,ex,mid},{ex,mid,ex,ey}}
    else
        local mid=(sx+ex)/2;segments={{sx,sy,mid,sy},{mid,sy,mid,ey},{mid,ey,ex,ey}}
    end
    local thick=2.5*scale
    for i,p in ipairs(segments) do
        local line=self.tail.lines[i];local left,top=math.min(p[1],p[3]),math.min(p[2],p[4])
        line:ClearAllPoints();line:SetPoint("TOPLEFT",self.tail,"TOPLEFT",left-ax-thick/2,ay-top+thick/2)
        line:SetWidth(math.abs(p[3]-p[1])+thick);line:SetHeight(math.abs(p[4]-p[2])+thick);line:Show()
    end
    self.connector={sx,sy,ex,ey}
    self.tail:Show()
end
function T:Rect() if self.visible then return self.rect end end
