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
-- Shared layout editor for original 1.12, 2.4 and 3.3 clients. Coordinates are
-- normalized to the game viewport; no Android-model names or display pixels.
local E=WoWImito or ImitoLegacy
local L={frames={},defaults={},handles={},revision=0,nextPacket=1};E.LayoutEditor=L
local mod=math.fmod or math.mod
local P=ImitoTouchContract
local names=P.CONTROL_NAMES
local sizes=P.CONTROL_SCALES
local function scale(value)
    value=tonumber(value) or 1
    return math.max(.5,math.min(2,math.floor(value*4+.5)/4))
end
local points=P.CONTROL_POINTS
-- A receiver can first see any rendered packet after loading. Repeat a complete
-- header/Jump/tutorial-bounds handshake, with slots for movement, other controls
-- and diagnostics. No new wire format or guessed control position is needed.
local bridgePriority={0,11,-1,17,0,11,-1,18,-2,-2,-3}
local bodyControls={1,2,3,4,5,6,7,8,9,10,12,13,14,15,16,31,19,26,27,28,29,30}
local function busy() return (E.Busy and E:Busy()) or (InCombatLockdown and InCombatLockdown()) end
local function copy(src)
    local result={};if src and src.mirrored then result.mirrored=true end
    for id,p in pairs(src or {}) do
        if type(id)=="number" and id>=1 and id<=P.LAYOUT_CONTROL_COUNT and type(p)=="table" and
            type(p[1])=="number" and type(p[2])=="number" and p[1]>=0 and p[1]<=1 and p[2]>=0 and p[2]<=1 then
            result[id]={p[1],p[2],scale(p[3])}
        end
    end;return result
end
local function copyExtraBarPositions(src)
    if type(src)~="table" then return end
    local positions={}
    for id,pos in pairs(src) do
        if type(pos)=="table" and type(pos[1])=="number" and type(pos[2])=="number" then
            positions[id]={pos[1],pos[2]}
        end
    end
    return positions
end
local function layoutCopy(slot,pending)
    if pending[slot] then return pending[slot] end
    local shared=ImitoSharedLayoutCopy
    local saved
    if type(shared)=="table" then
        -- Slot 1 retains the original account-wide save format.
        if slot==1 then saved=shared else saved=shared[slot] end
    end
    if type(saved)=="table" and type(saved.controls)=="table" then return saved end
    if slot~=1 then return end
    saved=E.db.controlLayoutCopy
    if type(saved)=="table" and type(saved.controls)=="table" then return saved end
end
function L:Positions() return self.editing and self.draft or E.db and E.db.controlLayout or {} end
function L:HasSheath() return self.frames[P.ID_SHEATH]~=nil end
function L:HasMap() return self.frames[P.ID_MAP]~=nil end
function L:Scale(id)
    local p=self:Positions()[id];return scale(p and p[3])
end
function L:ScaleCode(id)
    local value=self:Scale(id)
    for i,s in ipairs(sizes) do if s==value then return i-1 end end
    return 0
end
function L:ResizeSelected(change,reset)
    if not self.editing or not self.selected or busy() then return end
    local id=self.selected;local p=self:Override(id) or self.defaults[id]
    if not p then return end
    self.draft[id]={p[1],p[2],reset and 1 or scale(self:Scale(id)+change)}
    self:Bump();self:Relayout()
end
function L:Override(id)
    local positions=self:Positions();local p=positions[id]
    if not p and positions.mirrored and self.defaults[id] then
        local d=self.defaults[id];return {1-d[1],d[2]}
    end
    return p
end
function L:ID(x,y)
    for id,p in ipairs(points) do if p[1] and math.abs(x-p[1])<.02 and math.abs(y-p[2])<.02 then return id end end
    if x==56 and y==354 then return 22 end
end
function L:Bump()
    self.revision=mod((self.revision>0 and self.revision or math.floor(GetTime()*10)),510)+1
    self.nextPacket=1;self.bridgeSlot=0
end
function L:Revision()
    if not next(self:Positions()) then return 0 end
    if self.revision==0 then self:Bump() end
    return self.revision
end
function L:NeedsHeader() return self.publishedRevision~=self:Revision() end
function L:HeaderPublished(revision) self.publishedRevision=revision end
function L:BridgePriority()
    if self:Revision()==0 then return end
    self.bridgeSlot=mod(self.bridgeSlot or 0,table.getn(bridgePriority))+1
    return bridgePriority[self.bridgeSlot]
end
function L:RememberDiagnostic(kind,values)
    if kind==P.EXT_DIAGNOSTIC_FIRST then self.fpsPacket=values
    elseif kind==P.EXT_DIAGNOSTIC_SECOND then self.errorPacket=values end
end
function L:TakeDiagnostic()
    local error=self.errorPacket and (self.lastDiagnostic~=P.EXT_DIAGNOSTIC_SECOND or not self.fpsPacket)
    local kind=error and P.EXT_DIAGNOSTIC_SECOND or self.fpsPacket and P.EXT_DIAGNOSTIC_FIRST
    if not kind then return end
    local values=error and self.errorPacket or self.fpsPacket
    if error then self.errorPacket=nil else self.fpsPacket=nil end
    self.lastDiagnostic=kind;return kind,values
end
function L:Coordinates(id,x,y,w,h)
    local p=self:Override(id);if not p then return x,y end
    local halfW=(w or 0)/UIParent:GetWidth()/2;local halfH=(h or 0)/UIParent:GetHeight()/2
    halfW,halfH=math.min(.49,halfW),math.min(.49,halfH)
    return math.max(halfW,math.min(1-halfW,p[1]))*UIParent:GetWidth(),
        math.max(halfH,math.min(1-halfH,p[2]))*UIParent:GetHeight()
