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
-- Shared native-window/keyboard status with no touch HUD or touch layout hooks.
local E = WoWImito
local I = {}
E.Input = I
local function visible(frame) return frame and frame:IsVisible() end

local P = ImitoTouchContract
local nativeFrames = {
    'MainMenuBar','MainMenuBarArtFrame','BonusActionBarFrame','VehicleMenuBar',
    'MultiBarBottomLeft','MultiBarBottomRight','MultiBarLeft','MultiBarRight',
    'PetActionBarFrame','ShapeshiftBarFrame','PossessBarFrame','PlayerFrame','TargetFrame','TargetFrameToT',
    'FocusFrame','FocusFrameToT','PetFrame','PartyMemberFrame1','PartyMemberFrame2','PartyMemberFrame3','PartyMemberFrame4',
    'MinimapCluster','BuffFrame','ConsolidatedBuffs','TemporaryEnchantFrame','QuestWatchFrame','WatchFrame',
    'WorldStateAlwaysUpFrame','GameTooltip','ItemRefTooltip','ChatFrameMenuButton','IMEModeButton',
}
local nativeButtonPrefixes = {
    'ActionButton','BonusActionButton','MultiBarBottomLeftButton','MultiBarBottomRightButton',
    'MultiBarLeftButton','MultiBarRightButton','VehicleMenuBarActionButton','PetActionButton',
    'ShapeshiftButton','PossessButton',
}

local function overlaps(l,t,r,b,x,y,radius)
    -- Reserve the whole containing square, so edge rounding or scale changes
    -- near a Blizzard control cannot allow a movement press through it.
    return l < x+radius and r > x-radius and t < y+radius and b > y-radius
end

function I:NativeTouchZones()
    local width,height,parentScale=UIParent:GetWidth(),UIParent:GetHeight(),UIParent:GetEffectiveScale()
    if not width or width<=0 or not height or height<=0 or not parentScale or parentScale<=0 then return 0 end
    local stick,camera=true,true
    local function protect(frame)
        if not visible(frame) or frame.GetEffectiveAlpha and frame:GetEffectiveAlpha()<=0 then return end
        local left,top,w,h=frame:GetLeft(),frame:GetTop(),frame:GetWidth(),frame:GetHeight()
        local scale=frame:GetEffectiveScale()
        if not left or not top or not w or not h or not scale or scale<=0 then stick,camera=false,false;return end
        local xRatio,yRatio=scale/parentScale*P.WIDTH/width,scale/parentScale*P.HEIGHT/height
        local l,t,r,b=left*xRatio,P.HEIGHT-top*yRatio,(left+w)*xRatio,P.HEIGHT-(top-h)*yRatio
        stick=stick and not overlaps(l,t,r,b,P.NATIVE_STICK_X,P.NATIVE_STICK_Y,P.NATIVE_STICK_RADIUS)
        camera=camera and not overlaps(l,t,r,b,P.NATIVE_CAMERA_X,P.NATIVE_CAMERA_Y,P.NATIVE_CAMERA_RADIUS)
    end
    for _, name in ipairs(nativeFrames) do protect(_G[name]) end
    for _, prefix in ipairs(nativeButtonPrefixes) do
        if not stick and not camera then return 0 end
        for i=1,12 do protect(_G[prefix..i]) end
    end
    for i=1,(NUM_CHAT_WINDOWS or 10) do
        protect(_G['ChatFrame'..i]);protect(_G['ChatFrame'..i..'Tab'])
    end
    return (stick and P.NATIVE_STICK_FLAG or 0) + (camera and P.NATIVE_CAMERA_FLAG or 0)
end

