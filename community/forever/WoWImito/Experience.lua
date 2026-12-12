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
-- A visible, tap-sized XP display; no hidden full-width bar or polling timer.
local E = WoWImito or ImitoLegacy
local X = {}; E.Experience = X
local function number(value) return string.format("%.0f",value or 0) end
function X:Details()
    local f=self.frame
    if not f then return end
    if GameTooltip:IsOwned(f) and GameTooltip:IsShown() then GameTooltip:Hide();return end
    local current,maximum=UnitXP("player") or 0,UnitXPMax("player") or 0
    local rested=GetXPExhaustion and GetXPExhaustion() or 0
    GameTooltip:SetOwner(f,"ANCHOR_TOPRIGHT")
    GameTooltip:SetText("Experience",1,.85,.4)
    GameTooltip:AddLine(number(current).." / "..number(maximum).." XP",1,1,1)
    GameTooltip:AddLine(number(math.max(0,maximum-current)).." XP to next level",1,1,1)
    if rested and rested>0 then GameTooltip:AddLine("Rested bonus: "..number(rested).." XP",.35,.75,1) end
    GameTooltip:AddLine("Tap again to close",.7,.7,.7)
    GameTooltip:Show()
end
function X:Update()
    local f=self.frame;if not f then return end
    local current,maximum=UnitXP("player") or 0,UnitXPMax("player") or 0
    local cap=MAX_PLAYER_LEVEL
    if MAX_PLAYER_LEVEL_TABLE and GetAccountExpansionLevel then
        cap=MAX_PLAYER_LEVEL_TABLE[GetAccountExpansionLevel()] or cap
    end
    if maximum<=0 or (type(cap)=="number" and (UnitLevel("player") or 0)>=cap) then f:Hide();return end
    f:Show();f.bar:SetMinMaxValues(0,maximum);f.bar:SetValue(current)
    local rested=GetXPExhaustion and GetXPExhaustion() or 0
    if rested and rested>0 then f.bar:SetStatusBarColor(.12,.46,.9)
    else f.bar:SetStatusBarColor(.52,.22,.7) end
    f.label:SetText("XP  "..number(current).." / "..number(maximum).."  ("..number(100*current/maximum).."%)")
end
function X:Layout()
    local f=self.frame;if not f then return end
    local scale=math.min(UIParent:GetWidth()/1672,UIParent:GetHeight()/941)
    -- Keep the thin strip below the joystick/autorun, independent of portrait addons.
    f:ClearAllPoints();f:SetWidth(340*scale);f:SetHeight(36*scale)
    f:SetPoint("BOTTOMLEFT",UIParent,"BOTTOMLEFT",0,10*scale)
    f:SetClampedToScreen(true)
    if E.LayoutEditor then E.LayoutEditor:Place(f,19) end
    local font=f.label:GetFont()
    if font then f.label:SetFont(font,math.max(11,14*scale),"OUTLINE") end
    f.label:SetWidth(f:GetWidth()-16);f.label:SetHeight(f:GetHeight()-6)
end
function X:Initialize()
    if self.frame then return end
    local f=CreateFrame("Button","ImitoExperience",UIParent);self.frame=f
    f:SetFrameStrata("LOW");f:SetFrameLevel(20);f:RegisterForClicks("LeftButtonUp")
    f:SetBackdrop({bgFile="Interface\\Buttons\\WHITE8X8",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",tile=false,edgeSize=10,
        insets={left=3,right=3,top=3,bottom=3}})
    f:SetBackdropColor(.035,.04,.055,.92);f:SetBackdropBorderColor(.7,.61,.36,1)
    f.bar=CreateFrame("StatusBar",nil,f);f.bar:SetPoint("TOPLEFT",f,"TOPLEFT",4,-4);f.bar:SetPoint("BOTTOMRIGHT",f,"BOTTOMRIGHT",-4,4)
    f.bar:SetStatusBarTexture("Interface\\TargetingFrame\\UI-StatusBar");f.bar:EnableMouse(false)
    f.label=f.bar:CreateFontString(nil,"OVERLAY","GameFontNormalSmall");f.label:SetPoint("CENTER",f,"CENTER")
    f:SetScript("OnClick",function() X:Details() end)
    f:SetScript("OnLeave",function() if GameTooltip:IsOwned(f) then GameTooltip:Hide() end end)
    f:SetScript("OnHide",function() if GameTooltip:IsOwned(f) then GameTooltip:Hide() end end)
    for _,name in ipairs({"PLAYER_XP_UPDATE","PLAYER_LEVEL_UP","UPDATE_EXHAUSTION","PLAYER_ENTERING_WORLD","PLAYER_UPDATE_RESTING"}) do f:RegisterEvent(name) end
    f:SetScript("OnEvent",function(_,name,unit)
        name=name or event;unit=unit or arg1
        if name~="PLAYER_XP_UPDATE" or unit=="player" then X:Update() end
    end)
    self:Layout();self:Update()
end