end
function L:Place(frame,id)
    if not frame or not id then return end
    frame.imitoLayoutBaseScale=frame.imitoLayoutBaseScale or frame:GetScale()
    frame:SetScale(frame.imitoLayoutBaseScale)
    -- The original clients can resolve a freshly anchored frame on the next
    -- render. Register it now so the editor/tutorial can find it once visible.
    local name=frame:GetName()
    if name and not string.find(name,"MouseBlocker",1,true) then self.frames[id]=frame end
    local cx,cy=frame:GetCenter();if not cx or not cy then return end
    local ratio=frame:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local x,y=cx*ratio,UIParent:GetHeight()-cy*ratio
    local factor=self:Scale(id)
    local w,h=frame:GetWidth()*ratio*factor,frame:GetHeight()*ratio*factor
    self.defaults[id]={x/UIParent:GetWidth(),y/UIParent:GetHeight()}
    local p=self:Override(id)
    if p or factor~=1 then
        x,y=self:Coordinates(id,x,y,w,h)
        frame:SetScale(frame.imitoLayoutBaseScale*factor);ratio=ratio*factor
        frame:ClearAllPoints();frame:SetPoint("CENTER",UIParent,"TOPLEFT",x/ratio,-y/ratio)
    end
end
function L:Control(frame,x,y) self:Place(frame,self:ID(x,y)) end
function L:Popup(frame)
    local p,d=self:Override(14),self.defaults[14]
    if not p or not d or not frame then return end
    local cx,cy=frame:GetCenter();if not cx or not cy then return end
    local ratio=frame:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local w,h=frame:GetWidth()*ratio,frame:GetHeight()*ratio
    local x=cx*ratio+(p[1]-d[1])*UIParent:GetWidth()
    local y=cy*ratio-(p[2]-d[2])*UIParent:GetHeight()
    x=math.max(w/2,math.min(UIParent:GetWidth()-w/2,x))
    y=math.max(h/2,math.min(UIParent:GetHeight()-h/2,y))
    frame:ClearAllPoints();frame:SetPoint("CENTER",UIParent,"BOTTOMLEFT",x/ratio,y/ratio)
end
function L:Drawer(frame,toggle,gap)
    if not frame or not toggle then return end
    local ratio=frame:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local tr=toggle:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local cx,cy=toggle:GetCenter();if not cx or not cy then return end
    local width,height=frame:GetWidth()*ratio,frame:GetHeight()*ratio
    local x=cx*tr+toggle:GetWidth()*tr/2+(gap or 0)*ratio
    if x+width>UIParent:GetWidth() then x=cx*tr-toggle:GetWidth()*tr/2-(gap or 0)*ratio-width end
    local y=cy*tr-toggle:GetHeight()*tr/2
    x=math.max(0,math.min(UIParent:GetWidth()-width,x))
    y=math.max(0,math.min(UIParent:GetHeight()-height,y))
    frame:ClearAllPoints();frame:SetPoint("BOTTOMLEFT",UIParent,"BOTTOMLEFT",x/ratio,y/ratio)
end
-- Reserve room for the open drawer even before it is expanded in combat.
function L:ClassDrawer(frame,toggle,gap)
    self:Drawer(frame,toggle,gap)
    local tr=toggle:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local fr=frame:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local x,y=toggle:GetCenter()
    local fx,fy=frame:GetCenter()
    if not x or not y or not fx or not fy then return end
    x,y,fx,fy=x*tr,y*tr,fx*fr,fy*fr
    local left=math.min(x-toggle:GetWidth()*tr/2,fx-frame:GetWidth()*fr/2)
    local right=math.max(x+toggle:GetWidth()*tr/2,fx+frame:GetWidth()*fr/2)
    local bottom=math.min(y-toggle:GetHeight()*tr/2,fy-frame:GetHeight()*fr/2)-gap
    local top=math.max(y+toggle:GetHeight()*tr/2,fy+frame:GetHeight()*fr/2)
    local wx,wy,r=self:NativePosition(31)
    wy=UIParent:GetHeight()-wy
    if left>=wx+r+gap or right<=wx-r-gap or bottom>=wy+r+gap or top<=wy-r-gap then return end
    local up,down=wy+r+gap-bottom,wy-r-gap-top
    local shift=up
    if bottom+down>=0 and (top+up>UIParent:GetHeight() or -down<up) then shift=down end
    toggle:ClearAllPoints();toggle:SetPoint("CENTER",UIParent,"BOTTOMLEFT",x/tr,(y+shift)/tr)
    self:Drawer(frame,toggle,gap)
end
function L:NativePosition(id)
    local p=points[id];local sx,sy=UIParent:GetWidth()/P.WIDTH,UIParent:GetHeight()/P.HEIGHT
    local unit=math.min(sx,sy)*(id==17 and 1 or E:GetTouchScale())
    local edge=p[1]>P.WIDTH/2 and P.WIDTH or 0
    local x=edge*sx+(p[1]-edge)*unit
    local y=P.HEIGHT*sy+(p[2]-P.HEIGHT)*unit
    local radius=(id==17 and 102 or id==31 and 30 or 26)*unit*self:Scale(id)
    self.defaults[id]={x/UIParent:GetWidth(),y/UIParent:GetHeight()}
    x,y=self:Coordinates(id,x,y,2*radius,2*radius)
    return x,y,radius
