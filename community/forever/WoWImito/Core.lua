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
-- Copyright 2026 WoW Imito author (MrAnonymz). Original Touch UI code: personal use with WoW Imito.
-- Redistribution and reuse require prior written permission, subject to applicable law and existing licenses.
-- WoW 3.3.5a / Lua 5.1. No account bindings or game CVars are saved.
WoWImito = WoWImito or {}
local E = WoWImito
E.WIDTH, E.HEIGHT = 1672, 941
E.ART = "Interface\\AddOns\\WoWImito\\Art\\"
E.state = { world = false, bank = 1, editMode = false }
E.geometry = {
    spells = {{1370,770,73}},
    items = {{1614,730,50}, {1614,840,50}, {1512,891,48}},
    bankA = {1330.000304655,905.0,36}, bankB = {1410.000304655,905.0,36},
    target = {1614,510,50}, jump = {1614,620,50},
    menu = {36.0,570.376347521,36}, chat = {36.000004406,738.019590236,46},
}
-- Equal angular steps and one radius: the five outer spells have equal gaps.
for index = 1, 5 do
    local angle = math.rad(164 + (index-1)*35)
    E.geometry.spells[index+1] = {1370+200*math.cos(angle),770+200*math.sin(angle),54}
end
-- Second five-slot arc. Keep the original six coordinates and saved actions.
for index = 7, 11 do
    local angle = math.rad(164 + (index-7)*23)
    E.geometry.spells[index] = {1370+330*math.cos(angle),770+330*math.sin(angle),54}
end

function E:Message(message)
    if self.Locale then self.Locale:Message(message)
    elseif UIErrorsFrame then UIErrorsFrame:AddMessage(message,1,.82,.35,1) end
end

function E:UserMoved(frame)
    -- An enabled minimap replacement owns its position and scale as well.
    if frame == MinimapCluster and IsAddOnLoaded("SexyMap") then return true end
    return frame and MovAny and MovAny.IsModified and MovAny:IsModified(frame:GetName())
end

function E:Point(frame, x, y, width, height)
    if self:UserMoved(frame) then return end
    local sx, sy = UIParent:GetWidth() / self.WIDTH, UIParent:GetHeight() / self.HEIGHT
    frame:ClearAllPoints()
    frame:SetPoint("TOPLEFT", UIParent, "TOPLEFT", x * sx, -y * sy)
    frame:SetWidth(width * sx)
    frame:SetHeight(height * sy)
    if frame.LayoutCircle then frame:LayoutCircle(width * sx, height * sy) end
end

function E:Control(frame, x, y, width, height)
    if self:UserMoved(frame) then return end
    local originalX,originalY=x,y
    local size = self:GetTouchScale()
    x, y = self:TouchPosition(x, y)
    width, height = width * size, height * size
    local sx, sy = UIParent:GetWidth() / self.WIDTH, UIParent:GetHeight() / self.HEIGHT
    local scale = math.min(sx, sy)
    frame:ClearAllPoints()
    frame:SetPoint("CENTER", UIParent, "TOPLEFT", x * sx, -y * sy)
    frame:SetWidth(width * scale)
    frame:SetHeight(height * scale)
    if frame.LayoutCircle then frame:LayoutCircle(width * scale, height * scale) end
    if self.LayoutEditor then self.LayoutEditor:Control(frame,originalX,originalY) end
end

function E:IsSecondSpellRowEnabled()
    return not self.db or self.db.secondSpellRow ~= false
end

function E:GetTouchScale()
    return math.max(.5, math.min(1.25, tonumber(self.db and self.db.touchScale) or 1))
end

function E:TouchPosition(x, y)
    -- Resize each whole control group about its screen corner, not its centre:
    -- the spell/item fan stays bottom-right and utilities stay bottom-left.
    -- Scaling offsets as well as dimensions keeps every gap proportional.
    local size = self:GetTouchScale()
    local edge = x > self.WIDTH / 2 and self.WIDTH or 0
    local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
    local unit=math.min(sx,sy)*size
    return edge + (x-edge)*unit/sx, self.HEIGHT+(y-self.HEIGHT)*unit/sy
end

function E:Center(frame, x, y, radius)
    self:Control(frame, x, y, radius * 2, radius * 2)
end

