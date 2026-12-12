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
local PetActionBarFrame = PetActionBar
local StanceBarFrame = StanceBar
local GetShapeshiftFormInfo = WoWImitoForever.GetShapeshiftFormInfo
local GetPetActionInfo = WoWImitoForever.GetPetActionInfo
-- Compact class controls shared by Wrath, TBC and Vanilla.
-- Secure clients delegate actions to the native buttons. No per-frame polling.
local E = WoWImito or ImitoLegacy
local B = {}; E.ClassBars = B
local mod = math.fmod or math.mod

local legacy = E == ImitoLegacy
local vanilla = legacy and type(E.Cursor) == "function"
local function busy()
    return (E.Busy and E:Busy()) or (InCombatLockdown and InCombatLockdown())
end
local function touch() return E.touchUI or legacy end
local function circle(parent,name,template)
    local b
    if legacy then b=E:Circle(name,template);b:SetParent(parent)
    else b=E:CreateCircle(parent,name,26,template) end
    b:SetFrameStrata("LOW");b:SetFrameLevel(25)
    return b
end
local function sizeCircle(b,size)
    b:SetWidth(size);b:SetHeight(size)
    if b.LayoutCircle then b:LayoutCircle(size,size) else b:LayoutIcon() end
end
local function hasPet()
    local value=PetHasActionBar and PetHasActionBar()
    return value and value~=0
end
local function show(frame,value)
    if value then if not frame:IsShown() then frame:Show() end
    elseif frame:IsShown() then frame:Hide() end
end
local function truth(value) return value and value~=0 end
local function selection(b,active)
    active=not not truth(active)
    if not b.selected then
        b.selected=b:CreateTexture(nil,"OVERLAY")
        b.selected:SetTexture("Interface\\Buttons\\UI-CheckBox-Check")
        b.selected:SetPoint("TOPRIGHT",b,"TOPRIGHT",1,1)
        b.selected:SetWidth(18);b.selected:SetHeight(18)
    end
    if b.selectedState==active then return end
    b.selectedState=active
    b.ring:SetVertexColor(active and 1 or .72,active and .94 or .66,active and .45 or .52)
    show(b.selected,active)
end
local function cooldown(b)
    b.cooldown=CreateFrame(vanilla and "Model" or "Cooldown",nil,b,"CooldownFrameTemplate")
    b.cooldown:SetPoint("CENTER",b,"CENTER");b.cooldown:EnableMouse(false)
end
local function updateCooldown(b,start,duration,enabled)
    start,duration,enabled=start or 0,duration or 0,enabled or 0
    if b.cdStart==start and b.cdDuration==duration and b.cdEnabled==enabled then return end
    b.cdStart,b.cdDuration,b.cdEnabled=start,duration,enabled
    CooldownFrame_SetTimer(b.cooldown,start,duration,enabled)
end
local function status(toggle,text)
    if toggle.lastStatus==text then return end
    toggle.lastStatus=text;toggle.status:SetText(text)
    if E.Locale then E.Locale:Font(toggle.status) end
end
-- Translate only these owned command labels, never pet spell or form names.
local petCommands={PET_ACTION_ATTACK="Attack",PET_ACTION_FOLLOW="Follow",PET_ACTION_WAIT="Stay",
    PET_MODE_AGGRESSIVE="Aggressive",PET_MODE_DEFENSIVE="Defensive",PET_MODE_PASSIVE="Passive"}
local function petLabel(name)
    local command=petCommands[name]
    if command and E.Label then return E:Label(command) end
    return getglobal(name or "") or name
end