end
-- The old 23 cells remain an independent packet. This optional tail carries
-- eight actual controls in the same rendered row and binds them to its header.
-- Send movement in every heartbeat so missed pages cannot hide it in the world.
local batchOrder={17,18,31,11,10,1,2,3,4,5,6,7,8,9,12,13,14,15,16,19,26,27,28,29,30}
local xorNibble={}
for a=0,15 do
    local row={};xorNibble[a]=row
    for b=0,15 do
        local x,y,v,p=a,b,0,1
        for i=1,4 do
            if mod(x,2)~=mod(y,2) then v=v+p end
            x,y,p=math.floor(x/2),math.floor(y/2),p*2
        end
        row[b]=v
    end
end
local function xor16(a,b)
    local v,p=0,1
    for i=1,4 do
        v=v+xorNibble[mod(a,16)][mod(b,16)]*p
        a,b,p=math.floor(a/16),math.floor(b/16),p*16
    end
    return v
end
local lowNibble,highNibble={},{}
local crcHigh,crcLow={},{}
for value=0,255 do
    local crc=value*256
    for i=1,8 do
        local high=crc>=32768;crc=mod(crc*2,65536)
        if high then crc=xor16(crc,4129) end
    end
    lowNibble[value]=mod(value,16)
    highNibble[value]=math.floor(value/16)
    crcHigh[value]=math.floor(crc/256)
    crcLow[value]=mod(crc,256)
end
-- Every input symbol is three bits. Advance CRC-CCITT one byte at a time
-- using the two bytes of the remainder, without arithmetic bit loops in play.
local function packetCRC(packet)
    local high,low=255,255
    for i=1,P.BATCH_CRC_START do
        local index=highNibble[high]*16+xorNibble[lowNibble[high]][packet[i]]
        local mask=crcHigh[index]
        high=xorNibble[highNibble[low]][highNibble[mask]]*16+xorNibble[lowNibble[low]][lowNibble[mask]]
        low=crcLow[index]
    end
    return high*256+low
end
local function put(c,offset,value,digits)
    for i=1,digits do c[offset+i]=mod(value,8);value=math.floor(value/8) end
end
local function round512(value)
    if type(value)~="number" or value~=value or value<0 or value>1 then return end
    return math.floor(value*512+.5)
end
local function bar4Eligibility(c)
    if c[3]~=P.MODE_TOUCH then return false end
    local flags=c[4]+8*c[5]+64*c[6]
    for _,flag in ipairs({P.UI,P.MENU,P.CHAT,P.TEXT_FOCUS,P.MAP}) do
        if mod(math.floor(flags/flag),2)==1 then return false end
    end
    if E.state and E.state.editMode or E.sizeDialog and E.sizeDialog.IsShown and E.sizeDialog:IsShown() then return false end
    if E.TouchTutorial and E.TouchTutorial.visible then return false end
    return c[10]==P.EXT_CONTROL or c[10]==P.EXT_TUTORIAL
end
local function bar4Sample(geometry)
    if not geometry then return end
    local x1,y,y12=round512(geometry.x1),round512(geometry.y),round512(geometry.x12)
    local w,h=geometry.width,geometry.height
    if not x1 or not y or not y12 or x1>511 or y>511 or y12>511 or
            type(w)~="number" or type(h)~="number" or
            w<=0 or h<=0 or w>.5 or h>.25 or type(geometry.visible)~="number" or
            geometry.visible<1 or geometry.visible>4095 then return end
    local wb,hb=math.floor(512*w),math.floor(512*h)
    -- Android leaves two bins of safety margin on each side of a button.
    if wb<=4 or wb>255 or hb<=4 or hb>127 then return end
    local packed=wb+hb*256+geometry.visible*32768
    return {a={x1,y,y12},packed=packed,
        key=table.concat({x1,y,y12,wb,hb,geometry.visible},":")}
end
local function appendBar4(self,c,reuse)
    local bars=E.NativeBars
    if not bars or not bars.Bar4Geometry or not bar4Eligibility(c) then return end
    local heartbeat=c[7]+8*c[8]
    local distinct=self.bar4LastHeartbeat~=heartbeat
    local visible=not bars.Bar4Visible or bars:Bar4Visible()
    if self.bar4SampleHeartbeat~=heartbeat then
        self.bar4Sample=visible and bar4Sample(bars:Bar4Geometry()) or nil
        self.bar4SampleHeartbeat=heartbeat
    end
    local sample=visible and self.bar4Sample or nil
    local signature=self.bar4Signature
    if signature and (not sample or sample.key~=signature) then
        self.bar4Signature=nil
        self.bar4Invalidations=2
    end
    if (self.bar4Invalidations and self.bar4Invalidations>0) or
            (not distinct and self.bar4LastPhase=="invalidate") then
        c[10]=P.EXT_TUTORIAL
        for i=11,22 do c[i]=0 end
        put(c,10,511,3)
        local checksum=P.EXTENSION_CHECKSUM
        for i=10,22 do checksum=xor16(checksum,c[i]) end
        c[23]=checksum
        if distinct then self.bar4Invalidations=self.bar4Invalidations-1 end
        self.bar4LastHeartbeat=heartbeat
        self.bar4LastPhase="invalidate"
        return true
    end
    if not sample then return end
    if not self.bar4Signature then
        if self.bar4EverPublished then
            self.bar4Revision=mod((self.bar4Revision or 0)+1,127)
        else self.bar4Revision=0 end
        self.bar4Signature=sample.key
        self.bar4EverPublished=true
        self.bar4LastPhase="A"
    elseif distinct then
        self.bar4LastPhase=self.bar4LastPhase=="A" and "B" or "A"
    elseif reuse then
        return false
    end
    local revision=self.bar4Revision or 0
    c[10]=P.EXT_TUTORIAL
    for i=11,22 do c[i]=0 end
    if self.bar4LastPhase=="B" then
        put(c,10,256+revision,3)
        put(c,13,sample.packed,9)
    else
        put(c,10,128+revision,3)
        for i=1,3 do put(c,10+i*3,sample.a[i],3) end
    end
    local checksum=P.EXTENSION_CHECKSUM
    for i=10,22 do checksum=xor16(checksum,c[i]) end
    c[23]=checksum
    self.bar4LastHeartbeat=heartbeat
    return true
