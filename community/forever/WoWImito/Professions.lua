-- Profession abilities use the same native spell cursor and secure action slots
-- as the spellbook. Normal profession clicks/crafting remain native.
local E, F = WoWImito, WoWImitoForever
local A = E.Actions
local function allowed(frame)
    return frame and not (frame.IsForbidden and frame:IsForbidden())
end
local function attach(native)
    if not allowed(native) or InCombatLockdown() or native.imitoProfessionSelector then return end
    local overlay = F.CreateFrame("Button", nil, native, "SecureHandlerBaseTemplate")
    overlay:SetAllPoints(native)
    overlay:SetFrameLevel(native:GetFrameLevel() + 2)
    overlay:RegisterForClicks("LeftButtonUp")
    overlay:RegisterForDrag("LeftButton")
    local function pickup()
        if not E.state.editMode or InCombatLockdown() then return end
        local parent = native:GetParent()
        if not parent or not parent.professionInitialized or not parent.spellOffset then return end
        local slot = ProfessionsBook_GetSpellBookItemSlot(native)
        local bank = Enum.SpellBookSpellBank.Player
        local info = slot and C_SpellBook.GetSpellBookItemInfo(slot, bank)
        if not info or info.isPassive or info.itemType == Enum.SpellBookItemType.FutureSpell then
            E:Message("Choose a learned, active profession ability.")
            return
        end
        -- Close before picking up: native OnHide handlers may clear the cursor.
        if ProfessionsFrame and ProfessionsFrame:IsShown() then HideUIPanel(ProfessionsFrame) end
        C_SpellBook.PickupSpellBookItem(slot, bank)
        E:Message("Tap a spell slot. Use A/B/C to change sets.")
    end
    overlay:SetScript("OnClick", pickup)
    overlay:SetScript("OnDragStart", pickup)
    overlay:SetScript("OnEnter", function() if native.OnEnter then native:OnEnter() end end)
    overlay:SetScript("OnLeave", function() if native.OnLeave then native:OnLeave() end end)
    overlay:SetShown(E.state.editMode == true)
    native.imitoProfessionSelector = overlay
    A.spellSelectors[#A.spellSelectors + 1] = overlay
    A.header:SetFrameRef("selector" .. #A.spellSelectors, overlay)
    A.header:SetAttribute("selectors", #A.spellSelectors)
end
function F.InstallProfessionSelectors()
    if not E.touchUI or not A.initialized or InCombatLockdown() or not A.spellSelectors then return end
    local root = ProfessionsFrame and ProfessionsFrame.BookPage
    if not allowed(root) then return end
    if not root.imitoAssignmentHook then
        root.imitoAssignmentHook = true
        root:HookScript("OnShow", function() C_Timer.After(0, F.InstallProfessionSelectors) end)
    end
    local count = 0
    local function visit(frame, depth)
        if not allowed(frame) or depth > 8 or count >= 256 then return end
        count = count + 1
        if frame.spellButtons then
            for _, button in ipairs(frame.spellButtons) do attach(button) end
            return
        end
        if frame.GetChildren then
            for _, child in ipairs({frame:GetChildren()}) do visit(child, depth + 1) end
        end
    end
    visit(root, 0)
end
function F.OpenProfessionAssignment()
    if not A:CanEdit() then return end
    if not E.state.editMode and not A:SetEditMode(true) then return end
    if not ProfessionsFrame or not ProfessionsFrame:IsShown() then ToggleProfessionsBook() end
    if ProfessionsFrame and ProfessionsFrame.SelectBookPage then ProfessionsFrame:SelectBookPage() end
    F.InstallProfessionSelectors()
end
local install = A.InstallCustomSpellbookSelectors
function A:InstallCustomSpellbookSelectors()
    install(self)
    F.InstallProfessionSelectors()
end
local createEditor = A.CreateEditor
function A:CreateEditor()
    createEditor(self)
    local button = F.CreateFrame("Button", nil, self.editor, "UIPanelButtonTemplate")
    E:Text(button,"Professions")
    button:SetScript("OnClick", F.OpenProfessionAssignment)
    table.insert(self.editor.buttons, 3, button)
    E:Text(self.editor.title,"Choose a spell, profession, macro or item, then tap a slot")
    -- Keep the ordinary Done action, also closing our profession selector.
    local done = self.editor.buttons[#self.editor.buttons]
    done:HookScript("OnClick", function()
        if not InCombatLockdown() and ProfessionsFrame and ProfessionsFrame:IsShown() then HideUIPanel(ProfessionsFrame) end
    end)
end
local layout = A.Layout
function A:Layout()
    layout(self)
    E:Point(self.editor, 555, 80, 570, 86)
    local width, height = self.editor:GetWidth(), self.editor:GetHeight()
    local step = .96 / #self.editor.buttons
    for i, button in ipairs(self.editor.buttons) do
        button:ClearAllPoints()
        button:SetPoint("TOPLEFT", self.editor, "TOPLEFT", width * (.02 + (i - 1) * step), -height * .5)
        button:SetWidth(width * (step - .01)); button:SetHeight(height * .38)
        E:FitButtonLabel(button)
    end
    self.editor.title:SetWidth(width * .94)
end
