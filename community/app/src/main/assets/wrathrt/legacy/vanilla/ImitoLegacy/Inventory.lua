local E=ImitoLegacy
local I={};E.Inventory=I
local function changed(s)
    return not s or GetContainerItemLink(s.bag,s.slot)~=s.link
end
function I:Close() if self.frame then self.frame:Hide() end end
function I:Act(action)
    if action=="Delete" then self:RequestDelete();return end
    local s=self.selection
    if changed(s) then self:Close();return end
    local _,_,locked=GetContainerItemInfo(s.bag,s.slot)
    if locked then E:Message("This item is busy. Try again.");return end
    if action=="Details" then E.ItemDetails:Show(s);self:Close();return end
    if action=="Chat" then self:Close();E:LinkItemInChat(s.link);return end
    if action=="Move" then
        if (E.Cursor and E.Cursor()) or CursorHasItem() or CursorHasSpell() or SpellIsTargeting() then
            E:Message("Finish the current action before moving another item.");return
        end
        self:Close();E.cursor={kind="item",id=s.id};PickupContainerItem(s.bag,s.slot)
        E:Message("Tap a bag slot to move or swap the item, or an equipment slot to equip it.");return
    end
    if action=="Assign" then self:ShowSlots(s);return end
    if action=="Use" then
        local _,_,_,_,_,_,_,_,equip=E.ItemInfo(s.id)
        if equip=="INVTYPE_BAG" then self:ShowBagSlots();return end
    end
    if CursorHasItem() or CursorHasSpell() or SpellIsTargeting() then return end
    if TradeFrame:IsVisible() or BankFrame:IsVisible() then E:Message("Finish trading or banking first.");return end
    local merchant=MerchantFrame:IsVisible()
    if action=="Sell" then
        if not merchant or MerchantFrame.selectedTab==2 then E:Message("Open the merchant's Buy tab to sell.");return end
    elseif merchant then E:Message("Close the merchant to use this item, or choose Sell.");return end
    self:Close();UseContainerItem(s.bag,s.slot)
end
function I:Initialize()
    if self.frame then return end
    local f=E:Dialog("ImitoLegacyItemMenu","Item",480,340);self.frame=f;self.rows={}
    f.title=f:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
    f.title:SetPoint("TOP",f,"TOP",0,-52);f.title:SetWidth(430)
    for i,entry in ipairs({{"Item details / Compare","Details"},{"Use / Read","Use"},
        {"Sell","Sell"},{"Assign to quick slot...","Assign"},{"Link in chat","Chat"},{"Move","Move"},
        {"Delete item...","Delete"},{"Cancel","Cancel"}}) do
        local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate");b.action=entry[2];b.label=entry[1]
        b:SetWidth(430);b:SetHeight(34);E:Text(b,entry[1])
        b:SetScript("OnClick",function() if this.action=="Cancel" then I:Close() else I:Act(this.action) end end)
        self.rows[i]=b
    end
    f:RegisterEvent("MERCHANT_CLOSED");f:RegisterEvent("PLAYER_REGEN_DISABLED")
    f:SetScript("OnEvent",function() I:Close() end)
    f:Hide()
end
function I:Show(selection)
    if changed(selection) then return end
    self:Initialize();self.selection=selection
    local name,_,_,_,_,_,_,_,equip=E.ItemInfo(selection.id);if name then self.frame.title:SetText(name) else E:Text(self.frame.title,"Item") end
    local row=0
    for _,b in ipairs(self.rows) do
        if E.Text then E:Text(b,b.label) else b:SetText(b.label) end
        b:SetScript("OnClick",function() if this.action=="Cancel" then I:Close() else I:Act(this.action) end end)
        if b.action=="Use" then
            E:Text(b,equip=="INVTYPE_BAG" and "Equip bag" or
                (equip and equip~="" and "Equip" or "Use / Read"))
        end
        local available=(b.action~="Sell" or MerchantFrame:IsVisible()) and
            (b.action~="Delete" or (self.CanDelete and self:CanDelete()))
        if available then
            b:ClearAllPoints();b:SetPoint("TOP",self.frame,"TOP",0,-84-row*40);b:Show();row=row+1
        else b:Hide() end
    end
    self.frame:SetHeight(98+row*40);self.frame:Show()