end
function L:BatchControl(id)
    -- Retired Friends HUD slot: preserve the wire ID/count for older layouts,
    -- without a frame, editor handle or Android click target.
    if id==15 and not self.frames[id] then return id,0,0 end
    local x,y
    if id==17 or id==18 or id==31 then x,y=self:NativePosition(id)
    else
        local f=self.frames[id];if not f then return end
        local cx,cy=f:GetCenter()
        if issecretvalue and (issecretvalue(cx) or issecretvalue(cy)) then return end
        if not cx or not cy then return end
        local ratio=f:GetEffectiveScale()/UIParent:GetEffectiveScale()
        x,y=cx*ratio,UIParent:GetHeight()-cy*ratio
    end
    if not x or not y or UIParent:GetWidth()<=0 or UIParent:GetHeight()<=0 then return end
    return id+P.CONTROL_ID_RADIX*self:ScaleCode(id),
        math.floor(math.max(0,math.min(1,x/UIParent:GetWidth()))*P.VALUE_MAX+.5),
        math.floor(math.max(0,math.min(1,y/UIParent:GetHeight()))*P.VALUE_MAX+.5)
end
function L:AppendBatch(c,reuse)
    -- Batch v2 carries the real menu bounds in the existing rectangle extension.
    -- Grid size varies by client, language and viewport; Android must not guess it.
    local menu=E.UI and E.UI.menuPanel or E.menu
    local menuFlag=mod(math.floor((c[4]+8*c[5]+64*c[6])/P.MENU),2)==1
    local loot=c[3]==P.MODE_INVENTORY and LootFrame and LootFrame:IsVisible()
    if loot then
        c[9]=xor16(c[9],xor16(c[3],P.MODE_LOOT))
        c[3]=P.MODE_LOOT
    end
    if menuFlag or loot then
        local rect={0,0,0,0}
        local frame=loot and LootFrame or menu
        if frame and frame:IsVisible() then
            local left,top,width,height=frame:GetLeft(),frame:GetTop(),frame:GetWidth(),frame:GetHeight()
            local ratio=frame:GetEffectiveScale()
            local secret=issecretvalue and (issecretvalue(left) or issecretvalue(top) or
                issecretvalue(width) or issecretvalue(height) or issecretvalue(ratio))
            if not secret and left and top and width and height and ratio then
                ratio=ratio/UIParent:GetEffectiveScale()
                local w,h=UIParent:GetWidth(),UIParent:GetHeight()
                local x1,y1=math.max(0,left*ratio/w),math.max(0,1-top*ratio/h)
                local x2,y2=math.min(1,(left+width)*ratio/w),math.min(1,1-(top-height)*ratio/h)
                rect={x1,y1,math.max(0,x2-x1),math.max(0,y2-y1)}
            end
        end
        c[10]=P.EXT_BATTERY
        for i=1,4 do put(c,10+(i-1)*3,math.max(0,math.min(P.VALUE_MAX,math.floor(rect[i]*P.RECT_DENOMINATOR+.5))),3) end
        local checksum=P.EXTENSION_CHECKSUM
        for i=10,22 do checksum=xor16(checksum,c[i]) end
        c[23]=checksum
    elseif reuse and (reuse[3]==P.MODE_LOOT or mod(math.floor((reuse[4]+8*reuse[5]+64*reuse[6])/P.MENU),2)==1) and c[10]==P.EXT_BATTERY then
        -- A close can reuse the previous heartbeat: never reinterpret its menu
        -- rectangle as the ordinary battery rectangle after leaving the menu.
        for i=11,22 do c[i]=0 end
        c[23]=xor16(P.EXTENSION_CHECKSUM,P.EXT_BATTERY)
    end
    -- Optional geometry shares an ordinary full-batch extension opportunity.
    -- Standalone V11 control packets and special UI extensions stay unchanged.
    appendBar4(self,c,reuse)
    local expanded=E:IsSecondSpellRowEnabled()
    local baseCount=expanded and 25 or 20
    local sheath,map=self:HasSheath(),self:HasMap()
    local count=baseCount+(sheath and 1 or 0)+(map and 1 or 0)
    local revision=self:Revision()
    local touchScale=math.floor(E:GetTouchScale()*100+.5)
    local flags=P.HEADER_WALK+P.HEADER_XP+(expanded and P.HEADER_EXPANDED or 0)+(sheath and P.HEADER_SHEATH or 0)+(map and P.HEADER_MAP or 0)+
        (E.db and E.db.fourWayMovement and P.HEADER_FOUR_WAY or 0)+
        (E.TouchTutorial and E.TouchTutorial.visible and P.HEADER_TUTORIAL or 0)+
        (self.editing and P.PREVIEW_LAYOUT or E.sizeDialog and E.sizeDialog:IsShown() and P.PREVIEW_SIZE or P.PREVIEW_NONE)
    local bank=E.Actions and E.Actions:GetBank() or E.GetBank and E:GetBank() or 1
    local candidate=self.batchCandidate or {};self.batchCandidate=candidate
    local snapshot=self.batchSnapshot or {};self.batchSnapshot=snapshot
    local available=self.batchAvailable
    local refresh=not reuse or self.batchRevision~=revision or self.batchScale~=touchScale or self.batchCount~=count or available==nil
    if refresh then
        available=0
        for i=1,count do
            local control=i<=baseCount and batchOrder[i] or sheath and i==baseCount+1 and P.ID_SHEATH or P.ID_MAP
            local id,x,y=self:BatchControl(control)
            if id then
                local offset=available*3
                candidate[offset+1],candidate[offset+2],candidate[offset+3]=id,x,y
                available=available+1
            end
            if i==3 then self.batchMovementCount=available end
        end
    end
    -- Dropping a frame starts a new generation, revoking its old hitbox.
    -- Android enables each confirmed movement control independently and only
    -- enables the full layout after receiving every required control.
    local changed=self.batchAvailable~=available or self.batchRevision~=revision or
        self.batchScale~=touchScale or self.batchCount~=count
    if refresh and not changed then
        for i=1,available*3 do if snapshot[i]~=candidate[i] then changed=true;break end end
    end
    local movement=self.batchMovementCount or 0
    local pageSize=P.BATCH_CONTROLS-movement
    local rotating=available-movement
    if changed then
        self.batchGeneration=mod(self.batchGeneration or 0,511)+1
        self.batchRevision,self.batchScale,self.batchCount,self.batchAvailable=revision,touchScale,count,available
        for i=1,available*3 do snapshot[i]=candidate[i] end
        self.batchStart=1
    elseif not reuse then
        self.batchStart=(self.batchStart or 1)+pageSize
        if self.batchStart>rotating then self.batchStart=1 end
    end
    self.batchEpoch=self.batchEpoch or mod(math.floor(GetTime()*1000),16777216)
    for i=24,P.BATCH_STRIP_CELLS do c[i]=0 end
    c[24],c[25],c[26],c[27]=2,5,3,P.BATCH_VERSION
    put(c,27,self.batchEpoch,8)
    c[36],c[37]=c[7],c[8]
    put(c,37,revision,3);put(c,40,self.batchGeneration or 1,3)
    put(c,43,touchScale,3);put(c,46,flags,3);c[50]=bank
    local records=movement+math.min(pageSize,rotating-self.batchStart+1)
    put(c,50,records,2)
    local rect=E.TouchTutorial and E.TouchTutorial.visible and E.TouchTutorial:Rect()
    for i=1,4 do put(c,52+(i-1)*3,rect and math.max(0,math.min(P.VALUE_MAX,math.floor(rect[i]*P.RECT_DENOMINATOR+.5))) or 0,3) end
    -- An unused rectangle has zero height. Older readers still see no bounds.
    -- Keep an independent copy of the mode, flags and heartbeat in that space.
    if not rect then for i=1,9 do c[52+i]=c[i] end end
    for i=1,records do
        local index=i<=movement and i or self.batchStart+i-1
        local source=(index-1)*3
        for j=1,3 do put(c,P.BATCH_RECORD_START+(i-1)*P.BATCH_RECORD_CELLS+(j-1)*3,snapshot[source+j],3) end
    end
    put(c,P.BATCH_CRC_START,packetCRC(c),6);c[P.BATCH_STRIP_CELLS-1],c[P.BATCH_STRIP_CELLS]=6,1
    return c
