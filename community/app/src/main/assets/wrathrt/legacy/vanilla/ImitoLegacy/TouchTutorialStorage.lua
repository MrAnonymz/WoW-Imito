-- Keep the original SavedVariables table, version and numeric step format.
local E=WoWImito or ImitoLegacy
local T=E.TouchTutorial
local steps=T.steps
function T:Saved()
    if type(E.db.touchTutorial)~="table" then E.db.touchTutorial={} end
    return E.db.touchTutorial
end
function T:BeforeSaveReload()
    if not self.visible or self.prompt then return end
    local save=self:Saved();local step=steps[self.index]
    if step and step.practice=="layout" then
        local p=E.db.controlLayout and E.db.controlLayout[17]
        local current=p and tostring(p[1])..":"..tostring(p[2]) or "default"
        if current~=self.beforeMovement then save.step=math.min(table.getn(steps),self.index+1) end
    end
    if step and step.practice=="appearance" and E:GetTouchScale()~=self.beforeScale then save.step=math.min(table.getn(steps),self.index+1) end
    if step and step.practice=="rows" and self.rowsShown and self.rowsHidden then save.step=math.min(table.getn(steps),self.index+1) end
    save.resumeAfterSave=true
end
