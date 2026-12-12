-- Native 1.12 action APIs. Spell slots accept spells/macros only; item slots
-- resolve bag positions at use time, so moving a stack cannot use another item.
local E=ImitoLegacy
BINDING_HEADER_IMITOCONTROLS="WoW Imito Touch UI"
local letters={"A","B","C"}
function E:GetBank() return self.db and self.db.bank or 1 end
function E:SetBank(bank)
    self.db.bank=math.max(1,math.min(3,tonumber(bank) or 1));self.dirty=true
end
function E:Bindings()
    if self.bindingUpdate then return end
    self.bindingUpdate=true
    local function bind(key,action)
        if GetBindingAction(key)~=action then SetBinding(key,action) end
    end
    for i=1,6 do bind("F"..i,"IMITOSPELL"..i) end
    for i=1,3 do bind("F"..(i+6),"IMITOITEM"..i) end
    bind("F10","IMITOBANK");bind("F11","IMITOMENU");bind("F12","IMITOCHAT")
    bind("ALT-F10","IMITOBANKA");bind("CTRL-F10","IMITOBANKB")
    bind("ALT-CTRL-SHIFT-F8","IMITOBAGS")
    for key,action in pairs({A="TURNLEFT",D="TURNRIGHT",NUMPADMINUS="TOGGLERUN",W="MOVEFORWARD",S="MOVEBACKWARD",Q="STRAFELEFT",E="STRAFERIGHT",
        SPACE="JUMP",TAB="TARGETNEARESTENEMY",NUMPADMULTIPLY="TOGGLEAUTORUN",NUMPADDIVIDE="TURNORACTION"}) do bind(key,action) end
    self.bindingUpdate=false
    -- Do not SaveBindings: disabling the addon restores the player's saved keys.
end
function E:RawAction(index,bank)
    bank=bank or self:GetBank()
    if bank==2 then return 60+index end
    if bank==3 then return 48+index end
    local bonus=CURRENT_ACTIONBAR_PAGE==1 and GetBonusBarOffset()>0
    return ActionButton_GetPagedID(getglobal((bonus and "BonusActionButton" or "ActionButton")..index))
end
-- Early versions stored mobile-only spells per character. Fill empty desktop
-- slots once, keeping the original table and any existing desktop assignments.
function E:MigrateMobileSpells()
    if self.db.nativeSpellBars or self:Busy() or E.Cursor() then return end
    for bank,entries in ipairs(self.db.spells or {}) do
        for index=1,11 do
            local entry=entries[index]
            local action=({0,60,48})[bank]+index
            if entry and not HasAction(action) then
                if entry.kind=="spell" then
                    local id=self:FindSpell(entry.name,entry.rank)
                    if id then PickupSpell(id,BOOKTYPE_SPELL);PlaceAction(action);ClearCursor() end
                elseif entry.kind=="macro" then
                    local id=GetMacroIndexByName(entry.name)
                    if id and id>0 then PickupMacro(id);PlaceAction(action);ClearCursor() end
                end
            end
        end
    end
    self.db.nativeSpellBars=true
end
function E:AssignCursor(index)
    if CursorHasItem() then self:Message("Put food and items in one of the three item slots.");return true end
    if not E.Cursor() then return false end
    if self:Busy() then self:Message("Assign actions outside combat.");return true end
    local kind=E.Cursor()
    PlaceAction(self:RawAction(index));ClearCursor();self.dirty=true
    if self.TouchTutorial then self.TouchTutorial:Notify(kind,index) end
    return true
end
function E:PressSpell(index)
    if self:AssignCursor(index) then return end
    if self:SelectAction("spell",index) then return end
    local action=self:RawAction(index)
    if HasAction(action) then UseAction(action) end
end
function E:ClearSpell(index)
    if self:Busy() or E.Cursor() then return end
    local action=self:RawAction(index)
    if HasAction(action) then PickupAction(action);ClearCursor();self.dirty=true end