function B:CreateDrawer(kind,icon,label,condition)
    local gate=CreateFrame("Frame","Imito"..kind.."Gate",UIParent,
        not vanilla and (legacy and "SecureStateHeaderTemplate" or "SecureHandlerStateTemplate") or nil)
    gate:SetWidth(1);gate:SetHeight(1)
    local header=CreateFrame("Frame","Imito"..kind.."Header",gate,
        not vanilla and legacy and "SecureStateHeaderTemplate" or nil)
    header:SetWidth(1);header:SetHeight(1);header:SetAllPoints(gate)
    local drawer=CreateFrame("Frame","Imito"..kind.."Drawer",header)
    drawer:SetFrameStrata("LOW");drawer:SetFrameLevel(24)
    local template=not vanilla and (legacy and "SecureActionButtonTemplate" or "SecureHandlerClickTemplate") or nil
    local toggle=circle(header,"Imito"..kind.."Toggle",template)
    toggle:SetIcon(icon);toggle:RegisterForClicks("LeftButtonUp")
    toggle.hint=toggle:CreateFontString(nil,"OVERLAY","GameFontNormalSmall")
    toggle.hint:SetPoint("TOP",toggle,"BOTTOM",0,-2);E:Text(toggle.hint,label)
    toggle.status=toggle:CreateFontString(nil,"OVERLAY","GameFontNormalSmall")
    toggle.status:SetPoint("TOPLEFT",toggle.hint,"BOTTOMLEFT",0,-2)
    toggle.status:SetTextColor(1,.9,.5)
    if vanilla then
        toggle:SetScript("OnClick",function() show(drawer,not drawer:IsShown()) end);drawer:Hide()
    elseif legacy then
        header:SetAttribute("showstates","1");gate:SetAttribute("addchild",header)
        header:SetAttribute("state","1")
        drawer:SetAttribute("showstates","2");header:SetAttribute("addchild",drawer)
        toggle:SetAttribute("newstate","1:2;2:1");header:SetAttribute("addchild",toggle)
        if condition then E:RegisterBinaryState(gate,condition.." 1; 0")
        else gate:SetAttribute("state","1") end
    else
        drawer:Hide();toggle:SetFrameRef("drawer",drawer)
        toggle:SetAttribute("_onclick",[[local f=self:GetFrameRef("drawer");if f:IsShown() then f:Hide() else f:Show() end]])
        if condition then RegisterStateDriver(gate,"visibility",condition.." show; hide") end
    end
    return gate,header,drawer,toggle
end

-- Only the drawer presentation is new. On secure clients every pet action
-- delegates to the original button, including stop-attack and right-click
-- autocast. Native keyboard bindings, cooldown events and pet rules survive.
function B:CreatePet()
    if self.petGate or not PetActionButton1 then return end
    local gate,header,drawer,toggle=self:CreateDrawer("Pet","Interface\\Icons\\Ability_Hunter_BeastCall","Pet","[pet]")
    self.petGate,self.petHeader,self.petDrawer,self.petToggle=gate,header,drawer,toggle
    self.petButtons={}
    for i=1,10 do
        local slot=i
        local b=circle(drawer,"ImitoPetAction"..i,not vanilla and "SecureActionButtonTemplate" or nil)
        -- Explicit names also work in original 1.12 (no AnyUp shorthand).
        b:RegisterForClicks("LeftButtonUp","RightButtonUp")
        if vanilla then
            b:SetScript("OnClick",function(_,mouse)
                mouse=mouse or arg1
                if mouse=="RightButton" then TogglePetAutocast(slot)
                elseif IsPetAttackActive(slot) then PetStopAttack()
                else CastPetAction(slot) end
            end)
        else
            b:SetAttribute("type","click");b:SetAttribute("clickbutton",getglobal("PetActionButton"..i))
        end
        b:RegisterForDrag("LeftButton")
        b:SetScript("OnDragStart",function() if not busy() then PickupPetAction(slot) end end)
        b:SetScript("OnReceiveDrag",function() if not busy() then PickupPetAction(slot) end end)
        b:SetScript("OnEnter",function()
            local name,subtext=GetPetActionInfo(slot)
            if name then GameTooltip:SetOwner(b,"ANCHOR_TOP");GameTooltip:SetText(getglobal(name) or name)
                if subtext and subtext~="" then GameTooltip:AddLine(subtext,1,1,1) end
                GameTooltip:Show()
            end
        end)
        b:SetScript("OnLeave",function() GameTooltip:Hide() end)
        b.auto=b:CreateTexture(nil,"OVERLAY");b.auto:SetTexture("Interface\\Buttons\\WHITE8X8")
        b.auto:SetWidth(5);b.auto:SetHeight(5);b.auto:SetPoint("BOTTOM",b,"BOTTOM",0,5)
        b.auto:SetVertexColor(.2,1,.7);b.auto:Hide()
        cooldown(b)
        self.petButtons[i]=b
    end
    -- Decorative models/textures from the native strip are never drawn.
    -- Do not replace its event/secure scripts or force its visibility.
    PetActionBarFrame:SetAlpha(0);PetActionBarFrame:EnableMouse(false)
    for i=1,10 do local b=getglobal("PetActionButton"..i);if b then b:EnableMouse(false) end end
    self:RefreshPet()
end

function B:RefreshPet()
    if not self.petGate then return end
    if vanilla then show(self.petGate,hasPet()) end
    if not hasPet() and not busy() then
        if legacy and not vanilla then self.petHeader:SetAttribute("state","1") else self.petDrawer:Hide() end
    end
    -- Event driven and texture-cached; no new OnUpdate loop or animated glow.
    local mode,movement
    for i,b in ipairs(self.petButtons) do
        local name,_,texture,token,active,allowed,enabled=GetPetActionInfo(i)
        if token then texture=getglobal(texture or "") end
        b:SetIcon(texture)
        selection(b,active)
        show(b.auto,truth(allowed) and truth(enabled))
        if truth(active) then
            if i>=8 then mode=petLabel(name)
            elseif i<=3 then movement=petLabel(name) end
        end
        local start,duration,enable=GetPetActionCooldown(i)
        updateCooldown(b,start,duration,enable)
    end
    status(self.petToggle,(mode or "")..(mode and movement and " / " or "")..(movement or ""))
