-- 2.4.3 adapter: all casts/item use and combat paging stay in Blizzard's
-- SecureActionButton / SecureStateHeader. No Wrath restricted snippets.
local E=ImitoLegacy
local letters={"A","B","C"}
function E:GetBank()
    return self.header and tonumber(self.header:GetAttribute("state")) or 1
end
function E:Delegate(index,bank)
    bank=bank or self:GetBank()
    if bank==2 then return getglobal("MultiBarBottomLeftButton"..index) end
    if bank==3 then return getglobal("MultiBarBottomRightButton"..index) end
    local bonus=GetActionBarPage()==1 and GetBonusBarOffset()>0
    return getglobal((bonus and "BonusActionButton" or "ActionButton")..index)
end
function E:RawAction(index,bank)
    local delegate=self:Delegate(index,bank)
    return delegate and ActionButton_CalculateAction(delegate,"LeftButton")
end
local function isSpellAction(action)
    if not action then return false end
    local kind=GetActionInfo(action)
    return kind=="spell" or kind=="macro"
end
function E:Action(index)
    local action=self:RawAction(index)
    return isSpellAction(action) and action or nil
end
function E:ClearSpell(index)
    if self:Busy() or GetCursorInfo() then return end
    local action=self:Action(index)
    if action then PickupAction(action);ClearCursor();self:SyncSpellActions() end
end
function E:SyncSpellActions()
    if self:Busy() then self.actionsPending=true;return end
    self.actionsPending=false
    for index,button in ipairs(self.spells) do
        for bank=1,3 do
            local macro=""
            if bank~=1 then
                local button=self:Delegate(index,bank)
                if button and isSpellAction(self:RawAction(index,bank)) then macro="/click "..button:GetName().." LeftButton" end
            else
                local n=index
                local pages,bonuses={},{}
                for page=2,6 do if isSpellAction(n+(page-1)*12) then table.insert(pages,tostring(page)) end end
                for bonus=1,5 do if isSpellAction(n+(5+bonus)*12) then table.insert(bonuses,tostring(bonus)) end end
                -- Preconfigure every form/page outside combat. Secure macro
                -- conditions keep form switching working during combat and
                -- cannot delegate to a native slot containing a food/item.
                local clauses={}
                if table.getn(bonuses)>0 then table.insert(clauses,"[bonusbar:"..table.concat(bonuses,"/")..",bar:1] BonusActionButton"..n.." LeftButton") end
                local normal=isSpellAction(n) and "[bonusbar:0,bar:1]" or ""
                if table.getn(pages)>0 then normal=normal.."[bar:"..table.concat(pages,"/").."]" end
                if normal~="" then table.insert(clauses,normal.." ActionButton"..n.." LeftButton") end
                if table.getn(clauses)>0 then macro="/click "..table.concat(clauses,"; ") end
            end
            local key="*macrotext-"..letters[bank]
            if button:GetAttribute(key)~=macro then button:SetAttribute(key,macro) end
        end
    end
end
function E:Bindings()
    if self.bindingBusy or self:Busy() then return end
    self.bindingBusy=true
    ClearOverrideBindings(self.header)
    for i=1,6 do SetOverrideBindingClick(self.header,true,"F"..i,"ImitoLegacySpell"..i,"LeftButton") end
    for i=1,3 do SetOverrideBindingClick(self.header,true,"F"..(i+6),"ImitoLegacyItem"..i,"LeftButton") end
    SetOverrideBindingClick(self.header,true,"F10","ImitoLegacyBank","LeftButton")
    SetOverrideBindingClick(self.header,true,"ALT-F10","ImitoLegacyControllerBank1","LeftButton")
    SetOverrideBindingClick(self.header,true,"CTRL-F10","ImitoLegacyControllerBank2","LeftButton")
    SetOverrideBindingClick(self.header,true,"ALT-CTRL-SHIFT-F8","ImitoLegacyControllerBags","LeftButton")
    SetOverrideBindingClick(self.header,true,"F11","ImitoLegacyMenuButton","LeftButton")
    SetOverrideBindingClick(self.header,true,"F12","ImitoLegacyChatButton","LeftButton")
    local keys={A="TURNLEFT",D="TURNRIGHT",NUMPADMINUS="TOGGLERUN",W="MOVEFORWARD",S="MOVEBACKWARD",Q="STRAFELEFT",E="STRAFERIGHT",
        SPACE="JUMP",TAB="TARGETNEARESTENEMY",NUMPADMULTIPLY="TOGGLEAUTORUN",NUMPADDIVIDE="TURNORACTION"}
    for key,action in pairs(keys) do SetOverrideBinding(self.header,true,key,action) end
    self.bindingBusy=false
