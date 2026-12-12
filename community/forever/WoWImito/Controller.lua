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
-- ConsolePort owns controller artwork and glyphs; touch owns its separate UI.
local E = WoWImito
local C = {profile=0, cursor=false, cpActive=false}
E.Controller = C

-- Prepared only when the player enabled ConsolePort. Hardware notifications
-- update button artwork; they never load addons or switch the presentation.
local switch = [[
    local enabled = ...
    if enabled and not self:GetAttribute('ready') then return end
    self:SetAttribute('active', enabled)
    local pad = self:GetFrameRef('pad')
    local header = self:GetFrameRef('touchBindings')
    header:ClearBindings()
    for i=1,self:GetAttribute('cpOwners') or 0 do
        self:GetFrameRef('cpOwner'..i):ClearBindings()
    end
    if enabled then
        if not self:GetAttribute('touchHidden') then
            for i=1,self:GetAttribute('touchCount') or 0 do
                local frame = self:GetFrameRef('touch'..i)
                self:SetAttribute('touchShown'..i, frame:IsShown())
                frame:Hide()
            end
            self:SetAttribute('touchHidden', true)
        end
        for i=1,self:GetAttribute('nativeCount') or 0 do self:GetFrameRef('native'..i):Hide() end
        for key, command in pairs(cpBindings) do
            self:GetFrameRef('cpBase'):SetBinding(false, key, command)
        end
        for key, command in pairs(cpMovement) do self:GetFrameRef('cpMovement'):SetBinding(false,key,command) end
        -- Android sends a dedicated key for right-stick camera movement.
        -- Leave BUTTON2 alone so real mouse/menu right-clicks still work.
        local look = self:GetFrameRef('cameraLook')
        look:ClearBindings()
        for _, modifier in ipairs(newtable('', 'SHIFT-', 'CTRL-', 'CTRL-SHIFT-')) do
            look:SetBinding(true, modifier..'NUMPADDIVIDE', 'IMITOCAMERALOOK')
        end
        pad:Show()
    else
        pad:Hide()
        self:GetFrameRef('cameraLook'):ClearBindings()
        local radial = self:GetFrameRef('radial')
        if radial then control:RunFor(radial,radial:GetAttribute('hClear')) end
        for i=1,self:GetAttribute('nativeCount') or 0 do self:GetFrameRef('native'..i):Show() end
        if self:GetAttribute('touchHidden') then
            for i=1,self:GetAttribute('touchCount') or 0 do
                local frame = self:GetFrameRef('touch'..i)
                if self:GetAttribute('touchShown'..i) then frame:Show() else frame:Hide() end
            end
            self:SetAttribute('touchHidden', false)
        end
        for key, command in pairs(touchCommands) do header:SetBinding(true, key, command) end
        for key, button in pairs(touchClicks) do header:SetBindingClick(true, key, button, 'LeftButton') end
    end
    control:CallMethod('Switched', enabled)
]]