end

function B:LayoutPet()
    self:CreatePet();if not self.petGate then return end
    local sx,sy=UIParent:GetWidth()/1672,UIParent:GetHeight()/941
    local unit=math.min(sx,sy)*E:GetTouchScale()
    local button,step=52*unit,60*unit
    local gate,drawer,toggle=self.petGate,self.petDrawer,self.petToggle
    local bottom=(GetNumShapeshiftForms and GetNumShapeshiftForms()>0) and 210 or 112
    gate:ClearAllPoints();gate:SetPoint("BOTTOMLEFT",UIParent,"BOTTOMLEFT",360*sx,bottom*unit)
    toggle:ClearAllPoints();toggle:SetPoint("BOTTOMLEFT",gate,"BOTTOMLEFT",0,0);sizeCircle(toggle,button)
    if E.LayoutEditor then E.LayoutEditor:Place(toggle,21) end
    drawer:ClearAllPoints();drawer:SetPoint("BOTTOMLEFT",toggle,"BOTTOMRIGHT",12*unit,0)
    drawer:SetWidth(5*step);drawer:SetHeight(2*step)
    if E.LayoutEditor then E.LayoutEditor:ClassDrawer(drawer,toggle,12*unit) end
    for i,b in ipairs(self.petButtons) do
        local col=mod(i-1,5);local row=math.floor((i-1)/5)
        b:ClearAllPoints();b:SetPoint("TOPLEFT",drawer,"TOPLEFT",col*step,-row*step)
        sizeCircle(b,button);b.cooldown:SetWidth(button*.62);b.cooldown:SetHeight(button*.62)
    end
end

-- The native form API covers warriors' stances, druids' forms, paladins' auras
-- and stealth/shadow forms where that client exposes them. Discover the count;
-- do not keep a class/model whitelist that omits custom-client forms.
function B:LayoutForms()
    local count=GetNumShapeshiftForms and GetNumShapeshiftForms() or 0
    if count==0 and not self.formGate then return end
    if not self.formGate then
        self.formGate,self.formHeader,self.formDrawer,self.formToggle=self:CreateDrawer(
            "Class","Interface\\Icons\\INV_Misc_Book_09","Class")
        self.formButtons={}
    end
    show(self.formGate,count>0)
    local sx,sy=UIParent:GetWidth()/1672,UIParent:GetHeight()/941
    local unit=math.min(sx,sy)*E:GetTouchScale();local size,step=52*unit,60*unit
    self.formGate:ClearAllPoints();self.formGate:SetPoint("BOTTOMLEFT",UIParent,"BOTTOMLEFT",360*sx,42*unit)
    local toggle,drawer=self.formToggle,self.formDrawer
    toggle:ClearAllPoints();toggle:SetPoint("BOTTOMLEFT",self.formGate,"BOTTOMLEFT");sizeCircle(toggle,size)
    if E.LayoutEditor then E.LayoutEditor:Place(toggle,20) end
    drawer:ClearAllPoints();drawer:SetPoint("BOTTOMLEFT",toggle,"BOTTOMRIGHT",12*unit,0)
    drawer:SetWidth(5*step);drawer:SetHeight(math.ceil(math.max(1,count)/5)*step)
    if E.LayoutEditor then E.LayoutEditor:ClassDrawer(drawer,toggle,12*unit) end
    for i=1,math.max(count,table.getn(self.formButtons)) do
        local native=getglobal("ShapeshiftButton"..i) or getglobal("StanceButton"..i)
        local b=self.formButtons[i];local slot=i
        if not b and native then
            b=circle(drawer,"ImitoClassAction"..i,not vanilla and "SecureActionButtonTemplate" or nil)
            b:RegisterForClicks("LeftButtonUp")
            if vanilla then b:SetScript("OnClick",function() CastShapeshiftForm(slot) end)
            else b:SetAttribute("type","click");b:SetAttribute("clickbutton",native) end
            b:SetScript("OnEnter",function()
                local _,name=GetShapeshiftFormInfo(slot)
                if name then GameTooltip:SetOwner(b,"ANCHOR_TOP");GameTooltip:SetText(name);GameTooltip:Show() end
            end)
            b:SetScript("OnLeave",function() GameTooltip:Hide() end)
            cooldown(b);self.formButtons[i]=b
        end
        if b then
            b:ClearAllPoints();b:SetPoint("TOPLEFT",drawer,"TOPLEFT",mod(i-1,5)*step,-math.floor((i-1)/5)*step)
            sizeCircle(b,size);b.cooldown:SetWidth(size*.62);b.cooldown:SetHeight(size*.62);show(b,i<=count)
        end
        if native then native:EnableMouse(false) end
    end
    local bar=ShapeshiftBarFrame or StanceBarFrame
    if bar then bar:SetAlpha(0);bar:EnableMouse(false) end
    self:RefreshForms()
