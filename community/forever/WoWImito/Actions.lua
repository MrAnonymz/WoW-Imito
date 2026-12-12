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
local E = WoWImito
local A = { spells = {}, items = {}, blocking = {}, pendingBlocking = {} }
E.Actions = A

-- Executed by Blizzard's restricted secure handler, including during combat.
-- Both rows on each bank delegate to consecutive buttons on one native bar.
A.secureAction = [[
    local editing = owner:GetAttribute("editing")
    local blocked = false
    local combat = SecureCmdOptionParse("[combat]1;0") == "1"
    for i = 1, owner:GetAttribute("blockcount") or 0 do
        local frame = owner:GetFrameRef("block"..i)
        if frame and (not combat or frame:IsProtected()) and frame:IsVisible() then blocked = true end
    end
    if editing or blocked then
        self:SetAttribute("type", nil)
    elseif self:GetAttribute("kind") == "item" then
        local vehicle = owner:GetFrameRef("vehicle")
        local bank = vehicle and (not combat or vehicle:IsProtected()) and vehicle:IsShown() and 1 or owner:GetAttribute("bank")
        self:SetAttribute("item", self:GetAttribute("bankitem" .. (bank or 1)))
        self:SetAttribute("type", "item")
    elseif self:GetAttribute("kind") == "target" then
        self:SetAttribute("type", "macro")
    else
        local slot = self:GetAttribute("physicalslot")
        local family = "normal"
        local vehicle = owner:GetFrameRef("vehicle")
        local bonus = owner:GetFrameRef("bonus")
        if vehicle and (not combat or vehicle:IsProtected()) and vehicle:IsShown() then
            family = "vehicle"
        elseif owner:GetAttribute("bank") == 2 then family = "bottomLeft"
        elseif owner:GetAttribute("bank") == 3 then family = "bottomRight"
        elseif bonus and (not combat or bonus:IsProtected()) and bonus:IsShown() then family = "bonus"
        end
        local delegate = owner:GetFrameRef(family..slot)
        if delegate then
            -- A 3.3.5 restricted frame handle is not an ordinary frame table;
            -- assigning it to clickbutton would not provide a :Click method.
            self:SetAttribute("macrotext", "/click "..delegate:GetName().." LeftButton")
            self:SetAttribute("type", "macro")
        else
            self:SetAttribute("type", nil)
        end
    end
]]
A.secureBank = [[
    local header = self:GetFrameRef("header")
    local vehicle = header:GetFrameRef("vehicle")
    local combat = SecureCmdOptionParse("[combat]1;0") == "1"
    if not vehicle or (combat and not vehicle:IsProtected()) or not vehicle:IsShown() then
        local bank = self:GetAttribute("bank")
        if not bank then bank = (header:GetAttribute("bank") or 1) % 3 + 1 end
        header:SetAttribute("bank", bank)
        control:CallMethod("BankChanged", bank)
    end
]]

function A:GetBank()
    if VehicleMenuBar and VehicleMenuBar:IsShown() then return 1 end
    return self.header and self.header:GetAttribute("bank") or 1
end

function A:GetItems(bank)
    bank = bank or self:GetBank()
    return E.db.itemBanks[(bank == 2 or bank == 3) and bank or 1]
end

function A:GetNativeButton(slot, bank)
    bank = bank or self:GetBank()
    if VehicleMenuBar and VehicleMenuBar:IsShown() then
        return _G["VehicleMenuBarActionButton" .. slot]
    end
    if bank == 2 then return _G["MultiBarBottomLeftButton" .. slot] end
    if bank == 3 then return _G["MultiBarBottomRightButton" .. slot] end
    if BonusActionBarFrame and BonusActionBarFrame:IsShown() then
        return _G["BonusActionButton" .. slot]
    end
    return _G["ActionButton" .. slot]
end

function A:GetAction(slot, bank)
    local native = self:GetNativeButton(slot, bank)
    if not native then return nil end
    if ActionButton_CalculateAction then return ActionButton_CalculateAction(native) end
    return native.action
end

function A:RegisterBlockingFrame(frame)
    if not frame or (frame.IsForbidden and frame:IsForbidden()) then return end
    if E.KeepsGameplayControls and E:KeepsGameplayControls(frame:GetName()) then return end
    if self.blocking[frame] then return end
    if not self.header or InCombatLockdown() then self.pendingBlocking[frame] = true; return end
    self.blocking[frame] = true
    self.blockcount = (self.blockcount or 0) + 1
    self.header:SetFrameRef("block" .. self.blockcount, frame)
    self.header:SetAttribute("blockcount", self.blockcount)
    self.pendingBlocking[frame] = nil
end

function A:IsBlocked()
    for frame in pairs(self.blocking) do
        if not (frame.IsForbidden and frame:IsForbidden()) then
            local shown = frame:IsVisible()
            if (issecretvalue and issecretvalue(shown)) or shown then return true end
        end
    end
    return false
end

function A:BankChanged(bank)
    E.state.bank = bank
    E.db.bank = bank
    self.selected = nil
    self:Refresh()
    E:UpdateBridge()
end