end
function L:Packet(priorityID)
    local revision=self:Revision();if revision==0 then return end
    -- Android rejects coordinates for an unknown revision. A drag can end on
    -- either heartbeat parity: announce its header before consuming position 1.
    if self.publishedRevision~=revision then return end
    local id=priorityID
    if not id then
        local baseCount=E:IsSecondSpellRowEnabled() and 22 or 17
        local sheath=self:HasSheath()
        local count=baseCount+(sheath and 1 or 0)+(self:HasMap() and 1 or 0)
        local index=mod(self.nextPacket-1,count)+1;self.nextPacket=mod(index,count)+1
        id=index<=baseCount and bodyControls[index] or sheath and index==baseCount+1 and P.ID_SHEATH or P.ID_MAP
    end
    -- Upper bits of the existing 9-bit ID carry size: no extra heartbeat/readback.
    local packed,x,y=self:BatchControl(id)
    if packed then return {packed,revision,x,y} end
end
function L:Relayout()
    if E.PinnedChat then E.PinnedChat:Refresh() end
    if E==ImitoLegacy then E:Layout() else E:RequestLayout() end
    self:RefreshHandles()
end
function L:RefreshHandles()
    if not self.editing then return end
    self:RefreshOptions()
    for id=1,P.LAYOUT_CONTROL_COUNT do
        local f=self.frames[id];local h=self.handles[id]
        local x,y,w,height
        if id==17 or id==18 or id==31 then local r;x,y,r=self:NativePosition(id);w,height=2*r,2*r
        elseif f and f:IsVisible() then
            local cx,cy=f:GetCenter();local ratio=f:GetEffectiveScale()/UIParent:GetEffectiveScale()
            if cx and cy then x,y=cx*ratio,UIParent:GetHeight()-cy*ratio;w,height=f:GetWidth()*ratio,f:GetHeight()*ratio end
        end
        if x then
            if not h then
                h=CreateFrame("Button",nil,self.screen);self.handles[id]=h
                h:SetBackdrop({bgFile="Interface\\Buttons\\WHITE8X8",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",edgeSize=12})
                h:SetBackdropColor(.1,.55,.65,.25);h:SetBackdropBorderColor(.4,.95,1,1)
                h.label=h:CreateFontString(nil,"OVERLAY","GameFontNormalSmall")
                h.label:SetPoint("CENTER",h,"CENTER");E:Text(h.label,names[id])
                local slot=id
                h:SetScript("OnMouseDown",function(_,button)
                    if (button or arg1)~="LeftButton" or busy() then return end
                    local cx,cy=GetCursorPosition();local hx,hy=h:GetCenter()
                    L.selected=slot;L:RefreshOptions()
                    L.drag={id=slot,x=cx,y=cy,ox=hx,oy=hy}
                end)
                h:SetScript("OnMouseUp",function() if L.drag then L.drag=nil;L:Bump() end end)
            end
            h:ClearAllPoints();h:SetPoint("CENTER",UIParent,"TOPLEFT",x,-y)
            h:SetWidth(math.max(28,w));h:SetHeight(math.max(28,height));h:Show()
            if id==P.ID_SHEATH or id==P.ID_MAP then
                h.label:SetWidth(math.max(28,w)-4);h.label:SetHeight(0)
            end
        elseif h then h:Hide() end
    end
end
function L:Finish(save,saveCopy)
    if not self.editing then return end
    self.drag=nil
    if save then
        E.db.controlLayout=copy(self.draft)
        if saveCopy and self.draftCopies and next(self.draftCopies) then
            local shared=ImitoSharedLayoutCopy
            if type(shared)~="table" then shared={} end
            for slot,saved in pairs(self.draftCopies) do
                if slot==1 then
                    shared.controls=saved.controls
                    shared.extras=saved.extras
                else shared[slot]=saved end
            end
            ImitoSharedLayoutCopy=shared
        end
    end
    if not save and self.savedAppearance then
        E.db.touchScale=self.savedAppearance.touchScale
        E.db.secondSpellRow=self.savedAppearance.secondSpellRow
        E.db.extraBarPositions=self.savedAppearance.extraBarPositions
        E.db.fourWayMovement=self.savedAppearance.fourWayMovement
        E.db.chatPinned=self.savedAppearance.chatPinned
        if E.PinnedChat then E.PinnedChat:Refresh() end
        if self.toolbar.trackerDisplay then
            E.db.trackerDisplayOnly=self.savedAppearance.trackerDisplayOnly
            E.UI:UpdateTracker(true)
        end
    end
    self.savedAppearance=nil;self.draftCopies=nil
    self.editing=false;self.draft=nil;self.screen:Hide();self.toolbar:Hide()
    if E.NativeBars then E.NativeBars:ScheduleExtras() end
    -- Save keeps the geometry already published while dragging. Invalidating
    -- that same revision again hid the Android stick until it was retransmitted.
    -- Cancel does restore different coordinates and must start a new revision.
    if not save then self:Bump() end
    if not busy() then
        self:Relayout()
        if E.Actions then E.Actions:SetInterfaceOpen(E.Actions.interfaceOpen);E.Actions:Refresh()
        elseif E.Refresh then E:Refresh() end
    else E.layoutPending=true end
end
function L:Reset()
    if not self.editing or busy() then return end
    E.db.extraBarPositions=nil
    if E.NativeBars then E.NativeBars:ScheduleExtras() end
    self.draft={};self:Bump();self:Relayout()
end
function L:StoreLayoutCopy()
    if not self.editing or busy() then return end
    self.draftCopies[self.copySlot]={controls=copy(self.draft),extras=copyExtraBarPositions(E.db.extraBarPositions)}
    self:RefreshLayoutSlots()
    self.toolbar.copyStatus:Show()
end
function L:RestoreLayoutCopy()
    if not self.editing or busy() then return end
    local saved=layoutCopy(self.copySlot,self.draftCopies)
    if not saved then return end
    self.drag=nil
    self.draft=copy(saved.controls)
    E.db.extraBarPositions=copyExtraBarPositions(saved.extras)
    if E.NativeBars then E.NativeBars:ScheduleExtras() end
    self:Bump();self:Relayout()
end
function L:RefreshLayoutSlots()
    local bar=self.toolbar
    for slot,button in ipairs(bar.copySlots) do button:SetChecked(slot==self.copySlot) end
    if layoutCopy(self.copySlot,self.draftCopies) then bar.restoreCopy:Enable() else bar.restoreCopy:Disable() end
end
function L:Save()
    if not self.editing or busy() then return end
    self:Finish(true,true)
    -- SavedVariables are written by the client on reload/logout, not by
    -- assigning the Lua table. Persist before Android can terminate the game.
    if E.TouchTutorial and E.TouchTutorial.BeforeSaveReload then E.TouchTutorial:BeforeSaveReload() end
    ReloadUI()
end
function L:Mirror()
    if not self.editing or busy() then return end
    local nextLayout=copy(self.draft)
    for id,p in pairs(self.draft) do
        if type(id)=="number" then nextLayout[id]={1-p[1],p[2],p[3]} end
    end
    -- A pet/form panel may first appear after learning a spell or summoning.
    -- Keep the mirror intent so those later controls use the same layout.
    nextLayout.mirrored=not self.draft.mirrored or nil
    self.draft=nextLayout;self:Bump();self:Relayout()
end
function L:Open()
    if busy() then E:Message("Leave combat before moving controls.");return end
    if E.Controller and E.Controller.cpActive then E:Message("Use Touch UI to edit its layout.");return end
    if self.editing then return end
    if E.UI then E.UI:CloseMenu();E.UI:CloseChat() else E.menu:Hide();E:CloseChat() end
    if E.sizeDialog then E.sizeDialog:Hide() end
    if not self.screen then
        self.screen=CreateFrame("Frame","ImitoTouchLayoutEditor",UIParent)
        self.screen:SetAllPoints(UIParent);self.screen:SetFrameStrata("DIALOG");self.screen:EnableMouse(true)
        self.screen:SetScript("OnUpdate",function()
            if busy() then L:Finish(false);return end
            if not L.drag then return end
            local d=L.drag;local x,y=GetCursorPosition();local s=UIParent:GetEffectiveScale()
            L.draft[d.id]={math.max(0,math.min(1,(d.ox+(x-d.x)/s)/UIParent:GetWidth())),
                math.max(0,math.min(1,1-(d.oy+(y-d.y)/s)/UIParent:GetHeight())),L:Scale(d.id)}
            L:Relayout()
        end)
        self.screen:SetScript("OnHide",function() if L.editing then L:Finish(false) end end)
        table.insert(UISpecialFrames,"ImitoTouchLayoutEditor")
        local bar=CreateFrame("Frame",nil,UIParent);self.toolbar=bar
        bar:SetFrameStrata("FULLSCREEN_DIALOG");bar:SetWidth(530);bar:SetHeight(450)
        bar:SetPoint("TOP",UIParent,"TOP",0,-40);bar:EnableMouse(true)
        bar:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",edgeSize=16})
        bar:SetBackdropColor(.02,.025,.035,.98)
        local title=bar:CreateFontString(nil,"OVERLAY","GameFontNormal")
        title:SetPoint("TOP",bar,"TOP",0,-12);E:Text(title,"WoW Imito Touch UI")
        local hint=bar:CreateFontString(nil,"OVERLAY","GameFontHighlightSmall")
        hint:SetPoint("TOP",bar,"TOP",0,-34);E:Text(hint,"Drag to move. Tap a control to resize it.")
        bar.value=bar:CreateFontString(nil,"OVERLAY","GameFontHighlightLarge")
        bar.value:SetPoint("TOP",bar,"TOP",0,-72)
        local function sizeButton(text,x,step)
            local b=CreateFrame("Button",nil,bar,"UIPanelButtonTemplate")
            b:SetWidth(120);b:SetHeight(32);b:SetPoint("TOPLEFT",bar,"TOPLEFT",x,-64);E:Text(b,text)
            b:SetScript("OnClick",function() E:SetTouchScale(E:GetTouchScale()+step);L:RefreshOptions() end)
            return b
        end
        bar.guideSmaller=sizeButton("Smaller",32,-.05);bar.guideLarger=sizeButton("Larger",378,.05)
        local function checkButton(text,x,y,labelWidth)
            local b=CreateFrame("CheckButton",nil,bar,"UICheckButtonTemplate")
            b:SetWidth(32);b:SetHeight(32);b:SetPoint("TOPLEFT",bar,"TOPLEFT",x,-y)
            local label=b:CreateFontString(nil,"OVERLAY","GameFontHighlight")
            if labelWidth then label:SetWidth(labelWidth);label:SetJustifyH("LEFT") end
            label:SetPoint("LEFT",b,"RIGHT",4,0);E:Text(label,text)
            return b
        end
        local function option(text,x,callback,y,labelWidth)
            local b=checkButton(text,x,y or 110,labelWidth)
            b:SetScript("OnClick",function() if not busy() then callback() end;L:RefreshOptions() end)
            return b
        end
        bar.secondRow=option("Second spell row",42,function()
            if E:SetSecondSpellRow(not E:IsSecondSpellRowEnabled()) and E.TouchTutorial then E.TouchTutorial:Notify("rows") end
        end)
        bar.fourWay=option("4-way turn joystick",280,function()
            E.db.fourWayMovement=not E.db.fourWayMovement
            if E.UpdateBridge then E:UpdateBridge() else E:Publish() end
        end)
        bar.pin=option("Pin chat",42,function() if E.PinnedChat then E.PinnedChat:Toggle();L:Relayout() end end)
        bar.pin:ClearAllPoints();bar.pin:SetPoint("TOPLEFT",bar,"TOPLEFT",42,-151)
        if not WoWImitoForever then
            bar.trackerDisplay=option("Quest list: display only",42,function()
                E.db.trackerDisplayOnly=not E.db.trackerDisplayOnly
                E.UI:UpdateTracker(true);E.UI:Publish()
            end,187,190)
        end
        local tutorial=CreateFrame("Button",nil,bar,"UIPanelButtonTemplate")
        tutorial:SetWidth(180);tutorial:SetHeight(32);tutorial:SetPoint("TOP",bar,"TOP",110,-151)
        E:Text(tutorial,"Show tutorial")
        tutorial:SetScript("OnClick",function()
            if busy() or not E.TouchTutorial then return end
            L:Finish(true);E.TouchTutorial:Start()
        end)
        bar.resetTutorial=CreateFrame("Button",nil,bar,"UIPanelButtonTemplate")
        bar.resetTutorial:SetWidth(180);bar.resetTutorial:SetHeight(32)
        bar.resetTutorial:SetPoint("TOP",bar,"TOP",110,-187)
        E:Text(bar.resetTutorial,"Reset tutorial")
        bar.resetTutorial:SetScript("OnClick",function()
            if busy() or not E.TouchTutorial then return end
            L:Finish(true);E.TouchTutorial:Restart()
        end)
        bar.selected=bar:CreateFontString(nil,"OVERLAY","GameFontHighlight")
        bar.selected:SetPoint("TOP",bar,"TOP",0,-237)
        local function resizeButton(text,x,delta,reset)
            local b=CreateFrame("Button",nil,bar,"UIPanelButtonTemplate")
            b:SetWidth(140);b:SetHeight(32);b:SetPoint("TOPLEFT",bar,"TOPLEFT",x,-261);E:Text(b,text)
            b:SetScript("OnClick",function() L:ResizeSelected(delta,reset) end)
        end
        resizeButton("- 25%",32,-.25);resizeButton("Default size",195,0,true);resizeButton("+ 25%",358,.25)
        bar.copySlots={}
        for id,text in ipairs({"Layout slot 1","Layout slot 2","Layout slot 3"}) do
            local slot=id
            local b=checkButton(text,32+163*(slot-1),304,104)
            if b.SetHitRectInsets then b:SetHitRectInsets(0,-108,0,0) end
            b:SetScript("OnClick",function()
                if L.editing and not busy() then L.copySlot=slot end
                if L.editing then L:RefreshLayoutSlots() end
            end)
            bar.copySlots[slot]=b
        end
        local function button(text,x,y,width,callback)
            local b=CreateFrame("Button",nil,bar,"UIPanelButtonTemplate")
            b:SetWidth(width);b:SetHeight(32);b:SetPoint("TOPLEFT",bar,"TOPLEFT",x,-y);E:Text(b,text);b:SetScript("OnClick",callback)
            return b
        end
        bar.storeCopy=button("Store layout copy",32,342,220,function() L:StoreLayoutCopy() end)
        bar.restoreCopy=button("Restore layout copy",278,342,220,function() L:RestoreLayoutCopy() end)
        bar.copyStatus=bar:CreateFontString(nil,"OVERLAY","GameFontHighlightSmall")
        bar.copyStatus:SetWidth(466);bar.copyStatus:SetHeight(20)
        bar.copyStatus:SetPoint("TOP",bar,"TOP",0,-380)
        E:Text(bar.copyStatus,"Save to keep your layout copies.")
        bar.guideSave=button("Save & reload",12,408,120,function() L:Save() end)
        button("Cancel",140,408,120,function() L:Finish(false) end)
        button("Reset layout",268,408,120,function() L:Reset() end)
        button("Mirror",396,408,120,function() L:Mirror() end)
    end
    self.savedAppearance={touchScale=E.db.touchScale,secondSpellRow=E.db.secondSpellRow,fourWayMovement=E.db.fourWayMovement,chatPinned=E.db.chatPinned,
        trackerDisplayOnly=E.db.trackerDisplayOnly}
    self.savedAppearance.extraBarPositions=E.db.extraBarPositions
    if E.db.extraBarPositions then
        local positions={}
        for id,pos in pairs(E.db.extraBarPositions) do positions[id]=pos end
        E.db.extraBarPositions=positions
    end
    self.draft=copy(E.db.controlLayout);self.editing=true
    self.copySlot=1;self.draftCopies={}
    local bar=self.toolbar
    bar.copyStatus:Hide()
    self:RefreshLayoutSlots()
    bar:SetScale(math.min(1,UIParent:GetWidth()/560,(UIParent:GetHeight()-50)/bar:GetHeight()))
    self.screen:Show();self.toolbar:Show();self:Relayout()
    if E.NativeBars then E.NativeBars:ScheduleExtras() end
end
function L:RefreshOptions()
    local bar=self.toolbar
    if not bar or not bar.value then return end
    E:Text(bar.value,"UI size: "..math.floor(E:GetTouchScale()*100+.5).."%")
    bar.secondRow:SetChecked(E:IsSecondSpellRowEnabled())
    bar.fourWay:SetChecked(E.db.fourWayMovement==true)
    if bar.pin then bar.pin:SetChecked(E.db.chatPinned==true) end
    if bar.trackerDisplay then bar.trackerDisplay:SetChecked(E.db.trackerDisplayOnly==true) end
    if bar.selected then
        if self.selected then
            local name=E.Locale and E.Locale:Translate(names[self.selected]) or names[self.selected]
            E:FormatText(bar.selected,"%s: |cffffd56a%s|r",name,math.floor(self:Scale(self.selected)*100+.5).."%")
        else E:Text(bar.selected,"Tap a control to change its size") end
    end
end
function L:AfterLayout()
    if E.NativeBars then E.NativeBars:ScheduleExtras() end
    local key=UIParent:GetWidth()..":"..UIParent:GetHeight()..":"..E:GetTouchScale()..":"..tostring(E:IsSecondSpellRowEnabled())
    if self.lastSize and self.lastSize~=key then self:Bump() end
    self.lastSize=key
    self:NativePosition(17);self:NativePosition(18)
    -- Wrath applies RequestLayout on the next update. Refreshing before that
    -- leaves drag handles at the old positions after Smaller/Larger or Mirror.
    if self.editing then self:RefreshHandles() end
end