end
function I:RenderBagChoices(rows,subtitle)
    for _,b in ipairs(self.rows) do b:Hide() end
    E:Text(self.frame.title,subtitle)
    for index,row in ipairs(rows) do
        local b=self.rows[index]
        E:Text(b,row[1]);b:SetScript("OnClick",row[2])
        b:ClearAllPoints();b:SetPoint("TOP",self.frame,"TOP",0,-84-(index-1)*40);b:Show()
    end
    self.frame:SetHeight(98+table.getn(rows)*40);self.frame:Show()
end

-- Native bag-slot clicks use PutItemInBag in all three client families.
-- Keep ownership until the final click; never move contents or clear a cursor.
-- Quivers/ammo pouches are container inventory type INVTYPE_BAG too; their
-- localised class/subclass names never select a slot or bypass native rules.
function I:ValidateBagSelection(expected, target, targetLink)
    local s=self.selection
    if not expected or s~=expected or s.bag<0 or s.bag>4 or s.slot<1 then return false end
    local combat=(E.Busy and E:Busy()) or (InCombatLockdown and InCombatLockdown())
    -- The1.12 adapter reconciles native drops and retains its explicit macro cursor.
    local readCursor=E.Cursor or GetCursorInfo
    local cursor=(readCursor and readCursor()) or CursorHasItem() or CursorHasSpell() or
        (SpellIsTargeting and SpellIsTargeting())
    if combat or cursor then E:Message("Finish the current action before equipping a bag.");return false end
    if (MerchantFrame and MerchantFrame:IsVisible()) or (BankFrame and BankFrame:IsVisible()) or
            (TradeFrame and TradeFrame:IsVisible()) then
        E:Message("Close the merchant, bank or trade window first.");return false
    end
    local _,_,locked=GetContainerItemInfo(s.bag,s.slot)
    local _,_,_,_,_,_,_,_,equip=E.ItemInfo(s.id)
    if locked or GetContainerItemLink(s.bag,s.slot)~=s.link or equip~="INVTYPE_BAG" then
        E:Message("The selected bag changed or is busy. Tap it again.");return false
    end
    if target then
        if type(target)~="number" or target<1 or target>4 or target~=math.floor(target) then return false end
        local inv=ContainerIDToInventoryID(target)
        if GetInventoryItemLink("player",inv)~=targetLink or IsInventoryItemLocked(inv) then
            E:Message("That bag slot changed or is busy. Select it again.");return false
        end
    end
    return true
end

function I:EquipBag(expected,target,targetLink)
    if type(target)~="number" then return end
    if not self:ValidateBagSelection(expected,target,targetLink) then return end
    self:Close()
    PickupContainerItem(expected.bag,expected.slot)
    if CursorHasItem() then PutItemInBag(ContainerIDToInventoryID(target)) end
    -- Client/server rules handle capacity and specialised bags. A rejected
    -- swap (or a displaced bag) stays on the native cursor, never discarded.
    if CursorHasItem() then E:Message("An item is on the cursor. Place it in a bag slot or cancel normally.") end
end

function I:ChooseBagSlot(expected,target,targetLink)
    if type(target)~="number" then return end
    if not self:ValidateBagSelection(expected,target,targetLink) then return end
    if not targetLink then self:EquipBag(expected,target,nil);return end
    local name=E.ItemInfo(E.ItemID(targetLink)) or ("bag in slot "..target)
    self:RenderBagChoices({
        {"Replace bag",function() I:EquipBag(expected,target,targetLink) end},
        {"Cancel",function() I:Close() end}
    },"Replace "..name.." with "..(expected.name or "the selected bag").."?")
end