-- The 3.3.5 client has no texture masks. Horizontal chords clip a live icon
-- into a circle; texture paths are only changed when the actual action changes.
-- The frame covers the central bands' corners. Merge those eight bands into
-- one continuous rectangle; preserve the narrow bands at the top and bottom.
-- Geometry is computed once, independent of the phone, driver and UI scale.
local circleBands = {}
for index = 1, 9 do
    local top, bottom, chord
    if index == 5 then
        top, bottom, chord = 4/16-1/128, 12/16+1/128, 1
    else
        local row = index < 5 and index or index + 7
        top, bottom = math.max(0,(row-1)/16-1/128), math.min(1,row/16+1/128)
        local v = math.min(math.abs(top*2-1), math.abs(bottom*2-1))
        chord = math.sqrt(math.max(0,1-v*v))
    end
    circleBands[index] = {top, bottom, chord}
end
function E:CreateCircle(parent, name, radius, template, simple)
    local button = CreateFrame("Button", name, parent or UIParent, template)
    button:SetFrameStrata("LOW")
    button:SetFrameLevel(20)
    button.iconRows = {}
    for row = 1, (simple and 0 or 9) do
        button.iconRows[row] = button:CreateTexture(nil, "BACKGROUND")
    end
    button.ring = button:CreateTexture(nil, "OVERLAY")
    if simple ~= "empty" then button.ring:SetTexture(self.ART .. (simple == "target" and "FlatTarget.tga" or simple == "jump" and "FlatJump.tga" or "FlatFrame.tga")) end
    button.ring:SetAllPoints(button)
    -- The primitive texture owns the uniform frame colour.
    button.ring:SetVertexColor(1, 1, 1)
    button.count = button:CreateFontString(nil, "OVERLAY", "NumberFontNormal")
    button.count:SetPoint("BOTTOMRIGHT", button, "BOTTOMRIGHT", -7, 7)
    button.cooldownText = button:CreateFontString(nil, "OVERLAY", "GameFontNormalLarge")
    button.cooldownText:SetPoint("CENTER", button, "CENTER")
    button.label = button:CreateFontString(nil, "OVERLAY", "GameFontNormal")
    button.label:SetPoint("CENTER", button, "CENTER")
    function button:LayoutCircle(width, height)
        local size = self.iconScale or 0.87
        local inset = self.iconInset or 0.08
        local span = 1-2*inset
        local iw, ih = width * size, height * size
        for row = 1, #self.iconRows do
            -- Overlap half a source texel and extend UVs by the same amount.
            -- Extending geometry alone duplicated boundary pixels at each strip.
            local band = circleBands[row]
            local top, bottom, chord = band[1], band[2], band[3]
            local tex = self.iconRows[row]
            tex:ClearAllPoints()
            tex:SetPoint("TOP", self, "TOP", 0, -(height - ih) / 2 - top * ih)
            tex:SetWidth(iw * chord)
            tex:SetHeight(ih * (bottom-top))
            tex:SetTexCoord(0.5 - span/2 * chord, 0.5 + span/2 * chord,
                            inset + top * span, inset + bottom * span)
        end
    end
    function button:SetIcon(texture)
        if self.iconPath == texture and self.iconInitialized then return end
        self.iconInitialized, self.iconPath = true, texture
        self.iconColor = nil
        local path, empty = texture or "Interface\\Buttons\\WHITE8X8", not texture
        local first = self.iconRows[1]
        local loaded = first and first:SetTexture(path)
        -- Classic SetTexture returns nil on a missing file and leaves the old
        -- texture untouched. A modern macro icon must not turn WHITE8X8 white.
        -- Keep the requested path cached; never rewrite the player's macro.
        if first and texture and not E.forever and not loaded then
            path = "Interface\\Icons\\INV_Misc_QuestionMark"
            if not first:SetTexture(path) then
                path, empty = "Interface\\Buttons\\WHITE8X8", true
                first:SetTexture(path)
            end
        end
        self.iconFallbackEmpty = empty
        for index, row in ipairs(self.iconRows) do
            if index > 1 then row:SetTexture(path) end
            if not empty then row:SetVertexColor(1, 1, 1)
            else row:SetVertexColor(0.035, 0.04, 0.045) end
        end
    end
    function button:SetIconColor(red, green, blue)
        if not self.iconPath or self.iconFallbackEmpty then return end
        local color = self.iconColor
        if color and color[1] == red and color[2] == green and color[3] == blue then return end
        self.iconColor = {red, green, blue}
        for _, row in ipairs(self.iconRows) do row:SetVertexColor(red, green, blue) end
    end
    button:SetWidth(radius * 2)
    button:SetHeight(radius * 2)
    button:LayoutCircle(radius * 2, radius * 2)
    button:SetIcon(nil)
    return button