end

function B:RefreshForms()
    if not self.formGate then return end
    local count=GetNumShapeshiftForms() or 0
    local selected=""
    for i,b in ipairs(self.formButtons) do
        if i<=count then
            local texture,name,active,castable=GetShapeshiftFormInfo(i)
            b:SetIcon(texture);selection(b,active)
            if truth(active) then selected=name or "" end
            local alpha=truth(castable) and 1 or .5
            if b.castAlpha~=alpha then b.castAlpha=alpha;b:SetAlpha(alpha) end
            local start,duration,enable=GetShapeshiftFormCooldown(i)
            updateCooldown(b,start,duration,enable)
        end
    end
    status(self.formToggle,selected)
end

-- Auxiliary native controls have distinct APIs across expansions. Keep their
-- native templates and visibility rules; move only frames that actually exist.
function B:LayoutAuxiliary()
    local sx,sy=UIParent:GetWidth()/1672,UIParent:GetHeight()/941
    local unit=math.min(sx,sy)*E:GetTouchScale()
    for _,entry in ipairs({{"MultiCastActionBarFrame",360,28,1.35},
            {"PossessBarFrame",360,360,1.5},{"MainMenuBarVehicleLeaveButton",360,360,1.5}}) do
        local f=getglobal(entry[1])
        if f and not (E.UserMoved and E:UserMoved(f)) and not (MovAny and MovAny.IsModified and MovAny:IsModified(entry[1])) then
            f:SetParent(UIParent);f:SetAlpha(1);f:SetScale(unit*entry[4])
            f:ClearAllPoints();f:SetPoint("BOTTOMLEFT",UIParent,"BOTTOMLEFT",entry[2]*sx/f:GetScale(),entry[3]*unit/f:GetScale())
            if E.LayoutEditor then E.LayoutEditor:Place(f,entry[1]=="PossessBarFrame" and 23 or entry[1]=="MultiCastActionBarFrame" and 24 or 25) end
        end
    end
end

function B:Layout()
    if not touch() or not E.db or self.arranging then return end
    if busy() then self.pending=true;return end
    self.pending=false;self.arranging=true
    self:LayoutPet();self:LayoutAuxiliary();self:LayoutForms()
    self.arranging=false
end

local events = CreateFrame("Frame")
for _, name in ipairs({"PLAYER_ENTERING_WORLD", "UPDATE_SHAPESHIFT_FORMS",
        "PLAYER_REGEN_ENABLED", "UI_SCALE_CHANGED", "DISPLAY_SIZE_CHANGED",
        "UNIT_PET","PET_BAR_UPDATE","PET_BAR_UPDATE_COOLDOWN","PLAYER_CONTROL_LOST","PLAYER_CONTROL_GAINED",
        "SPELL_UPDATE_COOLDOWN","SPELL_UPDATE_USABLE"}) do
    events:RegisterEvent(name)
end
events:RegisterEvent(legacy and "PLAYER_AURAS_CHANGED" or "UPDATE_SHAPESHIFT_FORM")
if not vanilla then events:RegisterEvent("UNIT_AURA") end
events:SetScript("OnEvent", function(_,name,unit)
    name=name or event;unit=unit or arg1
    -- Other players' auras/pets do not affect our form/pet drawer. In parties
    -- and raids these events can greatly outnumber changes to our own state.
    if (name=="UNIT_AURA" or name=="UNIT_PET") and unit~="player" then return end
    if name=="PET_BAR_UPDATE" or name=="PET_BAR_UPDATE_COOLDOWN" or name=="UNIT_PET" then
        B:RefreshPet();return
    end
    if name=="SPELL_UPDATE_COOLDOWN" or name=="SPELL_UPDATE_USABLE" or name=="UPDATE_SHAPESHIFT_FORM" or
            name=="PLAYER_AURAS_CHANGED" or name=="UNIT_AURA" then B:RefreshForms();return end
    B:Layout();B:RefreshPet();B:RefreshForms()
end)
-- Blizzard repositions this bar when action bars/forms change. Keep its native
-- parent, visibility and secure button handlers; only adjust layout out of combat.
if type(UIParent_ManageFramePositions) == "function" then
    hooksecurefunc("UIParent_ManageFramePositions", function() B:Layout() end)
end
