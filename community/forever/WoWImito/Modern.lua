-- Forever adapters for the shared touch presentation. Ordinary addon APIs only.
local E, F = WoWImito, WoWImitoForever
E.forever = true

-- The native modern exit flow already saves settings and terminates correctly.
function E:InstallQuitTimeout() end
function E.Mobile:RefreshCursorMode() self.hardwareCursor = true end
function E.Mobile:ShowAddons()
    if InCombatLockdown() then E:Message("AddOn changes are available out of combat."); return end
    C_AddOns.LoadAddOn("Blizzard_AddOnList")
    if AddonList then ToggleFrame(AddonList) end
end
function E.Mobile:ShowProfessions() ToggleProfessionsBook() end

-- Forever applies the layout live. Keep Save inside the ordinary addon API:
-- Reload is restricted by this client, even from an addon button click.
-- SavedVariables persist through the native logout/exit flow.
function E.LayoutEditor:Save()
    if not self.editing or InCombatLockdown() then return end
    self:Finish(true,true)
    local tutorial = E.TouchTutorial
    if tutorial and tutorial.BeforeSaveReload then
        tutorial:BeforeSaveReload()
        local saved = tutorial:Saved()
        saved.resumeAfterSave = nil
        if tutorial.visible and not tutorial.prompt and saved.step ~= tutorial.index then
            tutorial.index = saved.step
            tutorial:ShowStep()
        end
    end
end
local openLayout = E.LayoutEditor.Open
function E.LayoutEditor:Open(...)
    openLayout(self, ...)
    if self.toolbar and self.toolbar.guideSave then E:Text(self.toolbar.guideSave,"Save") end
end

-- Forever's IM chat input is a UIParent child, so hiding the chat window
-- alone leaves its border and click target over the joystick.
local function hideChatInputs(ui)
    if ui.chatOpen then return end
    for frame in pairs(ui.chatFrames or {}) do
        if frame.editBox and not frame.editBox:HasFocus() then frame.editBox:Hide() end
    end
end
local closeChat, layoutChat = E.UI.CloseChat, E.UI.LayoutChat
function E.UI:CloseChat() closeChat(self); hideChatInputs(self) end
function E.UI:LayoutChat() layoutChat(self); hideChatInputs(self) end

local installBags = E.Inventory.InstallNativeButtons
function E.Inventory:InstallNativeButtons()
    installBags(self)
    if not F.bagHook and ContainerFrameItemButtonMixin then
        F.bagHook = true
        hooksecurefunc(ContainerFrameItemButtonMixin, "Initialize", function(button)
            if E.touchUI then E.Inventory:InstallBagButton(button) end
        end)
    end
    if ContainerFrameUtil_EnumerateContainerFrames then
        for _, frame in ContainerFrameUtil_EnumerateContainerFrames() do
            for _, button in frame:EnumerateItems() do self:InstallBagButton(button) end
        end
    end
end

local layoutHUD = E.UI.LayoutNativeHUD
function E.UI:LayoutNativeHUD()
    layoutHUD(self)
    if Minimap and MinimapCluster and not E:UserMoved(MinimapCluster) then
        -- Modern minimap starts substantially larger than Wrath's. Leave the
        -- same space below it for the touch objectives viewport.
        -- A square map must fit above the tracker on wide phones as well as
        -- tablets; scaling only by width made it overlap the objectives.
        local width = 230 * math.min(UIParent:GetWidth() / 1672, UIParent:GetHeight() / 941)
        MinimapCluster:SetScale(width / math.max(1, Minimap:GetWidth() * Minimap:GetScale()))
    end
    local button = QuickJoinToastButton
    if button then
        -- Retire the modern Friends HUD control just like FriendsMicroButton.
        -- A hidden parent survives native Show calls without replacing social events.
        button:SetParent(self.friendsLayout)
        button:EnableMouse(false)
    end
    -- Use the bundled menu art consistently across classic and modern clients.
    if not F.menuArt then
        F.menuArt = true
        self.menuButton.glyph:SetTexture(E.ART .. "FlatMenu.tga")
        self.menuButton.glyphHeightRatio = 1; self.menuButton.glyphOffsetX = 0
        self.menuButton.glyph:SetTexCoord(0, 1, 0, 1)
    end
