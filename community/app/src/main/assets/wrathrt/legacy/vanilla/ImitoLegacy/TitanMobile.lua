-- Original Titan 2.x/3.x integration. No additional update loop or Android poll.
local E=ImitoLegacy
if not TitanUtils_RegisterPlugin or not TitanPanelButton_OnLoad then return end
local T={};E.Titan=T

function ImitoLegacyBatteryText()
    local text=getglobal("TitanPanelImitoBatteryButtonText")
    if text then text:SetAlpha(0) end
    return "100% 00"
end
function ImitoLegacyBatteryTooltip() return "Live device battery level" end
local button=CreateFrame("Button","TitanPanelImitoBatteryButton",UIParent,"TitanPanelTextTemplate")
button.registry={id="ImitoBattery",category="Information",version="1.0",
    menuText="Android battery",buttonTextFunction="ImitoLegacyBatteryText",
    tooltipTitle="Android battery",tooltipTextFunction="ImitoLegacyBatteryTooltip",
    savedVariables={DisplayOnRightSide=1,ShowIcon=TITAN_NIL,ShowLabelText=TITAN_NIL}}
button:RegisterForClicks("LeftButtonUp","RightButtonUp")
TitanUtils_RegisterPlugin(button.registry);T.battery=button
if TitanPanelDetectPluginMethod then TitanPanelDetectPluginMethod("ImitoBattery") end
-- Its text is painted by Android; Titan's per-frame callback is unnecessary.
button:SetScript("OnUpdate",nil)

-- Change only Titan's first-use defaults. Existing per-character choices win.
local defaults=TITAN_PANEL_SAVED_VARIABLES
if defaults then
    defaults.Buttons={"Coords","Bag","Repair","Performance","ImitoBattery","Clock"}
    defaults.Location={"Bar","Bar","Bar","Bar","Bar","Bar"}
    defaults.Scale=1.2;defaults.BothBars=TITAN_NIL;defaults.VersionShown=TITAN_NIL
end
function T:BatteryRect()
    local b=self.battery
    if not E.world or not b or not b:IsVisible() or WorldMapFrame:IsVisible()
        or (CinematicFrame and CinematicFrame:IsVisible()) then return nil end
    local left,top=b:GetLeft(),b:GetTop()
    if not left or not top then return nil end
    local ratio=b:GetEffectiveScale()/UIParent:GetEffectiveScale()
    local w,h=UIParent:GetWidth(),UIParent:GetHeight()
    return {left*ratio/w,1-top*ratio/h,b:GetWidth()*ratio/w,b:GetHeight()*ratio/h}
end
function T:TopInset()
    if not TitanPanelBarButton or not TitanPanelBarButton:IsVisible()
        or not TitanPanelGetVar or TitanPanelGetVar("Position")~=TITAN_PANEL_PLACE_TOP then return 0 end
    return TitanPanelBarButton:GetHeight()*TitanPanelBarButton:GetEffectiveScale()/UIParent:GetEffectiveScale()
end
function T:Initialize()
    if self.hooked then return end
    self.hooked=true
    for _,name in ipairs({"TitanPanelFrame_ScreenAdjust","TitanPanel_SetScale"}) do
        if type(getglobal(name))=="function" then
            ImitoLegacy.HookGlobal(name,function() if E.ready then E.layoutPending=true end end)
        end
    end
end
