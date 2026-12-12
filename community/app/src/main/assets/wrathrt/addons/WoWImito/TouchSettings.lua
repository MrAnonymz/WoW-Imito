local E = WoWImito

function E:SetSecondSpellRow(enabled)
    if InCombatLockdown() then self:Message("Change UI after combat."); return false end
    self.db.secondSpellRow = not not enabled
    if self.Actions then
        self.Actions.selected = nil
        self.Actions.presentationHidden = nil
    end
    self:RequestLayout()
    if self.Actions then self.Actions:SetInterfaceOpen(self.Actions.interfaceOpen); self.Actions:Refresh() end
    if self.LayoutEditor then self.LayoutEditor:RefreshHandles() end
    self:UpdateBridge()
    return true
end

function E:SetTouchScale(value)
    if InCombatLockdown() then self:Message("Change UI size after combat."); return false end
    value = tonumber(value)
    if not value or value ~= value then return false end
    self.db.touchScale = math.max(.5, math.min(1.25, math.floor(value * 100 + .5) / 100))
    self:RequestLayout()
    self:UpdateBridge()
    if self.sizeDialog then self.sizeDialog.value:SetText(math.floor(self:GetTouchScale()*100+.5).."%") end
    return true
end

function E:ShowTouchSize()
    self.LayoutEditor:Open()
end