end

-- Native UI textures retain their alpha/texcoords; do not crop them like spells.
function E:SetControlArt(button, path, aspect)
    button.glyph = button:CreateTexture(nil, "ARTWORK")
    button.glyph:SetTexture(path)
    local original = button.LayoutCircle
    button.LayoutCircle = function(self, width, height)
        original(self, width, height)
        self.glyph:ClearAllPoints()
        self.glyph:SetPoint("CENTER", self, "CENTER", width*(self.glyphOffsetX or 0), 0)
        self.glyph:SetWidth(width * (aspect or 1))
        self.glyph:SetHeight(height*(self.glyphHeightRatio or 1))
    end
end

function E:SetUIState(state)
    local changed = false
    for key, value in pairs(state or {}) do
        if self.state[key] ~= value then changed = true end
        self.state[key] = value
    end
    if self.Actions then
        self.Actions:SetInterfaceOpen(self.state.interfaceOpen or
                                      self.state.chatOpen or self.state.textFocus)
    end
    if changed then self:UpdateBridge() end
end
E.OnUIStateChanged = E.SetUIState

function E:ScheduleLayout()
    -- UI_SCALE_CHANGED can arrive before UIParent has its new dimensions.
    -- Coalesce scale/size changes and lay out once on the following frame.
    self.layoutScheduled = true
end

function E:InstallLayoutUpdates()
    if self.layoutUpdatesInstalled then return end
    self.layoutUpdatesInstalled = true
    UIParent:HookScript("OnSizeChanged", function() self:ScheduleLayout() end)
end

function E:RequestLayout()
    if InCombatLockdown() then self.layoutPending = true; return end
    self.layoutPending = false
    if self.Actions and self.Actions.initialized then self.Actions:Layout() end
    if self.UI and self.UI.SetLayout then
        self.UI:SetLayout(UIParent:GetWidth(), UIParent:GetHeight())
    end
    if self.touchUI and self.Mobile then self.Mobile:Layout() end
    if self.ClassBars then self.ClassBars:Layout() end
    if self.Controller then self.Controller:Layout() end
    if self.LayoutEditor then self.LayoutEditor:AfterLayout() end
    if self.bridge then
        self.bridge:SetScale(UIParent:GetEffectiveScale())
        self:Point(self.bridge, 0, 933, ImitoTouchContract.BATCH_STRIP_CELLS*8, 8)
        for i, texture in ipairs(self.bridge.cells) do
            texture:ClearAllPoints()
            texture:SetPoint("TOPLEFT", self.bridge, "TOPLEFT",
                             (i - 1) * self.bridge:GetWidth() / ImitoTouchContract.BATCH_STRIP_CELLS, 0)
            texture:SetWidth(self.bridge:GetWidth() / ImitoTouchContract.BATCH_STRIP_CELLS)
            texture:SetHeight(self.bridge:GetHeight())
        end
    end
end

local function xor3(a, b)
    local result, power = 0, 1
    for _ = 1, 3 do
        if a % 2 ~= b % 2 then result = result + power end
        a, b, power = math.floor(a / 2), math.floor(b / 2), power * 2
    end
    return result
end