end
local function attach(button)
    button:RegisterForClicks("AnyUp")
    button:SetAttribute("*statebutton*","1:A;2:B;3:C")
    E.header:SetAttribute("addchild",button)
end
local function receiveSpell(button)
    if E:Busy() then E:Message("Assign actions outside combat.");return end
    local kind=GetCursorInfo()
    if kind=="item" then E:Message("Put food and items in one of the three item slots.");return true end
    if kind=="spell" or kind=="macro" then
        local slot=E:RawAction(button.slot)
        if slot then
            PlaceAction(slot);ClearCursor();E.dirty=true
            if E.TouchTutorial and GetActionInfo(slot)==kind then E.TouchTutorial:Notify(kind,button.slot) end
        end
        return true
    end
end
local function suppressAction(button)
    local key="*type-"..letters[E:GetBank()]
    button.restoreType={key,button:GetAttribute(key)}
    button:SetAttribute(key,nil)
end
local function restoreAction(button)
    if button.restoreType and not E:Busy() then
        button:SetAttribute(button.restoreType[1],button.restoreType[2]);button.restoreType=nil
    end
end
function E:ConfigureItem(button)
    if self:Busy() then return end
    for bank=1,3 do
        local id=tonumber(self.db.items[bank][button.slot])
        button:SetAttribute("*type-"..letters[bank],id and "item" or nil)
        button:SetAttribute("*item-"..letters[bank],id and ("item:"..id) or nil)
    end