end
function E:PressItem(index)
    if CursorHasItem() then
        local c=self.cursor
        if c and c.id and not self:Busy() then self.db.items[self:GetBank()][index]=c.id;self.cursor=nil;ClearCursor();self.dirty=true end
        return
    end
    if self:SelectAction("item",index) then return end
    local id=tonumber(self.db.items[self:GetBank()][index]);if not id then return end
    self:RebuildBags()
    local item=self.bagItems[id]
    if not item or not item.bag then return end
    -- Never silently sell a quick-slot item while visiting a merchant.
    if MerchantFrame:IsVisible() then self:Message("Use the inventory's Sell button while trading.");return end
    UseContainerItem(item.bag,item.slot)
end
function E:ConfigureItem() self.dirty=true end
function E:SyncSpellActions() self.actionsPending=false end
function E:CreateActions()
    self.db.bank=math.max(1,math.min(3,tonumber(self.db.bank) or 1))
    self.spells={};self.items={}
    for i=1,11 do
        local b=self:Circle("ImitoLegacySpell"..i);b.slot=i
        b:RegisterForClicks("LeftButtonUp");b:RegisterForDrag("LeftButton")
        b:SetScript("OnClick",function() E:PressSpell(this.slot) end)
        b:SetScript("OnDragStart",function()
            if E:Busy() or E.Cursor() then return end
            local action=E:RawAction(this.slot)
            local macro=GetActionText(action)
            if HasAction(action) then
                PickupAction(action)
                if macro then E.cursor={kind="macro",name=macro} end
            end
        end)
        b:SetScript("OnReceiveDrag",function() E:AssignCursor(this.slot) end)
        self.spells[i]=b
    end
    for i=1,3 do
        local b=self:Circle("ImitoLegacyItem"..i,nil,"FlatItem.tga");b.slot=i
        b.iconScale,b.iconInset=.76,2/64
        b:RegisterForClicks("LeftButtonUp");b:SetScript("OnClick",function() E:PressItem(this.slot) end)
        b:SetScript("OnReceiveDrag",function() if CursorHasItem() then E:PressItem(this.slot) end end)
        self.items[i]=b
    end
    self.bankButton=CreateFrame("Button","ImitoLegacyBank",UIParent)
    self.bankButton:SetFrameStrata("LOW");self.bankButton:SetFrameLevel(15)
    self.bankButton:SetNormalTexture(self.ART.."FlatPill.tga")
    self.bankButton:SetScript("OnClick",function() E:SetBank(math.mod(E:GetBank(),3)+1) end)
    self.bankLabels={}
    for i=1,3 do local label=self.bankButton:CreateFontString(nil,"OVERLAY","GameFontNormal");label:SetText(letters[i]);self.bankLabels[i]=label end
    self:RebuildBags()
end
local function timer(button,start,duration,small)
    local left=(start or 0)+(duration or 0)-GetTime()
    local text=left>1.5 and tostring(math.ceil(left)) or ""
    if text~=button.lastTimer then button.lastTimer=text;button.timer:SetText(text) end
    if not button.fontSized then local font,_,flags=button.timer:GetFont();if font then button.timer:SetFont(font,small and 12 or 20,flags) end;button.fontSized=true end
end
function E:Refresh()
    self:EnsureBags()
    local bank=self:GetBank()
    if self.world and not self.db.nativeSpellBars then self:MigrateMobileSpells() end
    for i,b in ipairs(self.spells) do
        if i>6 and not self:IsSecondSpellRowEnabled() then break end
        local action=self:RawAction(i,bank)
        local start,duration=GetActionCooldown(action)
        b:SetIcon(GetActionTexture(action));timer(b,start,duration,false)
    end
    for i,b in ipairs(self.items) do
        local id=tonumber(self.db.items[bank][i]);local item=id and self.bagItems[id]
        local texture=item and item.texture
        if not texture and id then local _,_,_,_,_,_,_,_,_,icon=E.ItemInfo(id);texture=icon end
        b:SetIcon(texture)
        local count=item and item.count or 0;local text=count>0 and tostring(count) or ""
        if b.lastCount~=text then b.count:SetText(text);b.lastCount=text end
        local start,duration=E.ItemCooldown(id);timer(b,start,duration,true)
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
