-- Explicit action editing: touching a slot selects it without casting/using it.
-- Selection belongs to a bank, so changing pages cannot clear a different slot.
local E=ImitoLegacy
function E:IsEditingActions()
    return self.actionEditor and self.actionEditor:IsVisible() and not self:Busy()
end
function E:SelectAction(kind,index)
    if not self:IsEditingActions() then return false end
    self.selectedAction={kind=kind,index=index,bank=self:GetBank()}
    E:FormatText(self.actionEditor.title,kind=="spell" and "Spell %s - %s" or "Item %s - %s",index,({"A","B","C"})[self:GetBank()])
    return true
end
function E:ClearSelectedAction()
    local s=self.selectedAction
    if not self:IsEditingActions() or not s then return end
    if s.bank~=self:GetBank() then
        self.selectedAction=nil;E:Text(self.actionEditor.title,"Tap the slot you want to clear");return
    end
    if self.Cursor and self.Cursor() or GetCursorInfo and GetCursorInfo() then
        self:Message("Place or cancel the held item first.");return
    end
    if s.kind=="spell" then self:ClearSpell(s.index)
    else self.db.items[s.bank][s.index]=nil;self:ConfigureItem(self.items[s.index]) end
    self.dirty=true;self.selectedAction=nil
    if s.kind=="spell" and self.TouchTutorial then self.TouchTutorial:Notify("clear") end
    E:Text(self.actionEditor.title,"Slot cleared. Tap another slot or Done.")
end
function E:ShowActionEditor()
    if self:Busy() then self:Message("Edit actions after combat.");return end
    if self.LayoutEditor and self.LayoutEditor.editing then self.LayoutEditor:Finish(false) end
    local f=self.actionEditor
    if not f then
        f=CreateFrame("Frame","ImitoLegacyActionEditor",UIParent);self.actionEditor=f
        f:SetFrameStrata("DIALOG");f:EnableMouse(true);self:Backdrop(f)
        f:SetWidth(350);f:SetHeight(105);f:SetPoint("TOP",UIParent,"TOP",0,-65)
        f.title=f:CreateFontString(nil,"OVERLAY","GameFontNormal")
        f.title:SetPoint("TOP",f,"TOP",0,-16);f.title:SetWidth(326)
        local function button(text,x,callback)
            local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
            b:SetWidth(145);b:SetHeight(32);b:SetPoint("BOTTOM",f,"BOTTOM",x,14)
            E:Text(b,text);b:SetScript("OnClick",callback)
        end
        button("Clear selected",-78,function() E:ClearSelectedAction() end)
        button("Done",78,function() f:Hide() end)
        f:SetScript("OnHide",function() E.selectedAction=nil end)
        f:RegisterEvent("PLAYER_REGEN_DISABLED");f:RegisterEvent("PLAYER_LEAVING_WORLD")
        f:SetScript("OnEvent",function() f:Hide() end)
        table.insert(UISpecialFrames,"ImitoLegacyActionEditor")
    end
    if self.NPC then self.NPC:Track(f) end
    self.selectedAction=nil;E:Text(f.title,"Tap the slot you want to clear");f:Show()
    self:UpdateStatus();self:Publish()
end