end

function F.ToggleQuestLog()
    if ToggleQuestLog then ToggleQuestLog()
    elseif QuestMapFrame and QuestMapFrame.Open then QuestMapFrame:Open()
    elseif WorldMapFrame then ToggleFrame(WorldMapFrame) end
end
function F.ToggleSpellBook(book)
    if ToggleSpellBook then return ToggleSpellBook(book) end
    if PlayerSpellsUtil and PlayerSpellsUtil.ToggleSpellBookFrame then
        return PlayerSpellsUtil.ToggleSpellBookFrame()
    end
    if PlayerSpellsFrame then ToggleFrame(PlayerSpellsFrame) end
end
function E.Actions:GetSpellbookFrame() return PlayerSpellsFrame or SpellBookFrame end

local function attachSpellSelector(item)
    if not E.touchUI or not E.Actions.initialized or InCombatLockdown() or not item.Button then return end
    if item.imitoSelector then
        item.imitoSelector:SetShown(E.state.editMode and item.slotIndex ~= nil)
        return
    end
    local button = F.CreateFrame("Button", nil, item.Button, "SecureHandlerBaseTemplate")
    button:SetAllPoints(item.Button)
    button:SetFrameLevel(item.Button:GetFrameLevel() + 2)
    button:RegisterForClicks("LeftButtonUp")
    button:RegisterForDrag("LeftButton")
    local function selectSpell()
        if not E.state.editMode or InCombatLockdown() or not item.slotIndex then return end
        if item.isUnlearned or C_SpellBook.IsSpellBookItemPassive(item.slotIndex, item.spellBank) then
            E:Message("Choose a learned, active spell.")
            return
        end
        C_SpellBook.PickupSpellBookItem(item.slotIndex, item.spellBank)
    end
    button:SetScript("OnClick", selectSpell)
    button:SetScript("OnDragStart", selectSpell)
    button:SetScript("OnEnter", function() item:OnIconEnter() end)
    button:SetScript("OnLeave", function() item:OnIconLeave() end)
    button:SetShown(E.state.editMode and item.slotIndex ~= nil)
    item.imitoSelector = button
    button.imitoSpellItem = item
    local selectors = E.Actions.spellSelectors
    selectors[#selectors + 1] = button
    E.Actions.header:SetFrameRef("selector"..#selectors, button)
    E.Actions.header:SetAttribute("selectors", #selectors)
end
function E.Actions:InstallCustomSpellbookSelectors()
    if not SpellBookItemMixin or not self.initialized then return end
    if not F.spellHook then
        F.spellHook = true
        hooksecurefunc(SpellBookItemMixin, "Init", attachSpellSelector)
    end
    local function visit(frame, depth)
        if not frame or (frame.IsForbidden and frame:IsForbidden()) or depth > 8 or not frame.GetChildren then return end
        if frame.slotIndex and frame.Button and frame.OnIconEnter then attachSpellSelector(frame) end
        for _, child in ipairs({frame:GetChildren()}) do visit(child, depth + 1) end
    end
    visit(PlayerSpellsFrame, 0)
end
function F.LearnedSpellButton()
    for _, button in ipairs(E.Actions.spellSelectors or {}) do
        local item = button.imitoSpellItem
        if button:IsVisible() and item and item.slotIndex and not item.isUnlearned and
                not C_SpellBook.IsSpellBookItemPassive(item.slotIndex, item.spellBank) then return button end
    end
end
function F.BagItem(usable)
    for _, frame in ContainerFrameUtil_EnumerateContainerFrames() do
        if frame:IsVisible() then
            for _, button in frame:EnumerateItems() do
                local bag = button:GetBagID()
                local link = bag >= 0 and bag <= 4 and C_Container.GetContainerItemLink(bag, button:GetID())
                if button:IsVisible() and link and (not usable or F.GetItemSpell(link)) then return button end
            end
        end
    end
end

local modernWindows = {"SettingsPanel", "WorldMapFrame", "PlayerSpellsFrame", "ClassTalentFrame", "ProfessionsFrame",
    "ProfessionsBookFrame", "AuctionHouseFrame", "ContainerFrameCombinedBags", "QuestMapFrame",
    "AddonList", "EditModeManagerFrame", "CollectionsJournal", "EncounterJournal", "LFGParentFrame",
    "PVEFrame", "CommunitiesFrame", "SocialUIFrame", "LegacySystemFrame", "HousingDashboardFrame"}
-- StoreFrame belongs to Blizzard's forbidden UI. Its native micro-button remains
-- accessible from our menu, but addons must never inspect or resize that frame.
for _, name in ipairs(modernWindows) do table.insert(E.NativeWindowNames, name) end
local modernParents = {}
for _, name in ipairs(modernWindows) do modernParents[name] = true end
local layoutPanel = E.NPC.LayoutPanel
function E.NPC:LayoutPanel(frame)
    if not frame or frame.IsForbidden and frame:IsForbidden() then return end
    local parent = frame and frame.GetParent and frame:GetParent()
    while parent and parent ~= UIParent do
        if parent.IsForbidden and parent:IsForbidden() then return end
        if parent.GetName and modernParents[parent:GetName()] then return end
        parent = parent.GetParent and parent:GetParent()
    end
    local settings = frame and frame.GetName and frame:GetName() == "SettingsPanel"
    local resize = settings and E.touchUI and not InCombatLockdown() and not E:UserMoved(frame)
    -- The native 724-unit panel limits every control to a small scale on phones.
    -- Its two ScrollBoxes adapt to a shorter viewport; fit the complete window
    -- afterwards, so text and hit targets grow without cropping Apply/Close.
    if resize then frame:SetHeight(600) end
    layoutPanel(self, frame)
    if resize then
        frame:ClearAllPoints()
        frame:SetPoint("CENTER", UIParent, "CENTER", 0, 0)
    end
end
local inventoryWindow = E.IsInventoryWindow
function E:IsInventoryWindow(name)
    return name == "ContainerFrameCombinedBags" or inventoryWindow(self, name)
end

-- Keep action-bar paging in Blizzard's secure native buttons. Resolve its
-- action attribute in the secure click instead of chaining legacy /click macros.
local old = 'self:SetAttribute("macrotext", "/click "..delegate:GetName().." LeftButton")\n            self:SetAttribute("type", "macro")'
E.Actions.secureAction = E.Actions.secureAction:gsub(old:gsub("(%W)", "%%%1"),
    [[local id = delegate:GetID()
      local action = delegate:GetAttribute("action") or 1
      if id > 0 then
          local frame = delegate
          local page = frame:GetAttribute("actionpage")
          -- Blizzard resolves button.bar before GetParent(). The intervening
          -- visual container does not opt into action-page inheritance.
          local bar = owner:GetFrameRef(family..slot.."pageowner")
          while not page and (frame:GetAttribute("useparent-actionpage") or frame:GetAttribute("useparent*")) do
              frame = bar or frame:GetParent()
              bar = nil
              if not frame or (combat and not frame:IsProtected()) then break end
              page = frame:GetAttribute("actionpage")
          end
          page = page or owner:GetAttribute(family..slot.."fixedpage") or GetActionBarPage()
          action = id + (page - 1) * 12
      end
      self:SetAttribute("action", action)
      self:SetAttribute("type", "action")]])

-- Restricted frame handles cannot read the ordinary Lua .bar field. Capture
-- that native reference on our own secure header outside combat; the click
-- still reads the bar's live page, including native page changes.
local initializeActions = E.Actions.Initialize
local boundButtons, boundBars = {}, {}
function F.BindActionPageOwners(header)
    if not header or InCombatLockdown() then return end
    for family, prefix in pairs(E.Actions.nativeFamilies) do
        for slot = 1, (family == "vehicle" and 6 or 12) do
            local key = family..slot
            local button = _G[prefix..slot]
            if button then
                if boundButtons[key] ~= button then
                    header:SetFrameRef(key, button)
                    boundButtons[key] = button
                end
                local bar = button.bar
                if bar and boundBars[key] ~= bar then
                    header:SetFrameRef(key.."pageowner", bar)
                    boundBars[key] = bar
                end
                if bar and (family == "bottomLeft" or family == "bottomRight") then
                    local page = bar:GetAttribute("actionpage")
                    if page and header:GetAttribute(key.."fixedpage") ~= page then
                        header:SetAttribute(key.."fixedpage", page)
                    end
                end
            end
        end
    end
end
function E.Actions:Initialize()
    if self.initialized then return end
    initializeActions(self)
    F.BindActionPageOwners(self.header)
end

local suppress = E.Actions.SuppressNativePresentation
function E.Actions:SuppressNativePresentation()
    suppress(self)
    for _, name in ipairs({"MainActionBar", "MainMenuBar", "MicroMenu", "BagsBar", "StatusTrackingBarManager"}) do
        local frame = _G[name]
        if frame and not InCombatLockdown() then
            frame:SetAlpha(0)
            if frame.EnableMouse then frame:EnableMouse(false) end
        end
    end
    if F.SuppressHiddenPresentation then F.SuppressHiddenPresentation() end
end

-- Modern frames are often load-on-demand and use ScrollBox instead of named
-- Wrath scroll frames. Track the same real panels after each addon load.
local function adaptWindows()
    if not E.initialized or not E.touchUI or InCombatLockdown() then return end
    F.BindActionPageOwners(E.Actions.header)
    if F.ApplyPresentationSettings then F.ApplyPresentationSettings() end
    for _, name in ipairs(modernWindows) do
        local frame = _G[name]
        if frame and not (frame.IsForbidden and frame:IsForbidden()) then
            E.NPC:Track(frame)
            E.Actions:RegisterBlockingFrame(frame)
        end
    end
    E.UI:RegisterNativeBlockers()
    E.Inventory:InstallNativeButtons()
    E.Actions:InstallCustomSpellbookSelectors()
end
local layoutNativePanels = E.NPC.Layout
function E.NPC:Layout()
    layoutNativePanels(self)
    -- The shared layout knows legacy panel names. Include the modern panels
    -- when output resolution/UI scale changes, not only when first opened.
    for _, name in ipairs(modernWindows) do
        local frame = _G[name]
        if frame and not (frame.IsForbidden and frame:IsForbidden()) and frame:IsShown() then self:LayoutPanel(frame) end
    end
end
local events = CreateFrame("Frame")
-- Native HUD frames re-anchor when the player restores the interface (Alt-Z).
-- Reapply once on the next frame, after those native OnShow handlers finish.
UIParent:HookScript("OnShow", function()
    if E.initialized then E:ScheduleLayout() end
end)
events:RegisterEvent("ADDON_LOADED")
events:RegisterEvent("PLAYER_ENTERING_WORLD")
events:RegisterEvent("PLAYER_REGEN_ENABLED")
events:SetScript("OnEvent", function() C_Timer.After(0, adaptWindows) end)

-- SD is the game's account setting, exposed by the same API as Options.
-- Apply the mobile default once; subsequent player changes remain their choice.
local initialize = E.Initialize
function E:Initialize()
    initialize(self)
    if not self.initialized then return end
    F.ApplyPerformanceDefaults(self.db)
    F.ApplySDDefault(self.db)
    adaptWindows()
end