function I:ShowBagSlots()
    local expected=self.selection
    if not self:ValidateBagSelection(expected) then return end
    local rows={}
    for bag=1,4 do
        local target=bag
        local link=GetInventoryItemLink("player",ContainerIDToInventoryID(target))
        local name=link and (E.ItemInfo(E.ItemID(link)) or "Occupied") or "Empty"
        rows[table.getn(rows)+1]={"Bag slot "..target.." - "..name,function() I:ChooseBagSlot(expected,target,link) end}
    end
    rows[table.getn(rows)+1]={"Cancel",function() I:Close() end}
    self:RenderBagChoices(rows,"Choose a bag slot; replacement asks for confirmation")
end

function I:ShowSlots(selection)
    if E:Busy() then E:Message("Assign items outside combat.");return end
    self:Close()
    local f=self.slots
    if not f then
        f=E:Dialog("ImitoLegacyItemSlots","Choose an item slot",460,260);self.slots=f
        for bank=1,3 do for slot=1,3 do
            local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate");b.bank,b.slot=bank,slot
            b:SetWidth(120);b:SetHeight(40);b:SetPoint("TOPLEFT",f,"TOPLEFT",26+(slot-1)*142,-56-(bank-1)*52)
            b:SetText(({"A","B","C"})[bank].." "..slot)
            b:SetScript("OnClick",function()
                local s=I.selection
                if E:Busy() or changed(s) then I.slots:Hide();return end
                E.db.items[this.bank][this.slot]=s.id;E.dirty=true;I.slots:Hide();I:Close()
                if E.TouchTutorial then E.TouchTutorial:Notify("item",this.slot) end
            end)
        end end
        local close=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
        close:SetWidth(150);close:SetHeight(32);close:SetPoint("BOTTOM",f,"BOTTOM",0,12);E:Text(close,"Cancel")
        close:SetScript("OnClick",function() I.slots:Hide() end)
    end
    f:Show()
end
function I:InstallBagButton(b)
        if b and not b.imitoItemHook then
            b.imitoItemHook=true;local old=b:GetScript("OnClick")
            b:SetScript("OnClick",function()
                -- Bagnon can show another character's cached inventory. Those
                -- entries are links, not live bag slots; keep their own handler.
                if this.isLink or (E.NativeBars and E.NativeBars.source=="Bags") or E.Modified() or CursorHasItem() or CursorHasSpell() or SpellIsTargeting() then if old then old() end;return end
                local bag,index=this:GetParent():GetID(),this:GetID();local link=GetContainerItemLink(bag,index)
                if link then I:Show({bag=bag,slot=index,link=link,id=E.ItemID(link)}) elseif old then old() end
            end)
            E:Hook(b,"OnDragStart",function()
                if not this.isLink then E.cursor={kind="item",id=E.ItemID(GetContainerItemLink(this:GetParent():GetID(),this:GetID()))} end
            end)
        end
end
function I:InstallNativeButtons()
    for bagFrame=1,13 do for slot=1,36 do
        self:InstallBagButton(getglobal("ContainerFrame"..bagFrame.."Item"..slot))
    end end
    -- Bagnon can build the first inventory before our ADDON_LOADED event.
    -- Its constructor hooks cover later bags; catch existing buttons once here.
    for _,name in ipairs({"Bagnon","Banknon"}) do
        local slot=1
        while getglobal(name.."Item"..slot) do
            self:InstallBagButton(getglobal(name.."Item"..slot));slot=slot+1
        end
    end
    if E.ItemDetails then E.ItemDetails:InstallEquipmentButtons() end
end
function I:SuppressPickupClick(frame)
    -- Called during OnMouseDown; suppress only this mouse release, preserving
    -- the native drag handler and subsequent clicks.
    if frame.imitoSuppressed then return end
    local original=frame:GetScript("OnClick");frame.imitoSuppressed=true
    frame:SetScript("OnClick",function() this:SetScript("OnClick",original);this.imitoSuppressed=nil end)
end
local events=CreateFrame("Frame");events:RegisterEvent("PLAYER_LOGIN");events:RegisterEvent("ADDON_LOADED")
events:SetScript("OnEvent",function() I:InstallNativeButtons() end)