function C:StoreBindings(plan)
    if not self.gate or InCombatLockdown() then return end
    local code = {'cpBindings = newtable()'}
    for key, command in pairs(plan) do code[#code+1] = ('cpBindings[%q] = %q'):format(key, command) end
    self.gate:Execute(table.concat(code, '\n'))
end

function C:Switched(active)
    self.cpActive = not not active
    if ConsolePort and ConsolePort.Imito then ConsolePort.Imito:SetActive(self.cpActive) end
    if self.cpActive and E.UI.CloseTransient then E.UI:CloseTransient() end
    E.Actions.presentationHidden = nil
    E.Actions:SetInterfaceOpen(E.Actions.interfaceOpen)
    if not self.cpActive then E.Actions:Refresh() end
    E:UpdateBridge()
end

function C:Prepare()
    if E.touchUI then return false end -- Switching presentations requires ReloadUI.
    if self.ready then return true end
    if InCombatLockdown() then self.pending = true; return false end
    if not self.requested then return false end
    self:CreatePresentation()
    local loaded, reason = LoadAddOn('ConsolePort')
    if not loaded or not ConsolePort or not ConsolePort.Imito then
        E:Message('Controller UI could not load: '..tostring(reason or 'ConsolePort unavailable'))
        return false
    end
    local cp = ConsolePort
    -- Register only after the mobile presentation exists and the core's
    -- ADDON_LOADED has completed; another addon may load the core earlier.
    ConsolePortUIHandle:SetIgnoreFadeFrame(self.padRoot,true)
    if not cp.Imito.loginApplied then
        cp.Imito.loginApplied = true
        cp:GetScript('OnEvent')(cp, 'PLAYER_LOGIN')
    end
    for _, name in ipairs({'ConsolePortBar','ConsolePortAdvanced','ConsolePortHelp','ConsolePortUI_Menu','ConsolePortUI_Loot'}) do
        local ok, error = LoadAddOn(name)
        if not ok then
            cp.Imito:SetActive(false)
            self.gate:Execute('control:RunAttribute("switch", false)')
            E:Message('Controller UI could not load: '..name..' / '..tostring(error)); return false
        end
    end
    if not ConsolePortBar or not ConsolePortBar.Buttons then return false end
    for _, name in ipairs({'ConsolePortBar','ConsolePortUtilityToggle','ConsolePortUtilityAnimation',
            'ConsolePortUtilityAnimationCircle','ConsolePortOldConfig','ConsolePortPopup',
            'ConsolePortHintFrame','ConsolePortRaidCursor','ConsolePortUI_Loot'}) do
        local frame = _G[name]
        if frame and frame:GetParent()==UIParent then frame:SetParent(self.padRoot) end
    end
    if ConsolePortUI_Menu then
        local gameMenu = GameMenuFrame or EscapeMenu
        ConsolePortUI_Menu:SetParent(self.padRoot)
        if gameMenu then ConsolePortUI:CreateProbe(ConsolePortUI_Menu,gameMenu,'showhide') end
        if not gameMenu or not gameMenu:IsVisible() then ConsolePortUI_Menu:Hide() end
    end
    local nativeCount=0
    for _, holder in pairs(cp.Imito.nativePanels) do
        nativeCount=nativeCount+1; self.gate:SetFrameRef('native'..nativeCount,holder)
    end
    self.gate:SetAttribute('nativeCount',nativeCount)
    local owners = {ConsolePort,ConsolePortButtonHandler,ConsolePortUIHandle,
        ConsolePortMouseHandle,ConsolePortRadialHandler,ConsolePortRaidCursor,ConsolePortOldConfig}
    for i, owner in ipairs(owners) do self.gate:SetFrameRef('cpOwner'..i,owner) end
    self.gate:SetAttribute('cpOwners',#owners)
    self.gate:SetFrameRef('cpBase',ConsolePortButtonHandler)
    self.gate:SetFrameRef('cpMovement',ConsolePortRadialHandler)
    self.gate:SetFrameRef('radial',ConsolePortRadialHandler)
    -- The bar has its own always-show state driver. Hide its parent while
    -- configuring bindings so that driver cannot resurrect it over the window.
    self.barRoot = CreateFrame('Frame','ImitoControllerBarProfile',self.padRoot,'SecureHandlerBaseTemplate')
    self.barRoot:SetAllPoints(UIParent)
    ConsolePortBar:SetParent(self.barRoot)
    -- The configuration frame itself is not explicitly protected. In 3.3.5
    -- SecureHandler_Other_Execute silently skips a wrapper on that frame.
    -- A protected child probe observes its actual visibility, also when the
    -- controller parent is hidden/shown by a hotplug during combat.
    ConsolePortUI:CreateProbe(self.barRoot,ConsolePortOldConfig,'invertshowhide')
    if ConsolePortOldConfig:IsVisible() then self.barRoot:Hide() end
    self.gate:SetAttribute('ready',true)
    self.ready, self.pending = true, nil
    cp.Imito:SelectProfile(self.profile)
    cp:InvalidateBindingCache()
    local wasActive = cp.Imito.active
    cp.Imito:CaptureKeys()
    cp.Imito.active = true
    cp:LoadBindingSet(cp:GetData().Bindings,true)
    cp.Imito.active = wasActive
    -- Manual addon changes take effect through ReloadUI. Share only native bar
    -- suppression; do not initialize the disabled touch HUD or its bindings.
    if not E.touchUI then E.Actions:SuppressNativePresentation() end
    self:Layout()
    return true
end

function C:SetProfile(profile)
    local changed = self.profile~=profile
    self.profile = profile
    self.profileReceived = true
    if not self.initialized then return end
    if profile>0 and changed and self.ready then
        ConsolePort.Imito:SelectProfile(profile)
    end
end

function C:SetEnabled(enabled)
    E.Presentation:Select('ConsolePort', enabled)
end
function C:ActivateEnabledAddon()
    if not self.requested then return end
    if E.Presentation and E.Presentation.mode ~= 'controller' then return end
    if self:Prepare() then
        self.gate:Execute('control:RunAttribute("switch", true)')
    end
end
function C:Startup()
    if self.startupChecked then return end
    if not E.initialized or not E.state.world or not E.bridge or not E.heartbeat or
            not UIParent:IsVisible() or InCombatLockdown() then return end
    self.startupChecked = true
    local display = E.Display or {}
    local profile = self.profileReceived and self.profile or tonumber(display.controllerProfile) or 0
    if profile<0 or profile>6 then profile=0 end
    self.profile = profile
    -- Only the player's AddOns selection owns enable/disable state. Detection
    -- supplies glyphs; it never prompts, enables, disables or reloads addons.
    local _,_,_,enabled = GetAddOnInfo('ConsolePort')
    if enabled == true or enabled == 1 then
        self.requested = true
        if self.profile==0 then self.profile=1 end
        self:ActivateEnabledAddon()
    end
end
function C:UpdateStartup(elapsed)
    if self.startupChecked then return end
    -- The world and at least one touch-state packet must exist before a modal
    -- dialog or controller binding changes. A long loading frame is not enough.
    if not E.initialized or not E.state.world or not E.bridge or not E.heartbeat or
            not UIParent:IsVisible() or InCombatLockdown() then
        self.startupElapsed = 0
        return
    end
    self.startupElapsed = (self.startupElapsed or 0) + math.min(elapsed or 0, 0.1)
    if self.startupElapsed >= 0.5 then self:Startup() end
end
function C:SetCursorMode(cursor) self.cursor = not not cursor end
function C:IsRingOpen()
    return self.cpActive and ConsolePortUtilityToggle and ConsolePortUtilityToggle:IsVisible()
end
function C:Layout()
    if not self.ready or InCombatLockdown() then return end
    local desired = ConsolePortBarSetup and ConsolePortBarSetup.scale or 1
    local width = ConsolePortBar:GetWidth()
    if width and width>0 then ConsolePortBar:SetScale(math.min(desired,UIParent:GetWidth()*.96/width)) end
    if ConsolePortUI_Menu then
        ConsolePortUI_Menu:SetScale(math.min(1,UIParent:GetWidth()/1100,UIParent:GetHeight()/750))
    end
end

function C:CreatePresentation()
    if self.presentationReady then return end
    local A = E.Actions
    -- The shared input addon also works with the optional touch HUD unloaded.
    if not A.header then A.header = CreateFrame('Frame',nil,UIParent,'SecureHandlerBaseTemplate') end
    self.padRoot = CreateFrame('Frame','ImitoPadProfile',UIParent,'SecureHandlerBaseTemplate')
    self.padRoot:SetAllPoints(UIParent)
    self.padRoot:Hide()
    local frames = {}
    for _, f in ipairs(A.spells) do frames[#frames+1] = f end
    for _, f in ipairs(A.items) do frames[#frames+1] = f end
    for _, f in ipairs({A.bankA,A.bankB,A.bankC,A.bankPill,A.target,A.jump,E.UI.menuButton,E.UI.chatButton,E.UI.bagButton,E.UI.sheathButton,E.UI.mapButton}) do frames[#frames+1] = f end
    for _, f in ipairs(A.mouseBlockers or {}) do frames[#frames+1] = f end
    -- Preserve the native parent/anchor tree. Only visibility belongs to this
    -- secure gate; neither presentation reparents the other one's controls.
    for i, frame in ipairs(frames) do self.gate:SetFrameRef('touch'..i,frame) end
    self.gate:SetAttribute('touchCount',#frames)
    self.gate:SetFrameRef('pad',self.padRoot)
    self.cameraLook = CreateFrame('Frame','ImitoCameraLookOwner',UIParent,'SecureHandlerBaseTemplate')
    self.gate:SetFrameRef('cameraLook',self.cameraLook)
    self.gate:SetFrameRef('touchBindings',A.header)
    self.gate:SetAttribute('switch',switch)
    self.gate.Switched = function(_, enabled) C:Switched(enabled) end
    local code = {'touchCommands = newtable()','touchClicks = newtable()','cpBindings = newtable()','cpMovement = newtable()'}
    for key, command in pairs({UP='MOVEFORWARD',DOWN='MOVEBACKWARD',LEFT='STRAFELEFT',RIGHT='STRAFERIGHT'}) do
        for _, mod in ipairs({'','SHIFT-','CTRL-','CTRL-SHIFT-'}) do
            code[#code+1]=('cpMovement[%q] = %q'):format(mod..key,command)
        end
    end
    if E.touchUI then
        for key, command in pairs({A='TURNLEFT',D='TURNRIGHT',NUMPADMINUS='TOGGLERUN',W='MOVEFORWARD',S='MOVEBACKWARD',Q='STRAFELEFT',E='STRAFERIGHT',SPACE='JUMP',TAB='TARGETNEARESTENEMY'}) do
            code[#code+1] = ('touchCommands[%q] = %q'):format(key,command)
        end
        for i=1,12 do
            local name = i<=6 and A.spells[i]:GetName() or i<=9 and A.items[i-6]:GetName()
                or i==10 and A.bankToggle:GetName() or 'WoWImitoUIBinding'..i
            code[#code+1] = ('touchClicks[%q] = %q'):format('F'..i,name)
        end
    end
    self.gate:Execute(table.concat(code,'\n'))
    self.presentationReady = true
end

function C:Initialize()
    if self.initialized then return end
    -- Keep only the lightweight Android status/inventory transport in touch
    -- mode. Controller presentation never reparents the touch HUD.
    self.gate = CreateFrame('Frame','ImitoControllerGate',UIParent,'SecureHandlerBaseTemplate')
    -- Dedicated status chord; Android uses the right modifiers so the left
    -- LT/RT modifiers stay held. Never send Windows ALT-only shortcuts.
    for index=1,11 do
        local action = index
        local button = CreateFrame('Button','ImitoControllerMessage'..index,UIParent,'SecureHandlerClickTemplate')
        button:SetFrameRef('gate',self.gate)
        button:SetAttribute('profile',index==11 and 3 or index<=5 and index-1 or index==9 and 5 or index==10 and 6 or -1)
        button:SetScript('OnClick',function()
            if action==11 then C:SetProfile(3)
            elseif action<=5 then C:SetProfile(action-1)
            elseif action<=7 then C:SetCursorMode(action==6)
            elseif action==8 then OpenAllBags()
            else C:SetProfile(action-4) end
        end)
        button:EnableMouse(false); button:RegisterForClicks('LeftButtonUp')
        -- F4 is deliberately absent even under modifiers. Profile 3 uses F11.
        if index~=4 then
            SetOverrideBindingClick(self.gate,true,'ALT-CTRL-SHIFT-F'..index,button:GetName(),'LeftButton')
        end
    end
    self.events = CreateFrame('Frame')
    self.events:RegisterEvent('PLAYER_REGEN_ENABLED')
    self.events:SetScript('OnEvent',function()
        if C.pending then C:ActivateEnabledAddon() end
    end)
    self.initialized = true
end