function A:SetInterfaceOpen(open)
    self.interfaceOpen = not not open
    if not self.initialized then return end
    -- The secure controller gate owns visibility in this presentation. Native
    -- window changes must not resurrect touch blockers above ConsolePort.
    if E.Controller and E.Controller.cpActive then return end
    -- Native panels are above LOW-strata proxies. Secure PreClick also checks
    -- their live visibility, so invisible controls cannot cast through a panel.
    local block = open and not E.state.editMode and not E.state.inventoryOnly
    local preview = (E.sizeDialog and E.sizeDialog:IsShown()) or (E.LayoutEditor and E.LayoutEditor.editing)
    local hide = block and not preview
    if self.presentationHidden == not not hide and self.presentationBlocked == not not block then return end
    self.presentationHidden = not not hide
    self.presentationBlocked = not not block
    local alpha = hide and 0 or 1
    for _, button in ipairs(self.spells) do button:SetAlpha(alpha) end
    for _, button in ipairs(self.items) do button:SetAlpha(alpha) end
    for _, button in ipairs({self.bankA, self.bankB, self.bankC, self.target, self.jump}) do
        button:SetAlpha(alpha)
    end
    if self.bankPill then self.bankPill:SetAlpha(alpha) end
    -- These independent, unprotected LOW-strata frames can consume mouse
    -- clicks during combat without changing protected attributes/visibility.
    -- Native windows remain above them. Android suppresses action keys in UI.
    for i, blocker in ipairs(self.mouseBlockers or {}) do
        if block and (i <= 6 or i > #self.spells or E:IsSecondSpellRowEnabled()) then blocker:Show() else blocker:Hide() end
    end
end

function A:CanEdit()
    if InCombatLockdown() then E:Message("Controls cannot be changed during combat."); return false end
    return true
end

function A:AssignCursorToSpell(slot)
    if not self:CanEdit() or not E.state.editMode then return false end
    if VehicleMenuBar and VehicleMenuBar:IsShown() then
        E:Message("Vehicle actions are supplied by the game."); return false
    end
    local kind = GetCursorInfo()
    if kind ~= "spell" and kind ~= "macro" and kind ~= "companion" then E:Message("Select a spell or macro first."); return false end
    local action = self:GetAction(slot)
    if not action then return false end
    PlaceAction(action)
    self.selected = { kind = "spell", slot = slot }
    self:Refresh()
    if E.TouchTutorial and GetActionInfo(action)==kind then E.TouchTutorial:Notify(kind,slot) end
    return true
end

local function cursorItemID()
    local kind, id, link = GetCursorInfo()
    if kind ~= "item" then return nil end
    return tonumber(id) or tonumber(string.match(tostring(link or id), "item:(%d+)"))
end

function A:AssignCursorToItem(slot)
    if not self:CanEdit() or not E.state.editMode then return false end
    local id = cursorItemID()
    if not id or not GetItemSpell(id) then
        E:Message("Select a usable item from your bags (for example food or a potion).")
        return false
    end
    if GetItemCount(id, false) < 1 then E:Message("This item is not in your bags."); return false end
    local source = self.draggedItemSlot
    local sourceBank = self.draggedItemBank
    local sourceItems = self:GetItems(sourceBank)
    if source and (self.draggedItemID ~= id or sourceItems[source] ~= id) then source = nil end
    local items = self:GetItems()
    local previous = items[slot]
    items[slot] = id
    if source and (source ~= slot or sourceBank ~= self:GetBank()) then
        sourceItems[source] = previous
        self:ApplyItem(source)
    end
    self.draggedItemSlot, self.draggedItemID, self.draggedItemBank = nil, nil, nil
    self:ApplyItem(slot)
    ClearCursor() -- Releases the bag cursor; no bag location is stored or moved.
    self.selected = { kind = "item", slot = slot }
    self:Refresh()
    if E.TouchTutorial then E.TouchTutorial:Notify("item",slot) end
    return true
end

function A:ApplyItem(slot)
    for bank = 1, 3 do
        local items = self:GetItems(bank)
        local id = tonumber(items[slot])
        if not id or id < 1 or id ~= math.floor(id) then id = nil end
        items[slot] = id
        -- Populate both secure attributes out of combat. The restricted
        -- PreClick selects one during combat without an insecure mutation.
        -- item1/item2 are reserved by Blizzard for left/right mouse buttons.
        self.items[slot]:SetAttribute("bankitem" .. bank, id and ("item:" .. id) or nil)
    end
    local id = self:GetItems()[slot]
    self.items[slot]:SetAttribute("item", id and ("item:" .. id) or nil)
end

function A:AssignItemID(slot, id, bank)
    if not self:CanEdit() or slot < 1 or slot > 3 or slot ~= math.floor(slot) then return false end
    if bank ~= nil and bank ~= 1 and bank ~= 2 and bank ~= 3 then return false end
    if not id or not GetItemSpell(id) or GetItemCount(id, false) < 1 then
        E:Message("Choose a usable item that is in your bags."); return false
    end
    self:GetItems(bank)[slot] = id
    self:ApplyItem(slot)
    self:Refresh()
    if E.TouchTutorial then E.TouchTutorial:Notify("item",slot) end
    return true
end

function A:ClearItem(slot)
    if not self:CanEdit() then return false end
    self:GetItems()[slot] = nil
    self:ApplyItem(slot)
    self:Refresh()
    return true
end

function A:ClearSelected()
    if not self:CanEdit() or not E.state.editMode or not self.selected then return end
    if self.selected.kind == "item" then self:ClearItem(self.selected.slot)
    elseif not (VehicleMenuBar and VehicleMenuBar:IsShown()) then
        -- Clearing is an explicit editor operation. Never clear a user's
        -- unrelated cursor object or silently overwrite another saved action.
        if GetCursorInfo() then E:Message("Place or cancel the held object first."); return end
        PickupAction(self:GetAction(self.selected.slot))
        ClearCursor()
        if E.TouchTutorial and not HasAction(self:GetAction(self.selected.slot)) then E.TouchTutorial:Notify("clear") end
    end
    self:Refresh()
end

function A:CombatStarted()
    E.state.editMode = false
    self.selected, self.draggedItemSlot, self.draggedItemID, self.draggedItemBank = nil, nil, nil, nil
    if self.editor then self.editor:Hide() end
    self:SetInterfaceOpen(self.interfaceOpen)
    E:UpdateBridge()
end

function A:SetEditMode(enabled,keepCursor)
    if not self:CanEdit() then return false end
    enabled = not not enabled
    E.state.editMode = enabled
    self.header:SetAttribute("editing", enabled)
    self.selected, self.draggedItemSlot, self.draggedItemID, self.draggedItemBank = nil, nil, nil, nil
    self:InstallCustomSpellbookSelectors()
    for _, overlay in ipairs(self.spellSelectors or {}) do
        if enabled then overlay:Show() else overlay:Hide() end
    end
    if enabled then
        if not (MacroPopupFrame and MacroPopupFrame:IsShown()) then self.editor:Show() end
    else
        self.editor:Hide()
        if not keepCursor then ClearCursor() end
    end
    self:SetInterfaceOpen(self.interfaceOpen)
    self:Refresh()
    E:UpdateBridge()
    return true
end

function A:GetSpellbookFrame()
    return AscensionSpellbookFrame or SpellBookFrame
end

local function openSpellbook()
    local book = A:GetSpellbookFrame()
    if not book or not book:IsShown() then WoWImitoForever.ToggleSpellBook(BOOKTYPE_SPELL) end
end

function A:InstallCustomSpellbookSelectors()
    local book = AscensionSpellbookFrame
    if not book or not book.Content or not self.spellSelectors then return end
    self:RegisterBlockingFrame(book)
    -- CoA replaces the stock book. Its live spell/bookType fields already
    -- resolve filtered pages and ranks; SpellBook_GetSpellID is a no-op there.
    for _, key in ipairs({"Spells", "PetSpells"}) do
        local pane = book.Content[key]
        for i = 1, 12 do
            local native = pane and pane["SpellButton" .. i]
            if native and not native.imitoPickup then
                local overlay = CreateFrame("Button", nil, native, "SecureHandlerBaseTemplate")
                native.imitoPickup = overlay
                overlay:SetAllPoints(native)
                overlay:SetFrameLevel(native:GetFrameLevel() + 2)
                overlay:RegisterForClicks("LeftButtonUp")
                overlay.imitoCanPick = function()
                    return native.spell and native.bookType and not native.isPassive
                end
                local function selectSpell()
                    if not E.state.editMode or InCombatLockdown() then return end
                    if overlay.imitoCanPick() then PickupSpell(native.spell, native.bookType)
                    else E:Message("Choose a learned, active spell.") end
                end
                overlay:SetScript("OnClick", selectSpell)
                overlay:RegisterForDrag("LeftButton")
                overlay:SetScript("OnDragStart", selectSpell)
                overlay:SetScript("OnEnter", function() if native.OnEnter then native:OnEnter() end end)
                overlay:SetScript("OnLeave", function() GameTooltip:Hide() end)
                overlay:Hide()
                self.spellSelectors[#self.spellSelectors + 1] = overlay
                self.header:SetFrameRef("selector" .. #self.spellSelectors, overlay)
            end
        end
    end
    self.header:SetAttribute("selectors", #self.spellSelectors)
end

function A:ClickSlot(kind, slot)
    if InCombatLockdown() then return end
    if kind == "spell" and not self:GetNativeButton(slot) then return end
    if E.state.editMode then
        if GetCursorInfo() then
            if kind == "spell" then self:AssignCursorToSpell(slot) else self:AssignCursorToItem(slot) end
        else
            self.selected = {kind = kind, slot = slot}
            self:Refresh()
        end
    elseif not self:IsBlocked() then
        local empty = kind == "item" and not self:GetItems()[slot] or
                      kind == "spell" and not HasAction(self:GetAction(slot))
        if empty and self:SetEditMode(true) then
            if kind == "spell" then openSpellbook() else OpenAllBags() end
        end
    end
end

local function tooltip(button)
    if not GameTooltip then return end
    GameTooltip:SetOwner(button, "ANCHOR_LEFT")
    if button.kind == "spell" then
        local action = A:GetAction(button.slot)
        if action and HasAction(action) then GameTooltip:SetAction(action)
        else E:Text(GameTooltip,"Empty spell slot") end
    else
        local id = A:GetItems()[button.slot]
        if id then GameTooltip:SetHyperlink("item:" .. id) else E:Text(GameTooltip,"Empty item slot") end
    end
    if E.state.editMode then GameTooltip:AddLine("Tap to assign or select. Clear selected removes the assignment.", 1, 0.82, 0.35, true) end
    GameTooltip:Show()
end

function A:CreateSlot(kind, slot, radius)
    local name = "WoWImito" .. (kind == "spell" and "Spell" or "Item") .. slot
    local button = E:CreateCircle(UIParent, name, radius, "SecureActionButtonTemplate")
    button.kind, button.slot = kind, slot
    if kind == "item" then
        button.ring:SetTexture(E.ART .. "FlatItem.tga")
        -- Keep items smaller than spells, but exclude the two-pixel baked
        -- square border of the original 64px icon (visible as pale arcs when
        -- sampling the full image). FlatItem fills and masks the outer padding.
        button.iconScale,button.iconInset=0.76,2/64
        button:LayoutCircle(radius*2,radius*2)
        local font,size,flags=button.cooldownText:GetFont()
        if font and size then button.cooldownText:SetFont(font,size*0.6,flags) end
    end
    button:SetAttribute("kind", kind)
    button:SetAttribute("physicalslot", slot)
    button:RegisterForClicks("LeftButtonUp")
    button:RegisterForDrag("LeftButton")
    SecureHandlerWrapScript(button, "PreClick", self.header, self.secureAction)
    button:SetScript("PostClick", function() A:ClickSlot(kind, slot) end)
    button:SetScript("OnReceiveDrag", function()
        if kind == "spell" then A:AssignCursorToSpell(slot) else A:AssignCursorToItem(slot) end
    end)
    button:SetScript("OnDragStart", function()
        if not E.state.editMode or not A:CanEdit() or GetCursorInfo() then return end
        if kind == "spell" then
            if not (VehicleMenuBar and VehicleMenuBar:IsShown()) then PickupAction(A:GetAction(slot)) end
        elseif A:GetItems()[slot] then
            A.draggedItemSlot, A.draggedItemID, A.draggedItemBank = slot, A:GetItems()[slot], A:GetBank()
            PickupItem(A.draggedItemID)
        end
    end)
    button:SetScript("OnEnter", tooltip)
    button:SetScript("OnLeave", function() GameTooltip:Hide() end)
    return button
end

local function canPickQuickAction()
    if not E.state.editMode or not A.editor:IsShown() or not A:CanEdit() then return false end
    if VehicleMenuBar and VehicleMenuBar:IsShown() then
        E:Message("Vehicle actions are supplied by the game."); return false
    end
    if GetCursorInfo() then E:Message("Place or cancel the held object first."); return false end
    return true
end

local function hasMountPicker()
    return GetNumCompanions and GetCompanionInfo and PickupCompanion and EasyMenu
end

local function addMountEntries(rows, choose)
    local count = GetNumCompanions("MOUNT")
    for first = 1, count, 12 do
        local page = rows
        if count > 12 then
            page = {}
            rows[#rows+1] = {text=first.."–"..math.min(first+11,count), hasArrow=true, notCheckable=true, menuList=page}
        end
        for index = first, math.min(first+11,count) do
            local _, name, spellID, icon = GetCompanionInfo("MOUNT",index)
            if spellID then
                page[#page+1] = {text=name or GetSpellInfo(spellID), icon=icon, notCheckable=true,
                    func=function() choose(index, spellID) end}
            end
        end
    end
end

local function installMountPicker()
    if not (SpellBookFrame and hasMountPicker()) then return end
    local button = CreateFrame("Button", nil, SpellBookFrame, "UIPanelButtonTemplate")
    button:SetWidth(94); button:SetHeight(26)
    button:SetPoint("TOPRIGHT", SpellBookFrame, "TOPRIGHT", -44, -34)
    E:Text(button,"Mounts")
    local menu = CreateFrame("Frame", "WoWImitoMountMenu", button, "UIDropDownMenuTemplate")
    button:SetScript("OnClick", function()
        if InCombatLockdown() then return end
        local rows = {}
        addMountEntries(rows, function(index)
            if InCombatLockdown() then return end
            if E.state.editMode then
                if not GetCursorInfo() then PickupCompanion("MOUNT",index) end
            elseif CallCompanion then
                CallCompanion("MOUNT",index)
            end
        end)
        if #rows > 0 then EasyMenu(rows, menu, button, 0, 0, "MENU") end
    end)
    button:HookScript("OnShow", function()
        if GetNumCompanions("MOUNT") > 0 then button:Enable() else button:Disable() end
    end)
end

local function pickFocusMacro()
    if not canPickQuickAction() then return end
    if MacroFrame and MacroFrame:IsShown() then HideUIPanel(MacroFrame) end
    local body = "/focus"
    local accountCount, characterCount = GetNumMacros()
    -- Blizzard_MacroUI defines these only once its load-on-demand UI opens.
    local accountLimit = MAX_ACCOUNT_MACROS or 36
    local characterLimit = MAX_CHARACTER_MACROS or 18
    local names = {}
    local index
    for macro = 1, accountLimit + characterCount do
        if macro <= accountCount or macro > accountLimit then
            local name, _, text = GetMacroInfo(macro)
            if text == body then index = macro; break end
            if name then names[name] = true end
        end
    end
    if not index then
        if characterCount >= characterLimit then E:Message("No free character macro slots."); return end
        local name, suffix = "Imito Focus", 2
        while names[name] do
            name = "Imito Focus " .. suffix
            suffix = suffix + 1
        end
        local ok, created = pcall(CreateMacro, name, 1, body, true)
        if not ok or not created or created < 1 then E:Message("Could not create the focus macro."); return end
        index = created
    end
    PickupMacro(index)
    E:Message("Tap a spell slot. Use A/B/C to change sets.")
end

local function closeQuickActions(menu)
    if UIDROPDOWNMENU_OPEN_MENU == menu and CloseDropDownMenus then CloseDropDownMenus() end
end

local function quickActionFont(name, stock)
    local font = _G[name]
    if not font then
        font = CreateFont(name)
        font:CopyFontObject(stock)
        E.Locale:Font(font)
    end
    return font
end

local function addQuickActionRows(_, level, rows)
    level = level or 1
    local listName = "DropDownList" .. level
    local list = _G[listName]
    for index, row in ipairs(rows) do
        row.index = index
        UIDropDownMenu_AddButton(row, level)
        if row.fontObject then
            -- Wrath applies fontObject only to normal/highlight text and sizes it first.
            local name = listName .. "Button" .. index
            if row.isTitle then _G[name]:SetDisabledFontObject(row.fontObject) end
            list.maxWidth = math.max(list.maxWidth, _G[name .. "NormalText"]:GetStringWidth() + 10)
        end
    end
end

local function showQuickActions(button, menu, hasFocus)
    if not canPickQuickAction() then return end
    local language = E.Display and E.Display.language
    local localizedFont = language and language ~= "en" and E.Locale and CreateFont and
        UIDropDownMenu_Initialize and UIDropDownMenu_AddButton and ToggleDropDownMenu and
        GameFontHighlightSmallLeft and GameFontNormalSmallLeft
    local rows = {}
    if hasFocus then
        rows[1] = {text=E:Label("Set focus"), notCheckable=true, func=pickFocusMacro,
            fontObject=localizedFont and quickActionFont("WoWImitoQuickActionText", GameFontHighlightSmallLeft)}
    end
    if hasMountPicker() then
        local mountHeader = #rows + 1
        rows[mountHeader] = {text=E:Label("Mounts"), isTitle=true, notCheckable=true,
            fontObject=localizedFont and quickActionFont("WoWImitoQuickActionTitle", GameFontNormalSmallLeft)}
        addMountEntries(rows, function(index, spellID)
            if not canPickQuickAction() then return end
            if select(3, GetCompanionInfo("MOUNT", index)) ~= spellID then return end
            PickupCompanion("MOUNT", index)
            closeQuickActions(menu)
            E:Message("Tap a spell slot. Use A/B/C to change sets.")
        end)
        if #rows == mountHeader then rows[mountHeader].text = E:Label("No mounts learned") end
    end
    if localizedFont then
        UIDropDownMenu_Initialize(menu, addQuickActionRows, "MENU", nil, rows)
        ToggleDropDownMenu(1, nil, menu, button, 0, 0, rows)
    else
        EasyMenu(rows, menu, button, 0, 0, "MENU")
    end
end

function A:CreateEditor()
    local frame = CreateFrame("Frame", "WoWImitoEditor", UIParent)
    frame:SetFrameStrata("DIALOG")
    frame:SetBackdrop({bgFile="Interface\\DialogFrame\\UI-DialogBox-Background",
                       edgeFile="Interface\\Tooltips\\UI-Tooltip-Border", tile=true,
                       tileSize=16, edgeSize=12, insets={left=3,right=3,top=3,bottom=3}})
    frame.title = frame:CreateFontString(nil, "OVERLAY", "GameFontNormal")
    frame.title:SetPoint("TOP", frame, "TOP", 0, -8)
    E:Text(frame.title,"Choose a spell, macro or item, then tap a slot")
    local entries = {
        {"Spellbook", function() openSpellbook() end},
        {"Macros", function() ShowMacroFrame(); A:InstallMacroEditor() end},
        {"Bags", function() OpenAllBags() end},
        {"Clear", function() A:ClearSelected() end},
        {"Done", function()
            A:SetEditMode(false)
            local book = A:GetSpellbookFrame()
            if book and book:IsShown() then HideUIPanel(book) end
            if MacroFrame and MacroFrame:IsShown() then HideUIPanel(MacroFrame) end
            CloseAllBags()
        end},
    }
    frame.buttons = {}
    for i, entry in ipairs(entries) do
        local button = CreateFrame("Button", nil, frame, "UIPanelButtonTemplate")
        button:SetWidth(i == 3 and 120 or 95)
        button:SetHeight(28)
        button:SetPoint("TOPLEFT", frame, "TOPLEFT", 10 + (i - 1) * 110, -31)
        E:Text(button,entry[1])
        button:SetScript("OnClick", entry[2])
        frame.buttons[i] = button
    end
    local hasFocus = GetBuildInfo and select(4, GetBuildInfo()) == 30300 and
        GetNumMacros and GetMacroInfo and CreateMacro and PickupMacro
    if EasyMenu and (hasFocus or hasMountPicker()) then
        local button = CreateFrame("Button", nil, frame, "UIPanelButtonTemplate")
        local menu = CreateFrame("Frame", "WoWImitoQuickActionMenu", button, "UIDropDownMenuTemplate")
        E:Text(button, "Quick actions")
        button:SetScript("OnClick", function() showQuickActions(button, menu, hasFocus) end)
        frame.buttons[#frame.buttons+1] = button
        frame:HookScript("OnHide", function() closeQuickActions(menu) end)
    end
    frame:Hide()
    self.editor = frame
    installMountPicker()
    self.spellSelectors = {}
    -- Transparent selection overlays exist only in the explicit editor.
    -- They leave the stock spellbook scripts untouched.
    for i = 1, 12 do
        local native = _G["SpellButton" .. i]
        if native then
            local overlay = CreateFrame("Button", "WoWImitoSpellSelect" .. i, native, "SecureHandlerBaseTemplate")
            overlay:SetAllPoints(native)
            overlay:SetFrameLevel(native:GetFrameLevel() + 2)
            overlay:RegisterForClicks("LeftButtonUp")
            local function selectSpell()
                if not E.state.editMode or InCombatLockdown() then return end
                local id = SpellBook_GetSpellID(native:GetID())
                if id and id <= MAX_SPELLS and not IsPassiveSpell(id, SpellBookFrame.bookType) then
                    PickupSpell(id, SpellBookFrame.bookType)
                else E:Message("Choose a learned, active spell.") end
            end
            overlay:SetScript("OnClick", selectSpell)
            overlay:RegisterForDrag("LeftButton")
            overlay:SetScript("OnDragStart", selectSpell)
            overlay:SetScript("OnEnter", function() SpellButton_OnEnter(native) end)
            overlay:SetScript("OnLeave", function() GameTooltip:Hide() end)
            overlay:Hide()
            self.spellSelectors[#self.spellSelectors + 1] = overlay
            self.header:SetFrameRef("selector" .. #self.spellSelectors, overlay)
        end
    end
    self.header:SetAttribute("selectors", #self.spellSelectors)
    self:InstallCustomSpellbookSelectors()
end

function A:InstallMacroEditor()
    if not MacroFrame or self.macroAssign then return end
    local b = CreateFrame("Button", "ImitoAssignMacro", MacroFrame, "UIPanelButtonTemplate")
    b:SetWidth(176); b:SetHeight(28)
    -- Native panel sizing reserves 150 units beside MacroFrame. Keep the
    -- action there, below the tabs and editor toolbar, even at larger scales.
    b:SetPoint("LEFT", MacroFrame, "RIGHT", -26, 0)
    b:SetClampedToScreen(true)
    E:Text(b,"Assign to controls")
    local function updateAssignment()
        if MacroFrame:IsShown() and not (MacroPopupFrame and MacroPopupFrame:IsShown()) then b:Show()
        else b:Hide() end
    end
    MacroFrame:HookScript("OnShow", updateAssignment)
    MacroFrame:HookScript("OnHide", updateAssignment)
    b:SetScript("OnClick", function()
        if MacroPopupFrame and MacroPopupFrame:IsShown() then return end
        if not A:CanEdit() then return end
        if MacroFrame_SaveMacro then MacroFrame_SaveMacro() end
        if MacroFrameText then MacroFrameText:ClearFocus() end
        local index = WoWImitoForever.SelectedMacroIndex()
        if not index or not GetMacroInfo(index) then E:Message("Select a macro first."); return end
        A:SetEditMode(true)
        -- Reveal moved spell controls before picking up the saved macro.
        -- OnHide handlers may clear an old cursor, so pickup must come last.
        MacroFrame:Hide()
        PickupMacro(index)
        E:Message("Tap a spell slot. Use A/B/C to change sets.")
    end)
    MacroFrame:HookScript("OnShow", function() if A:CanEdit() then A:SetEditMode(true) end end)
    if MacroPopupFrame then
        MacroPopupFrame:HookScript("OnShow", function()
            updateAssignment()
            if A.editor then A.editor:Hide() end
        end)
        MacroPopupFrame:HookScript("OnHide", function()
            updateAssignment()
            if E.state.editMode and A.editor then A.editor:Show() end
        end)
    end
    updateAssignment()
    self.macroAssign = b
end

local bagCooldowns = {}
local bagLocations = {}
function A:InvalidateBagLocations()
    for id in pairs(bagLocations) do bagLocations[id] = nil end
end
local function readBagCooldowns(items)
    -- Cache only locations, never cooldowns. Check every cached location against
    -- its current item before using it, including clients that miss BAG_UPDATE.
    -- At most three IDs are retained; no full inventory scan in the idle path.
    for id in pairs(bagCooldowns) do bagCooldowns[id] = nil end
    for id in pairs(bagLocations) do
        if id ~= items[1] and id ~= items[2] and id ~= items[3] then bagLocations[id] = nil end
    end
    local remaining = 0
    local now = GetTime()
    for slot = 1, 3 do
        local id = items[slot]
        if id and bagCooldowns[id] == nil then
            bagCooldowns[id] = false
            local location = bagLocations[id]
            if location and location.bag then
                local link = GetContainerItemLink(location.bag, location.slot)
                if not link or tonumber(string.match(link, "item:(%d+)")) ~= id then
                    bagLocations[id], location = nil, nil
                end
            end
            if location and location.bag then
                bagCooldowns[id] = {GetContainerItemCooldown(location.bag, location.slot)}
            elseif not location or now >= location.retryAt then
                bagLocations[id] = nil
                remaining = remaining + 1
            end
        end
    end
    if remaining == 0 then return end
    for bag = 0, NUM_BAG_SLOTS or 4 do
        for slot = 1, GetContainerNumSlots(bag) do
            local link = GetContainerItemLink(bag, slot)
            local id = link and tonumber(string.match(link, "item:(%d+)"))
            if id and bagCooldowns[id] == false and not bagLocations[id] then
                bagLocations[id] = {bag=bag, slot=slot}
                bagCooldowns[id] = {GetContainerItemCooldown(bag, slot)}
                remaining = remaining - 1
                if remaining == 0 then return end
            end
        end
    end
    -- BAG_UPDATE invalidates misses immediately. A bounded retry also covers
    -- modified clients which fail to send the event, without rescanning an
    -- absent/consumed item five times a second indefinitely.
    for id, value in pairs(bagCooldowns) do
        if value == false and not bagLocations[id] then bagLocations[id] = {retryAt=now+2} end
    end
end

local function itemCooldown(id)
    if GetItemCooldown then return GetItemCooldown(id) end
    local result = bagCooldowns[id]
    if result then return result[1], result[2], result[3] end
    return 0, 0, 0
end

local function cooldownText(start, duration, enabled)
    local remaining = (start or 0) + (duration or 0) - GetTime()
    if enabled == 0 or (duration or 0) <= 1.5 or remaining <= 0 then return "" end
    if remaining >= 60 then return math.ceil(remaining / 60) .. "m" end
    return tostring(math.ceil(remaining))
end

-- These regions are owned by this addon. Keep querying game state at the same
-- cadence, but only dirty WoW's text/texture layout when the visible value changes.
local function updateText(region, value)
    if region.imitoText ~= value then
        region.imitoText = value
        region:SetText(value)
    end
end

local function updateRing(button, selected, active)
    local state = selected and 2 or active and 1 or 0
    if button.imitoRingState == state then return end
    button.imitoRingState = state
    -- The annulus must stay opaque: translucent borders reveal the icon
    -- strip corners beneath it. Selection is tracked independently.
    button.ring:SetAlpha(1)
    if state > 0 then
        if not button.stateMark then
            button.stateMark=button:CreateTexture(nil,"OVERLAY")
            if button.kind == "item" then button.stateMark:SetTexture(116/255,99/255,65/255,1)
            else button.stateMark:SetTexture(184/255,158/255,103/255,1) end
            button.stateMark:SetPoint("TOP",button,"TOP",0,-7)
        end
        button.stateMark:SetWidth(state==2 and 14 or 8)
        button.stateMark:SetHeight(2);button.stateMark:Show()
    elseif button.stateMark then button.stateMark:Hide() end
end

local function updateCooldown(button, start, duration, enabled)
    if OmniCC and CreateFrame then
        if not button.imitoCooldown then
            local cd = CreateFrame("Cooldown", nil, button, "CooldownFrameTemplate")
            button.imitoCooldown = cd
            cd:SetAllPoints(button)
            cd:SetDrawEdge(false)
            -- OmniCC's text belongs to the button, not this hidden swirl.
            -- Preserve the round mobile icon instead of drawing a square mask.
            cd:SetAlpha(0)
            button.cooldownText:Hide()
        end
        local cd = button.imitoCooldown
        if cd.imitoStart ~= start or cd.imitoDuration ~= duration or cd.imitoEnabled ~= enabled then
            cd.imitoStart, cd.imitoDuration, cd.imitoEnabled = start, duration, enabled
            cd:SetCooldown(enabled ~= 0 and start or 0, enabled ~= 0 and duration or 0)
            cd:SetAlpha(0)
        end
        -- Scale only our item timer's text display, leaving the icon, hitbox,
        -- spell timers and the player's global OmniCC settings unchanged.
        -- Apply once per display, including a display recreated by OmniCC.
        local display=cd._occ_display
        if button.kind=="item" and display and button.imitoTimerDisplay~=display then
            display:SetScale(0.6)
            button.imitoTimerDisplay=display
        end
    else
        updateText(button.cooldownText, cooldownText(start, duration, enabled))
    end
end

function A:Refresh()
    if not self.initialized then return end
    -- ConsolePort owns the visible action bar in controller mode. Do not
    -- update the hidden touch textures/cooldowns five times a second; refresh
    -- immediately when touch presentation returns (Controller:Switched).
    if E.Controller and E.Controller.cpActive then return end
    for slot, button in ipairs(self.spells) do
        if slot > 6 and not E:IsSecondSpellRowEnabled() then break end
        local action = self:GetAction(slot)
        local texture = action and GetActionTexture(action)
        button:SetIcon(texture)
        local count = action and GetActionCount(action) or 0
        updateText(button.count, count > 1 and count or "")
        local start, duration, enabled = 0, 0, 0
        if action then start, duration, enabled = GetActionCooldown(action) end
        updateCooldown(button, start, duration, enabled)
        local usable, mana
        if action then usable, mana = IsUsableAction(action) end
        if texture then
            if mana then button:SetIconColor(0.4, 0.55, 1)
            elseif not usable then button:SetIconColor(0.45, 0.45, 0.45)
            elseif IsActionInRange(action) == 0 then button:SetIconColor(1, 0.35, 0.35)
            else button:SetIconColor(1, 1, 1) end
        end
        local selected = self.selected and self.selected.kind == "spell" and self.selected.slot == slot
        local active = action and (IsCurrentAction(action) or IsAutoRepeatAction(action))
        updateRing(button, selected, active)
    end
    local items = self:GetItems()
    if not GetItemCooldown then readBagCooldowns(items) end
    for slot, button in ipairs(self.items) do
        local id = items[slot]
        local texture, count = nil, 0
        local start, duration, enabled = 0, 0, 0
        if id then
            texture = select(10, GetItemInfo(id))
            count = GetItemCount(id, false)
            start, duration, enabled = itemCooldown(id)
        end
        button:SetIcon(texture)
        updateText(button.count, id and count or "")
        updateCooldown(button, start, duration, enabled)
        local usable = id and IsUsableItem(id)
        if id and (count == 0 or not usable) then button:SetIconColor(0.4, 0.4, 0.4)
        else button:SetIconColor(1, 1, 1) end
        local selected = self.selected and self.selected.kind == "item" and self.selected.slot == slot
        updateRing(button, selected, false)
    end
    for index, button in ipairs({self.bankA,self.bankB,self.bankC}) do
        local active = self:GetBank() == index
        updateText(button.label,(active and "|cffffed9a" or "|cff83775a")..string.char(64+index).."|r")
        if button.bankLit ~= active then
            button.bankLit = active
            button.bankGlow:SetAlpha(active and 1 or 0)
            button.label:SetShadowColor(active and 1 or 0,active and .55 or 0,0,active and .85 or .5)
            button.label:SetShadowOffset(1,-1)
        end
    end
    self.bankB:SetAlpha(self.presentationHidden and 0 or
                       VehicleMenuBar and VehicleMenuBar:IsShown() and 0.35 or 1)
    self.bankC:SetAlpha(self.bankB:GetAlpha())
end

function A:SuppressNativePresentation()
    if E.NativeBars then E.NativeBars:Suppress() end
    -- The stock 1024x53 bar remains mouse-enabled even with all its art hidden.
    -- It otherwise intercepts native taps on A/B/C in the macro/spell editor.
    -- Keep the parent visible: hiding it would also hide its native children.
    if MainMenuBar then MainMenuBar:EnableMouse(false) end
    -- Keep Blizzard's Show/Hide state and native secure button parents intact:
    -- ActionButtonUp and our proxies use those states for bonus/vehicle routing.
    -- Alpha also suppresses later Show() calls without replacing any methods,
    -- state drivers, events, or persisted multi-action-bar settings.
    for _, name in ipairs({"MainMenuBarArtFrame", "BonusActionBarFrame",
            "MultiBarBottomLeft", "MultiBarBottomRight",
            "VehicleMenuBarActionButtonFrame", "MainMenuExpBar", "MainMenuBarMaxLevelBar",
            "ReputationWatchBar", "MainMenuBarPageNumber", "MainMenuBarPerformanceBarFrame",
            "ActionBarUpButton", "ActionBarDownButton", "KeyRingButton"}) do
        local frame = _G[name]
        if frame then
            frame:SetAlpha(0)
            if frame.EnableMouse then frame:EnableMouse(false) end
        end
    end
    for _, prefix in ipairs({"ActionButton", "BonusActionButton", "VehicleMenuBarActionButton",
            "MultiBarBottomLeftButton", "MultiBarBottomRightButton"}) do
        for i = 1, prefix == "VehicleMenuBarActionButton" and 6 or 12 do
            local button = _G[prefix .. i]
            if button then button:SetAlpha(0); button:EnableMouse(false) end
        end
    end
    -- Also used by ConsolePort with the optional touch presentation unloaded.
    -- Preserve native parents and state for bonus/vehicle action routing.
    for _, name in ipairs({"MainMenuBarTexture0","MainMenuBarTexture1","MainMenuBarTexture2",
            "MainMenuBarTexture3","MainMenuBarLeftEndCap","MainMenuBarRightEndCap",
            "BonusActionBarTexture0","BonusActionBarTexture1"}) do
        if _G[name] then _G[name]:SetAlpha(0) end
    end
    for _, name in ipairs({"CharacterMicroButton","SpellbookMicroButton","TalentMicroButton",
            "AchievementMicroButton","QuestLogMicroButton","SocialsMicroButton","LFGMicroButton",
            "MainMenuMicroButton","HelpMicroButton","MainMenuBarBackpackButton",
            "CharacterBag0Slot","CharacterBag1Slot","CharacterBag2Slot","CharacterBag3Slot"}) do
        if _G[name] then _G[name]:SetAlpha(0); _G[name]:EnableMouse(false) end
    end
    -- Pet/stance controls and vehicle exit/aim controls have no replacement in
    -- this action fan; leave their live native controls usable.
end

function A:RecordRestrictedAction(event, addon, method)
    if addon ~= "WoWImito" or not E.db then return end
    local diagnostic = E.db.inputDiagnostic
    if type(diagnostic) ~= "table" then diagnostic = {}; E.db.inputDiagnostic = diagnostic end
    local key = event == "ADDON_ACTION_FORBIDDEN" and "forbiddenCount" or "blockedCount"
    diagnostic[key] = math.min(1000000, (tonumber(diagnostic[key]) or 0) + 1)
    -- Store only a bounded API identifier, never arbitrary event text/arguments.
    if type(method) == "string" then method = string.gsub(method, "%(%s*%)$", "") end
    diagnostic.lastFunction = type(method) == "string" and #method <= 96 and
        string.match(method, "^[%a_][%w_%.:]*$") and method or "unknown"
end

function A:Layout()
    for i, button in ipairs(self.spells) do
        E:Center(button, unpack(E.geometry.spells[i]))
        if i > 6 then
            if E:IsSecondSpellRowEnabled() and not (E.Controller and E.Controller.cpActive) then button:Show()
            else button:Hide() end
        end
    end
    for i, button in ipairs(self.items) do E:Center(button, unpack(E.geometry.items[i])) end
    for _, key in ipairs({"target", "jump"}) do E:Center(self[key], unpack(E.geometry[key])) end
    E:Control(self.bankPill, 1370.000304655, 905.0, 160, 72)
    for i, button in ipairs({self.bankA, self.bankB, self.bankC}) do
        button:ClearAllPoints()
        button:SetPoint("LEFT", self.bankPill, "LEFT", (i - 1) * self.bankPill:GetWidth() / 3, 0)
        button:SetWidth(self.bankPill:GetWidth() / 3)
        button:SetHeight(self.bankPill:GetHeight())
    end
    self.bankPill:LayoutPill()
    local geometries = {}
    for _, value in ipairs(E.geometry.spells) do geometries[#geometries+1] = value end
    for _, value in ipairs(E.geometry.items) do geometries[#geometries+1] = value end
    geometries[#geometries+1] = E.geometry.target
    geometries[#geometries+1] = E.geometry.jump
    for i, geometry in ipairs(geometries) do E:Center(self.mouseBlockers[i], unpack(geometry)) end
    self.mouseBlockers[#self.mouseBlockers]:ClearAllPoints()
    self.mouseBlockers[#self.mouseBlockers]:SetAllPoints(self.bankPill)
    local quickButton = self.editor.buttons[6]
    local editorWidth = quickButton and 580 or 465
    local quickLabel = quickButton and quickButton.GetFontString and quickButton:GetFontString()
    local viewportWidth = UIParent:GetWidth()
    if quickLabel and viewportWidth > 0 then
        local labelWidth = (quickLabel:GetStringWidth() + 24) * E.WIDTH / viewportWidth
        editorWidth = math.max(editorWidth, 465 + labelWidth)
    end
    E:Point(self.editor, 610 + (465 - editorWidth) / 2, 80, editorWidth, 86)
    local width, height = self.editor:GetWidth(), self.editor:GetHeight()
    self.editor.title:ClearAllPoints()
    self.editor.title:SetPoint("TOP", self.editor, "TOP", 0, -height * 0.07)
    self.editor.title:SetWidth(width * 0.94)
    self.editor.title:SetHeight(height * 0.38)
    local columnWidth = 0.195 * 465 / editorWidth
    for i, button in ipairs(self.editor.buttons) do
        button:ClearAllPoints()
        button:SetPoint("TOPLEFT", self.editor, "TOPLEFT", width * (0.02 + (i - 1) * columnWidth), -height * 0.50)
        local cellWidth = i <= 5 and columnWidth or 0.975 - (i - 1) * columnWidth
        button:SetWidth(width * (cellWidth - 0.01))
        button:SetHeight(height * 0.38)
        E:FitButtonLabel(button)
    end
end

function A:AfterCombat()
    self.header:SetAttribute("editing", false)
    for _, overlay in ipairs(self.spellSelectors) do overlay:Hide() end
    for frame in pairs(self.pendingBlocking) do self:RegisterBlockingFrame(frame) end
    self:Refresh()
end

local function createBankPill()
    local frame = CreateFrame("Frame", "WoWImitoBankPill", UIParent)
    frame:SetFrameStrata("LOW")
    frame:SetFrameLevel(19)
    local art = frame:CreateTexture(nil, "BACKGROUND")
    art:SetTexture(E.ART .. "FlatPill.tga")
    art:SetAllPoints(frame)
    function frame:LayoutPill() end
    return frame
end

A.nativeFamilies = {normal="ActionButton", bonus="BonusActionButton", vehicle="VehicleMenuBarActionButton",
    bottomLeft="MultiBarBottomLeftButton", bottomRight="MultiBarBottomRightButton"}
function A:Initialize()
    if self.initialized then return end
    self.header = CreateFrame("Frame", "WoWImitoSecure", UIParent, "SecureHandlerStateTemplate")
    self.header:SetAttribute("bank", (E.db.bank == 2 or E.db.bank == 3) and E.db.bank or 1)
    self.header:SetAttribute("blockcount", 0)
    self.header.BankChanged = function(_, bank) A:BankChanged(bank) end
    self.header.CombatStarted = function() A:CombatStarted() end
    for family, prefix in pairs(self.nativeFamilies) do
        for i = 1, family == "vehicle" and 6 or 12 do
            local button = _G[prefix .. i]
            if button then
                self.header:SetFrameRef(family .. i, button)
                button:SetAlpha(0)
                button:EnableMouse(false)
            end
        end
    end
    if VehicleMenuBar then self.header:SetFrameRef("vehicle", VehicleMenuBar) end
    if BonusActionBarFrame then self.header:SetFrameRef("bonus", BonusActionBarFrame) end
    for i, geometry in ipairs(E.geometry.spells) do self.spells[i] = self:CreateSlot("spell", i, geometry[3]) end
    for i, geometry in ipairs(E.geometry.items) do
        self.items[i] = self:CreateSlot("item", i, geometry[3])
        self:ApplyItem(i)
    end
    for _, key in ipairs({"bankA", "bankB", "bankC", "bankToggle"}) do
        local button = E:CreateCircle(UIParent, "WoWImito" .. key, 27, "SecureHandlerClickTemplate", "empty")
        button:SetFrameRef("header", self.header)
        -- Both labelled halves toggle; their seam is not a separate action.
        button:SetAttribute("bank", nil)
        button:SetAttribute("_onclick", self.secureBank)
        button.BankChanged = function(_, bank) A:BankChanged(bank) end
        button:RegisterForClicks("LeftButtonUp")
        self[key] = button
    end
    self.bankToggle:SetAlpha(0)
    self.bankToggle:EnableMouse(false)
    -- The touch pill cycles A/B/C. A held controller trigger instead selects
    -- B and restores A on release; neither message may cycle the current page.
    self.directBanks={}
    for bank=1,2 do
        local button=CreateFrame("Button","WoWImitoControllerBank"..bank,UIParent,"SecureHandlerClickTemplate")
        button:SetFrameRef("header",self.header)
        button:SetAttribute("bank",bank)
        button:SetAttribute("_onclick",self.secureBank)
        button.BankChanged=function(_,value) A:BankChanged(value) end
        button:RegisterForClicks("LeftButtonUp");button:EnableMouse(false)
        self.directBanks[bank]=button
    end
    self.bankPill = createBankPill()
    for _, button in ipairs({self.bankA, self.bankB, self.bankC}) do
        button.ring:Hide()
        for _, row in ipairs(button.iconRows) do row:Hide() end
        button.bankGlow=button:CreateTexture(nil,"BACKGROUND")
        button.bankGlow:SetTexture(E.ART.."BankGlow.tga")
        button.bankGlow:SetPoint("TOPLEFT",button,"TOPLEFT",3,-5)
        button.bankGlow:SetPoint("BOTTOMRIGHT",button,"BOTTOMRIGHT",-3,5)
        button.bankGlow:SetAlpha(0)
    end
    self.target = E:CreateCircle(UIParent, "WoWImitoTarget", 36, "SecureActionButtonTemplate", "target")
    self.target:SetAttribute("type", "macro")
    self.target:SetAttribute("kind", "target")
    self.target:SetAttribute("macrotext", "/targetenemy")
    SecureHandlerWrapScript(self.target, "PreClick", self.header, self.secureAction)
    self.target:RegisterForClicks("LeftButtonUp")
    -- Jump is painted here and driven by Android's held SPACE key. Keeping it
    -- mouse-transparent avoids insecure /run movement macros.
    self.jump = E:CreateCircle(UIParent, "WoWImitoJump", 36, nil, "jump")
    self.jump:EnableMouse(false)
    self.mouseBlockers = {}
    for i = 1, #self.spells + #self.items + 3 do
        local blocker = CreateFrame("Frame", "WoWImitoMouseBlocker" .. i, UIParent)
        blocker:SetFrameStrata("LOW")
        blocker:SetFrameLevel(21)
        blocker:EnableMouse(true)
        blocker:Hide()
        self.mouseBlockers[i] = blocker
    end
    self:CreateEditor()
    self.header:SetAttribute("_onstate-combat", [[
        if newstate == "1" then
            self:SetAttribute("editing", false)
            for i = 1, self:GetAttribute("selectors") or 0 do
                local selector = self:GetFrameRef("selector"..i)
                if selector then selector:Hide() end
            end
            control:CallMethod("CombatStarted")
        end
    ]])
    RegisterStateDriver(self.header, "combat", "[combat]1;0")
    for _, name in ipairs({"SpellBookFrame","CharacterFrame","QuestLogFrame","WorldMapFrame",
            "GameMenuFrame","EscapeMenu","MerchantFrame","BankFrame","GossipFrame","QuestFrame","TradeFrame",
            "MailFrame","LootFrame","TaxiFrame","AuctionFrame","FriendsFrame","LFGParentFrame","ItemSocketingFrame",
            "TalentFrame","StaticPopup1","StaticPopup2","StaticPopup3","StaticPopup4"}) do
        self:RegisterBlockingFrame(_G[name])
    end
    for i = 1, 13 do self:RegisterBlockingFrame(_G["ContainerFrame" .. i]) end
    for frame in pairs(self.pendingBlocking) do self:RegisterBlockingFrame(frame) end
    for i = 1, 6 do SetOverrideBindingClick(self.header, true, "F" .. i, self.spells[i]:GetName(), "LeftButton") end
    for i = 1, 3 do SetOverrideBindingClick(self.header, true, "F" .. (i + 6), self.items[i]:GetName(), "LeftButton") end
    SetOverrideBindingClick(self.header, true, "F10", self.bankToggle:GetName(), "LeftButton")
    SetOverrideBindingClick(self.header, true, "ALT-F10", self.directBanks[1]:GetName(), "LeftButton")
    SetOverrideBindingClick(self.header, true, "CTRL-F10", self.directBanks[2]:GetName(), "LeftButton")
    for key, command in pairs({A="TURNLEFT",D="TURNRIGHT",NUMPADMINUS="TOGGLERUN",W="MOVEFORWARD",S="MOVEBACKWARD",Q="STRAFELEFT",E="STRAFERIGHT",
                               SPACE="JUMP",TAB="TARGETNEARESTENEMY",NUMPADMULTIPLY="TOGGLEAUTORUN",
                               NUMPADDIVIDE="TURNORACTION"}) do
        SetOverrideBinding(self.header, true, key, command)
    end
    for index, method in pairs({[11]="ToggleMenu", [12]="ToggleChat"}) do
        local button = CreateFrame("Button", "WoWImitoUIBinding" .. index, UIParent)
        button:SetScript("OnClick", function() if E.UI and E.UI[method] then E.UI[method](E.UI) end end)
        button:EnableMouse(false)
        SetOverrideBindingClick(self.header, true, "F" .. index, button:GetName(), "LeftButton")
    end
    self:SuppressNativePresentation()
    self.initialized = true
    self.cursorEvents = CreateFrame("Frame")
    self.cursorEvents:RegisterEvent("CURSOR_CHANGED")
    self.cursorEvents:RegisterEvent("BAG_UPDATE")
    self.cursorEvents:RegisterEvent("PLAYER_ENTERING_WORLD")
    self.cursorEvents:RegisterEvent("ADDON_ACTION_BLOCKED")
    self.cursorEvents:RegisterEvent("ADDON_ACTION_FORBIDDEN")
    self.cursorEvents:SetScript("OnEvent", function(_, event, addon, method)
        if event == "CURSOR_CHANGED" then
            if not GetCursorInfo() then A.draggedItemSlot, A.draggedItemID, A.draggedItemBank = nil, nil, nil end
        elseif event == "BAG_UPDATE" or event == "PLAYER_ENTERING_WORLD" then
            A:InvalidateBagLocations()
        else A:RecordRestrictedAction(event, addon, method) end
    end)
    self:Layout()
    self:Refresh()
    SLASH_IMITOTOUCH1 = "/et"
    SlashCmdList.IMITOTOUCH = function() A:SetEditMode(not E.state.editMode) end
end