function E:BridgePacket(heartbeat, reuse)
    local P=ImitoTouchContract
    local s, flags = self.state, 0
    local mapOpen = WorldMapFrame and WorldMapFrame:IsVisible()
    if s.world then flags = flags + P.WORLD end
    local pad = self.Controller and self.Controller.cpActive
    local nativeTouch = not self.touchUI and not pad and self.Presentation and self.Presentation:UsesNativeTouch()
    local ring = pad and self.Controller:IsRingOpen()
    local padUI = pad and (SpellIsTargeting() or (ConsolePortOldConfig and ConsolePortOldConfig:IsVisible()) or
        (ConsolePortPopup and ConsolePortPopup:IsVisible()))
    -- UI callbacks can publish before the periodic native-window scan. Build
    -- one coherent packet from the current state, not its stale inventory hint.
    local interfaceOpen = s.interfaceOpen or s.editMode or mapOpen or padUI or
        s.menuOpen or s.chatOpen or s.textFocus
    local inventory = s.inventoryOnly and s.world and interfaceOpen and
        not (s.editMode or mapOpen or padUI or s.menuOpen or s.chatOpen or s.textFocus)
    if interfaceOpen then flags = flags + P.UI end
    if s.menuOpen then flags = flags + P.MENU end
    if s.chatOpen then flags = flags + P.CHAT end
    if s.trackerRect and not nativeTouch then flags = flags + P.TRACKER end
    if s.textFocus then flags = flags + P.TEXT_FOCUS end
    if InCombatLockdown() then flags = flags + P.COMBAT end
    if not nativeTouch and self.Actions and self.Actions:GetBank() == 2 then flags = flags + P.BANK_B end
    if mapOpen and s.world then flags = flags + P.MAP end
    if nativeTouch and s.world and not interfaceOpen then flags = flags + (s.nativeTouchZones or 0) end
    local mode = nativeTouch and P.MODE_NATIVE_MOVEMENT or ring and P.MODE_CONTROLLER_RING or
        pad and P.MODE_CONTROLLER or inventory and P.MODE_INVENTORY or P.MODE_TOUCH
    local c = {P.MAGIC_FIRST, P.MAGIC_SECOND, mode, flags % 8, math.floor(flags / 8) % 8,
               math.floor(flags / 64) % 8, heartbeat % 8, math.floor(heartbeat / 8) % 8}
    local check = P.BASE_CHECKSUM
    for i = 3, 8 do check = xor3(check, c[i]) end
    c[9] = check
    if reuse then
        -- Safety flags above are always live. The extension is held for the
        -- sampling interval, so do not remeasure geometry only to discard it.
        for i=10,23 do c[i]=reuse[i] end
        return self.LayoutEditor and self.LayoutEditor:AppendBatch(c,reuse) or c
    end
    local rect, multiline
    if s.textFocus and self.Mobile then rect, multiline = self.Mobile:EditorRect() end
    c[10] = rect and (multiline and P.EXT_MULTILINE or P.EXT_EDITOR) or P.EXT_TUTORIAL
    if not rect then
        rect = self.Titan and self.Titan:BatteryRect()
        c[10] = rect and P.EXT_BATTERY or P.EXT_TUTORIAL
    end
    local diagnostic
    if not s.textFocus and self.Diagnostics then
        local kind, values = self.Diagnostics:Packet(heartbeat)
        if kind then c[10], diagnostic = kind, values end
        if self.LayoutEditor then self.LayoutEditor:RememberDiagnostic(kind,values) end
    end
    -- Reuse the existing extension pixels/readback, never add another poll.
    local needsHeader=self.LayoutEditor and self.LayoutEditor:NeedsHeader()
    local priority=not s.textFocus and self.LayoutEditor and self.LayoutEditor:BridgePriority()
    if priority==-3 then
        local kind,values=self.LayoutEditor:TakeDiagnostic()
        if kind then c[10],diagnostic=kind,values end
    end
    if not s.textFocus and (needsHeader or priority==0 or (priority==nil and heartbeat % 2 == 0)) then
        c[10], diagnostic = P.EXT_LAYOUT, {math.floor(self:GetTouchScale()*100+.5), self.Actions and self.Actions:GetBank() or 1,
            (P.HEADER_WALK+P.HEADER_XP) + (self.LayoutEditor and self.LayoutEditor:HasSheath() and P.HEADER_SHEATH or 0) + (self.LayoutEditor and self.LayoutEditor:HasMap() and P.HEADER_MAP or 0) + (self.TouchTutorial and self.TouchTutorial.visible and P.HEADER_TUTORIAL or 0) + (self.db.fourWayMovement and P.HEADER_FOUR_WAY or 0) + (self:IsSecondSpellRowEnabled() and P.HEADER_EXPANDED or 0) + (self.LayoutEditor and self.LayoutEditor.editing and P.PREVIEW_LAYOUT or self.sizeDialog and self.sizeDialog:IsShown() and P.PREVIEW_SIZE or P.PREVIEW_NONE),
            self.LayoutEditor and self.LayoutEditor:Revision() or 0}
    elseif not s.textFocus and (priority==-1 or (priority==nil and heartbeat % 4 == 3)) and self.TouchTutorial and self.TouchTutorial:Rect() then
        c[10],diagnostic,rect=P.EXT_TUTORIAL,nil,self.TouchTutorial:Rect()
    elseif not s.textFocus and self.LayoutEditor and ((priority and priority~=-3) or (priority==nil and heartbeat % 10 ~= 3)) then
        local layout=self.LayoutEditor:Packet(priority and priority>0 and priority or nil)
        if layout then c[10],diagnostic=P.EXT_CONTROL,layout end
    end
    if c[10]==P.EXT_LAYOUT and self.LayoutEditor then self.LayoutEditor:HeaderPublished(diagnostic[4]) end
    for i = 1, 4 do
        local digits = 3
        local value = diagnostic and diagnostic[i] or rect and math.floor(rect[i] * P.RECT_DENOMINATOR + 0.5) or 0
        value = math.max(0, math.min(8 ^ digits - 1, value))
        for _ = 1, digits do
            c[#c + 1] = value % 8
            value = math.floor(value / 8)
        end
    end
    check = P.EXTENSION_CHECKSUM
    for i = 10, 22 do check = xor3(check, c[i]) end
    c[23] = check
    return self.LayoutEditor and self.LayoutEditor:AppendBatch(c,reuse) or c
end

function E:UpdateBridge()
    if not self.bridge then return end
    if not self.state.world then self.bridgePacketCache=nil;self.bridge:Hide(); return end
    self.bridge:Show()
    -- Android observes the final rendered strip at 5 Hz. UI callbacks and the
    -- tutorial may publish several times between frames; advancing each call
    -- silently consumed the header or one movement coordinate before rendering.
    -- Retain extension data for a sampling interval, but refresh safety flags
    -- on every call so menus, text focus and world exit still release input.
    local now=GetTime()
    local reuse=self.bridgePacketCache and now>=self.bridgePacketAt and now-self.bridgePacketAt<.199
    if not reuse then self.heartbeat = ((self.heartbeat or 0) + 1) % 64 end
    local packet = self:BridgePacket(self.heartbeat,reuse and self.bridgePacketCache)
    if not reuse then self.bridgePacketCache=packet;self.bridgePacketAt=now end
    for i, value in ipairs(packet) do
        local cell = self.bridge.cells[i]
        if cell.imitoValue ~= value then
            cell.imitoValue = value
            cell:SetVertexColor(value % 2, math.floor(value / 2) % 2,
                            math.floor(value / 4) % 2, 1)
        end
    end
end

function E:InstallQuitTimeout()
    if self.quitTimeoutInstalled then return end
    local quit = StaticPopupDialogs and StaticPopupDialogs.QUIT
    if not quit or type(ForceQuit) ~= "function" then return end
    -- The native 20-second logout can block before Lua gets its final update.
    -- Finish the visible countdown one second earlier, while the game can
    -- still execute the working "Exit now" path. No process is killed by Android.
    quit.timeout = 19
    local originalCancel = quit.OnCancel
    quit.OnCancel = function(dialog, data, reason)
        -- Complete only an expired QUIT dialog. Cancel, Escape and the separate
        -- character logout (CAMP) retain the original game behavior.
        if reason == "timeout" and dialog.which == "QUIT" and dialog.timeleft == 0 then
            ForceQuit()
            return
        end
        if originalCancel then return originalCancel(dialog, data, reason) end
    end
    self.quitTimeoutInstalled = true
end

function E:InitializeItemBanks()
    local legacy = type(self.db.items) == "table" and self.db.items or {}
    local banks = type(self.db.itemBanks) == "table" and self.db.itemBanks or {}
    for bank = 1, 3 do
        if type(banks[bank]) ~= "table" then
            -- Old quick slots worked in both spell banks. Preserve that on
            -- upgrade, with independent tables for subsequent assignments.
            banks[bank] = bank == 3 and {} or {legacy[1], legacy[2], legacy[3]}
        end
    end
    self.db.itemBanks, self.db.items = banks, nil
end

function E:Initialize()
    if self.initialized then return end
    if InCombatLockdown() then self.initializePending = true; return end
    self.initializePending = false
    self:InstallQuitTimeout()
    local fresh = type(WoWImitoDB) ~= "table"
    WoWImitoDB = fresh and {secondSpellRow = true} or WoWImitoDB
    self.db = WoWImitoDB
    self:InitializeItemBanks()
    if not self.db.manualTouchCamera then
        SetCVar("cameraSmoothStyle", "0")
        self.db.manualTouchCamera = true
    end
    if self.Diagnostics then self.Diagnostics:Initialize() end
    if self.Presentation then self.Presentation:Initialize() end
    self.touchUI = self.TouchUIRequested == true
    if self.touchUI then
        self.Actions:Initialize()
        if self.Inventory then self.Inventory:InstallNativeButtons() end
        if self.UI then self.UI:Initialize(self) end
        if self.Mobile then self.Mobile:Initialize() end
    else
        self.Input:Initialize()
    end
    if self.Controller then self.Controller:Initialize() end
    if self.Video then self.Video:Initialize() end
    self.bridge = CreateFrame("Frame", "WoWImitoStateStrip", UIParent)
    self.bridge:SetParent(nil)
    self.bridge:SetScale(UIParent:GetEffectiveScale())
    self.bridge:SetFrameStrata("TOOLTIP")
    self.bridge:SetFrameLevel(1000)
    self.bridge:EnableMouse(false)
    self.bridge.cells = {}
    for i = 1, ImitoTouchContract.BATCH_STRIP_CELLS do
        self.bridge.cells[i] = self.bridge:CreateTexture(nil, "OVERLAY")
        self.bridge.cells[i]:SetTexture(1,1,1,1)
        self.bridge.cells[i]:SetBlendMode("DISABLE")
    end
    self.initialized = true
    self:InstallLayoutUpdates()
    self:RequestLayout()
    self:UpdateBridge()
end

local events = CreateFrame("Frame")
E.events = events
for _, event in ipairs({"PLAYER_LOGIN", "PLAYER_ENTERING_WORLD", "PLAYER_LEAVING_WORLD",
                        "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "UI_SCALE_CHANGED",
                        "DISPLAY_SIZE_CHANGED", "ADDON_LOADED", "CVAR_UPDATE"}) do events:RegisterEvent(event) end
events:SetScript("OnEvent", function(_, event, name)
    if event == "ADDON_LOADED" and E.Diagnostics then E.Diagnostics:Loaded(name) end
    if event == "ADDON_LOADED" and E.touchUI and E.Actions and E.Actions.initialized and E.Actions.InstallMacroEditor then E.Actions:InstallMacroEditor() end
    if event == "PLAYER_LOGIN" then E:Initialize()
    elseif event == "PLAYER_ENTERING_WORLD" then
        E.state.world = true
        E:Initialize()
        if E.PinnedChat then E.PinnedChat:OnFirstWorldEntry() end
        if E.Video then E.Video:EnteredWorld() end
    elseif event == "PLAYER_LEAVING_WORLD" then E.state.world = false; E:UpdateBridge()
    elseif event == "PLAYER_REGEN_ENABLED" then
        if E.initializePending then E:Initialize() end
        if E.Actions and E.Actions.initialized then E.Actions:AfterCombat() end
        if E.layoutPending then E:RequestLayout() end
    elseif event == "PLAYER_REGEN_DISABLED" then
        if E.Actions and E.Actions.initialized then E.Actions:CombatStarted() end
    elseif event == "CVAR_UPDATE" then
        if type(name) == "string" and name:lower() == "gxcursor" and E.Mobile then
            E.Mobile:RefreshCursorMode()
        end
    elseif E.initialized then
        if event == "DISPLAY_SIZE_CHANGED" and E.Mobile then E.Mobile:RefreshCursorMode() end
        E:ScheduleLayout()
    end
end)
local timer = 0
events:SetScript("OnUpdate", function(_, elapsed)
    if not E.initialized then return end
    if E.layoutScheduled then
        E.layoutScheduled = false
        E:RequestLayout()
    end
    timer = timer + elapsed
    local refresh = timer >= 0.2
    if refresh then
        timer = timer % 0.2
        if E.UI and E.UI.GetStatus then E:SetUIState(E.UI:GetStatus()) end
        -- A failing cursor, cooldown or display hook must not interrupt the
        -- combat and modal state that owns the player's held touch input.
        E:UpdateBridge()
    end
    if E.Diagnostics then E.Diagnostics:Update(elapsed) end
    if E.Mobile then E.Mobile:UpdateCursor() end
    if E.Controller and not E.Controller.startupChecked then E.Controller:UpdateStartup(elapsed) end
    if refresh then E.Actions:Refresh() end
end)