function I:GetStatus()
    local open = false
    for _, name in ipairs(E.NativeWindowNames or {}) do
        if visible(_G[name]) then open = true; break end
    end
    if not open then
        for name in pairs(UIPanelWindows or {}) do
            if visible(_G[name]) then open = true; break end
        end
    end
    for i=1,(NUM_CONTAINER_FRAMES or 13) do
        if visible(_G['ContainerFrame'..i]) then open=true;break end
    end
    for i=1,(STATICPOPUP_NUMDIALOGS or 4) do
        if visible(_G['StaticPopup'..i]) then open=true;break end
    end
    local edit = GetCurrentKeyBoardFocus and GetCurrentKeyBoardFocus()
    local focus = visible(edit) or false
    local name = focus and edit.GetName and edit:GetName()
    -- With both optional presentations off, use native point-and-click UI;
    -- never send touch-spell keys to buttons which were not created.
    local nativeTouch = E.Presentation and E.Presentation:UsesNativeTouch()
    if nativeTouch then
        open = open or visible(GameMenuFrame) or visible(EscapeMenu) or visible(ImitoAddonOptions) or
            visible(DropDownList1) or visible(DropDownList2) or visible(CinematicFrame) or visible(MovieFrame) or
            (SpellIsTargeting and SpellIsTargeting())
    end
    local nativeOnly = not nativeTouch and not (E.Controller and E.Controller.cpActive)
    return {interfaceOpen = open or focus or nativeOnly, menuOpen = false,
        chatOpen = not not (name and name:match('^ChatFrame%d+EditBox$')),
        textFocus = not not focus, trackerRect = false,
        nativeTouchZones = nativeTouch and not open and not focus and self:NativeTouchZones() or 0}
end
function I:Publish() E:SetUIState(self:GetStatus()) end
function I:SetLayout() end
function I:CloseTransient() end

function I:InstallTouchRecovery()
    local menu = GameMenuFrame or EscapeMenu
    local presentation = E.Presentation
    if self.touchRecovery or WoWImitoForever or not menu or not presentation or presentation.mode ~= 'native' or
        not StaticPopupDialogs or not GetAddOnInfo('ImitoTouchUI') or presentation:IsEnabled('ImitoTouchUI') then return end

    local function canRestore()
        if presentation.mode ~= 'native' or presentation:IsEnabled('ImitoTouchUI') then return false end
        if InCombatLockdown() then E:Message('AddOn changes are available out of combat.'); return false end
        return true
    end

    local confirmation = 'IMITO_RESTORE_TOUCH_UI'
    local originalFonts = {}
    StaticPopupDialogs[confirmation] = {
        text = E:Label('WoW Imito Touch UI'), button1 = E:Label('Apply & reload UI'), button2 = E:Label('Cancel'),
        timeout = 0, whileDead = true, hideOnEscape = true,
        OnShow = function(popup)
            local fonts = {}
            for _,suffix in ipairs({'Text','Button1Text','Button2Text'}) do
                local label = _G[popup:GetName()..suffix]
                if label and label.GetFont and label.SetFont then
                    local font,size,flags = label:GetFont()
                    if font and size then
                        fonts[label] = {font,size,flags}
                        E.Locale:Font(label)
                    end
                end
            end
            originalFonts[popup] = fonts
        end,
        OnHide = function(popup)
            local fonts = originalFonts[popup]
            if not fonts then return end
            for label,font in pairs(fonts) do label:SetFont(unpack(font)) end
            originalFonts[popup] = nil
        end,
        OnAccept = function()
            if not canRestore() then return end
            presentation:Select('ImitoTouchUI', true)
            ReloadUI()
        end,
    }
    local button = CreateFrame('Button', 'WoWImitoRestoreTouchUI', menu, 'UIPanelButtonTemplate')
    self.touchRecovery = button
    button:SetWidth(160); button:SetHeight(26)
    button:SetPoint('TOP', menu, 'BOTTOM', 0, -4)
    button:SetClampedToScreen(true)
    E:Text(button, 'Touch UI')
    E:FitButtonLabel(button)
    button:SetScript('OnClick', function() if canRestore() then StaticPopup_Show(confirmation) end end)
end

function I:Initialize()
    E.UI = self
    self.initialized = true
    self:InstallTouchRecovery()
    if E.Presentation and E.Presentation:UsesNativeTouch() then
        local controls=CreateFrame('Frame',nil,UIParent)
        for key, command in pairs({W='MOVEFORWARD',S='MOVEBACKWARD',Q='STRAFELEFT',E='STRAFERIGHT',
                A='TURNLEFT',D='TURNRIGHT',NUMPADDIVIDE='IMITOCAMERALOOK'}) do
            SetOverrideBinding(controls,true,key,command)
        end
    end
    if E.Mobile then E.Mobile:RefreshCursorMode() end
end

BINDING_NAME_IMITOCAMERALOOK = 'Camera look (no click)'

SLASH_IMITOADDONS1 = '/imito'
SlashCmdList.IMITOADDONS = function()
    if E.Mobile and E.initialized then E.Mobile:ShowAddons() end
end