end
function E:CreateActions()
    self.header=CreateFrame("Frame","ImitoLegacyActions",UIParent,"SecureStateHeaderTemplate")
    self.header:SetAttribute("state",tostring(math.max(1,math.min(3,tonumber(self.db.bank) or 1))))
    self.header.StateChanged=function(_,state) E.db.bank=tonumber(state) or 1;E.dirty=true end
    self.spells={};self.items={}
    for i=1,11 do
        local b=self:Circle("ImitoLegacySpell"..i,"SecureActionButtonTemplate");b.slot=i
        for bank=1,3 do
            b:SetAttribute("*type-"..letters[bank],"macro")
            b:SetAttribute("*macrotext-"..letters[bank],"")
        end
        b:RegisterForDrag("LeftButton")
        b:SetScript("OnReceiveDrag",function() receiveSpell(this) end)
        b:SetScript("OnDragStart",function() local action=E:Action(this.slot);if action and not E:Busy() then PickupAction(action) end end)
        b:SetScript("PreClick",function()
            if not E:Busy() and (receiveSpell(this) or E:SelectAction("spell",this.slot)) then suppressAction(this) end
        end)
        b:SetScript("PostClick",function() restoreAction(this) end)
        attach(b);self.spells[i]=b
    end
    for i=1,3 do
        local b=self:Circle("ImitoLegacyItem"..i,"SecureActionButtonTemplate","FlatItem.tga");b.slot=i
        b.iconScale,b.iconInset=.76,2/64
        self:ConfigureItem(b)
        local function receive()
            if E:Busy() then E:Message("Assign items outside combat.");return end
            local kind,id=GetCursorInfo()
            if kind=="item" and tonumber(id) then
                E.db.items[E:GetBank()][this.slot]=tonumber(id)
                E:ConfigureItem(this);ClearCursor();E.dirty=true;return true
            end
        end
        b:SetScript("OnReceiveDrag",receive)
        b:SetScript("PreClick",function()
            if not E:Busy() and (receive() or E:SelectAction("item",this.slot)) then suppressAction(this) end
        end)
        b:SetScript("PostClick",function() restoreAction(this) end)
        attach(b);self.items[i]=b
    end
    self.bankButton=CreateFrame("Button","ImitoLegacyBank",UIParent,"SecureActionButtonTemplate")
    self.bankButton:SetFrameStrata("LOW");self.bankButton:SetFrameLevel(15)
    self.bankButton:SetNormalTexture(self.ART.."FlatPill.tga")
    self.bankButton:SetAttribute("newstate","1:2;2:3;3:1")
    self.bankButton:RegisterForClicks("LeftButtonUp");self.header:SetAttribute("addchild",self.bankButton)
    self.directBanks={}
    for bank=1,2 do
        local button=CreateFrame("Button","ImitoLegacyControllerBank"..bank,UIParent,"SecureActionButtonTemplate")
        button:SetAttribute("newstate","1:"..bank..";2:"..bank..";3:"..bank)
        button:RegisterForClicks("LeftButtonUp");button:EnableMouse(false)
        self.header:SetAttribute("addchild",button);self.directBanks[bank]=button
    end
    self.controllerBags=CreateFrame("Button","ImitoLegacyControllerBags",UIParent)
    self.controllerBags:SetScript("OnClick",function() OpenAllBags() end)
    self.controllerBags:EnableMouse(false)
    self.bankLabels={}
    for i=1,3 do
        local label=self.bankButton:CreateFontString(nil,"OVERLAY","GameFontNormal")
        label:SetPoint("CENTER",self.bankButton,"CENTER",(i-2)*32,0);label:SetText(letters[i]);self.bankLabels[i]=label
    end
end
local function cooldown(button,start,duration,small)
    local left=(start or 0)+(duration or 0)-GetTime()
    local text=left>1.5 and tostring(math.ceil(left)) or ""
    if text~=button.lastTimer then button.lastTimer=text;button.timer:SetText(text) end
    if not button.fontSized then
        local font,_,flags=button.timer:GetFont()
        if font then button.timer:SetFont(font,small and 12 or 20,flags) end
        button.fontSized=true
    end
end
function E:Refresh()
    if self.dirty or self.actionsPending then self:SyncSpellActions() end
    local bank=self:GetBank()
    for i,b in ipairs(self.spells) do
        if i>6 and not self:IsSecondSpellRowEnabled() then break end
        local action=self:Action(i)
        b:SetIcon(action and GetActionTexture(action))
        local count=action and GetActionCount(action) or 0
        local label=count>1 and tostring(count) or ""
        if b.lastCount~=label then b.count:SetText(label);b.lastCount=label end
        local start,duration
        if action then start,duration=GetActionCooldown(action) end
        cooldown(b,start,duration,false)
    end
    for i,b in ipairs(self.items) do
        local id=tonumber(self.db.items[bank][i]);local texture
        if id then local _,_,_,_,_,_,_,_,_,icon=GetItemInfo(id);texture=icon end
        b:SetIcon(texture)
        local count=id and GetItemCount(id) or 0
        local label=count>0 and tostring(count) or ""
        if b.lastCount~=label then b.count:SetText(label);b.lastCount=label end
        local start,duration
        if id then start,duration=GetItemCooldown(id) end
        cooldown(b,start,duration,true)
    end
    if self.lastBank~=bank then
        self.lastBank=bank
        for i,label in ipairs(self.bankLabels) do
            if i==bank then label:SetTextColor(1,.91,.45);label:SetShadowColor(1,.6,.12,1)
            else label:SetTextColor(.5,.47,.36);label:SetShadowColor(0,0,0,1) end
        end
    end
    self.dirty=false
end
