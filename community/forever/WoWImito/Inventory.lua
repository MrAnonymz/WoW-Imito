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
-- Touch actions for real bag items. Destruction always uses the native confirmation.
local E = WoWImito
local I = {}
E.Inventory = I

local function shown(frame) return frame and frame:IsShown() end

-- The original bag button owns native use/equip/vendor confirmations. Keep
-- its exact right-click path instead of resolving equipment again by name.
-- Modern clients have different secure-click rules and keep their item path.
function I:NativeUseButton(selection)
    if WoWImitoForever then return end
    local button=selection and selection.button
    local name=button and button.GetName and button:GetName()
    if type(name)~="string" or not (string.match(name,"^ContainerFrame%d+Item%d+$") or
            string.match(name,"^BagnonItemSlot%d+$")) or _G[name]~=button then return end
    if not button.GetScript or not button:GetScript("OnClick") then return end
    return name
end

function I:NativeUseButtonMatches(selection,name)
    if self:NativeUseButton(selection)~=name then return false end
    local button=selection.button
    local parent=button.GetParent and button:GetParent()
    return button:IsVisible() and parent and parent:GetID()==selection.bag and
        button:GetID()==selection.slot and not (button.IsCached and button:IsCached())
end

function I:InstallNativeButtons()
    for bag=1,13 do for slot=1,MAX_CONTAINER_ITEMS or 36 do
        local button=_G["ContainerFrame"..bag.."Item"..slot]
        if button then self:InstallBagButton(button) end
    end end
    if E.ItemDetails then E.ItemDetails:InstallEquipmentButtons() end
end

function I:Close()
    if self.frame and not InCombatLockdown() then self.frame:Hide() end
    self.selection = nil
    if E.UI then E.UI:Publish() end
end

function I:InstallBagButton(button)
    if button.imitoMenuHook or InCombatLockdown() then return end
    button.imitoMenuHook = true
    -- Native 3.3.5 bag buttons are not explicitly protected: restricted
    -- wrappers skip their snippets. Do not replace/call the native OnClick.
    -- Consume only the menu-opening left press, before its pickup click.
    button:HookScript("OnMouseDown",function(frame,mouseButton)
        if I.CancelDeleteRequest then I:CancelDeleteRequest() end
        if E.touchUI and mouseButton=="LeftButton" and not InCombatLockdown() and
            I:HandleClick(frame,mouseButton) then I:SuppressPickupClick(frame) end
    end)
end

function I:SuppressPickupClick(button)
    self.pendingClicks=self.pendingClicks or {}
    self.pendingClicks[button]=true
    button:RegisterForClicks()
    if not self.clickRestore then self.clickRestore=CreateFrame("Frame") end
    -- Active only during this press. Restore after release, never inside
    -- OnMouseUp (which runs before OnClick). No permanent update/poll loop.
    self.clickRestore:SetScript("OnUpdate",function(frame)
        if IsMouseButtonDown("LeftButton") then return end
        for item in pairs(I.pendingClicks) do
            item:RegisterForClicks("LeftButtonUp","RightButtonUp")
            I.pendingClicks[item]=nil
        end
        frame:SetScript("OnUpdate",nil)
    end)
end

function I:Validate()
    local s = self.selection
    if not s then return false end
    if InCombatLockdown() then
        E:Message("Use your quick slots during combat. Item setup is available after combat.")
        self:Close(); return false
    end
    local _, _, locked = GetContainerItemInfo(s.bag, s.slot)
    if GetContainerItemLink(s.bag, s.slot) ~= s.link or locked or GetCursorInfo() then
        E:Message("The item changed or is busy. Tap it again.")
        self:Close(); return false
    end
    return true
end

function I:Act(action, target, bank)
    if not self:Validate() then return end
    local s = self.selection
    if action == "delete" then self:RequestDelete();return end
    if action == "bags" then self:ShowBagSlots(); return end
    if action == "quick" then self:ShowQuickSlots(); return end
    if action == "details" then
        self:Close();E.ItemDetails:Show(s);return
    end
    if action == "socket" then E.ItemDetails:OpenSockets(s);return end
    if action == "chat" then
        self:Close();E:LinkItemInChat(s.link);return
    end
    self:Close()
    if action == "equip" then
        PickupContainerItem(s.bag, s.slot)
        if CursorHasItem() then AutoEquipCursorItem() end
    elseif action == "assign" then
        E.Actions:AssignItemID(target, s.id, bank)
        local items=E.Actions and E.Actions:GetItems(bank) or E.db.items[bank]
        if E.TouchTutorial and items[target]==s.id then E.TouchTutorial:Notify("item",target) end
    elseif action == "move" then
        PickupContainerItem(s.bag, s.slot)
        E:Message("Tap a bag slot to move or swap the item, or an equipment slot to equip it.")
    end
end

function I:Render(rows, subtitle)
    local f = self.frame
    for _, b in ipairs(self.buttons) do b:Hide() end
    local step = math.min(60, 660 / math.max(1,#rows))
    local height = 112 + #rows * step
    E:Point(f, 566, math.max(120, (941-height)/2), 540, height)
    if E.NPC then E.NPC:Track(f) end
    f.title:SetText(self.selection.name)
    f.icon:SetTexture(self.selection.texture)
    E:Text(f.subtitle,subtitle or "Choose an action")
    local sx, sy = UIParent:GetWidth()/1672, UIParent:GetHeight()/941
    for index, row in ipairs(rows) do
        local b = self.buttons[index]
        if not b then
            b = CreateFrame("Button", nil, f, "UIPanelButtonTemplate,SecureActionButtonTemplate")
            b:RegisterForClicks("LeftButtonUp")
            self.buttons[index] = b
        end
        b:ClearAllPoints(); b:SetPoint("TOPLEFT", f, "TOPLEFT", 16*sx, -(96+(index-1)*step)*sy)
        b:SetWidth(508*sx); b:SetHeight((step-8)*sy)
        if E.Text then E:Text(b,row[1]) else b:SetText(row[1]) end
        b:SetAttribute("type",nil); b:SetAttribute("item",nil);b:SetAttribute("macrotext",nil)
        local secureUse = row[3]
        local sell = secureUse == "sell"
        local expected = self.selection
        local nativeName = secureUse and self:NativeUseButton(expected)
        local actionType = (nativeName or sell) and "macro" or "item"
        if nativeName then
            b:SetAttribute("type","macro")
            b:SetAttribute("macrotext","/click "..nativeName.." RightButton")
        elseif sell then
            -- The secure item action equips gear before considering the vendor.
            -- Native /use bag slot goes through UseContainerItem and sells it.
            b:SetAttribute("type","macro");b:SetAttribute("macrotext","/use "..expected.bag.." "..expected.slot)
        elseif secureUse then b:SetAttribute("type","item"); b:SetAttribute("item",expected.bag.." "..expected.slot) end
        b:SetScript("PreClick",function(button)
            if InCombatLockdown() then return end
            if secureUse then
                local merchant = shown(MerchantFrame)
                local valid = I.selection == expected and I:Validate() and not shown(BankFrame) and not shown(TradeFrame) and
                    (not nativeName or I:NativeUseButtonMatches(expected,nativeName)) and
                    ((sell and merchant and MerchantFrame.selectedTab==1) or (not sell and not merchant))
                button:SetAttribute("type",valid and actionType or nil)
                if not valid then E:Message("Close other item windows and select the item again.") end
            end
        end)
        b:SetScript("PostClick",function()
            if InCombatLockdown() then return end
            if secureUse then I:Close() elseif row[2] then row[2]() end
        end)
        b:Show()
    end
    GameTooltip:Hide(); f:Show()
    if E.UI then E.UI:Publish() end
end

function I:ShowQuickSlots()
    local rows = {}
    for bank = 1, 3 do
        for slot = 1, 3 do
            local target, targetBank = slot, bank
            rows[#rows+1] = {string.char(64+bank).." - Quick slot "..slot,
                function() I:Act("assign", target, targetBank) end}
        end
    end
    rows[#rows+1] = {"Cancel", function() I:Close() end}
    self:Render(rows, "Choose an item slot in set A, B or C")
end

function I:RenderBagChoices(rows,subtitle)
    self:Render(rows,subtitle)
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
    local _,_,_,_,_,_,_,_,equip=GetItemInfo(s.link)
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
    local name=GetItemInfo(targetLink) or ("bag in slot "..target)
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
        local name=link and (GetItemInfo(link) or "Occupied") or "Empty"
        rows[#rows+1]={"Bag slot "..target.." - "..name,function() I:ChooseBagSlot(expected,target,link) end}
    end
    rows[#rows+1]={"Cancel",function() I:Close() end}
    self:RenderBagChoices(rows,"Choose a bag slot; replacement asks for confirmation")
end

function I:HandleClick(button, mouseButton)
    if E.NativeBars and E.NativeBars.source=="Bags" then return false end
    if mouseButton ~= "LeftButton" or GetCursorInfo() or IsModifiedClick() or
        SpellCanTargetItem() or (E.state and E.state.editMode) or
        shown(ItemSocketingFrame) then return false end
    if button.IsCached and button:IsCached() then return false end
    local bag, slot = button:GetBagID(), button:GetID()
    if bag < 0 or bag > 4 then return false end
    local link = GetContainerItemLink(bag, slot)
    if not link then return false end
    self:Initialize()
    local name, _, _, _, _, _, _, _, equip, texture = GetItemInfo(link)
    local id = tonumber(string.match(link, "item:(%d+)"))
    self.selection = {bag=bag, slot=slot, link=link, id=id, name=name or "Item", texture=texture, button=button}
    if not self:Validate() then return true end
    local rows = {{"Item details / Compare",function() I:Act("details") end}}
    local merchant = shown(MerchantFrame)
    if merchant and MerchantFrame.selectedTab==1 then
        rows[#rows+1] = {"Sell",nil,"sell"}
    elseif not merchant and equip == "INVTYPE_BAG" then
        rows[#rows+1] = {"Equip bag...", function() I:Act("bags") end}
    elseif not merchant and equip and equip ~= "" then
        rows[#rows+1] = {"Equip", nil, true}
    end
    -- Quest starters and readable letters need not expose a GetItemSpell.
    if not merchant and (not equip or equip == "") then rows[#rows+1] = {"Use / Read", nil, true} end
    if GetItemSpell(link) then
        rows[#rows+1] = {"Assign to quick slot...", function() I:Act("quick") end}
    end
    if not merchant and E.ItemDetails and E.ItemDetails:CanSocket(self.selection) then
        rows[#rows+1] = {"Socket gems",function() I:Act("socket") end}
    end
    rows[#rows+1] = {"Link in chat", function() I:Act("chat") end}
    rows[#rows+1] = {"Move", function() I:Act("move") end}
    if self.CanDelete and self:CanDelete() then
        rows[#rows+1] = {"Delete item...", function() I:Act("delete") end}
    end
    rows[#rows+1] = {"Cancel", function() I:Close() end}
    self:Render(rows)
    return true
end

function I:Initialize()
    if self.frame then return end
    local f = CreateFrame("Frame", "WoWImitoItemMenu", UIParent, "SecureHandlerStateTemplate")
    self.frame, self.buttons = f, {}
    f:SetFrameStrata("DIALOG"); f:SetFrameLevel(100); f:EnableMouse(true); f:SetClampedToScreen(true)
    f:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",
        edgeFile="Interface\\Tooltips\\UI-Tooltip-Border", tile=true, tileSize=16, edgeSize=16,
        insets={left=4,right=4,top=4,bottom=4}})
    f:SetBackdropColor(.025,.025,.025,.98)
    f.icon=f:CreateTexture(nil,"ARTWORK"); f.icon:SetWidth(36); f.icon:SetHeight(36)
    f.icon:SetPoint("TOPLEFT",f,"TOPLEFT",14,-14)
    f.title=f:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
    f.title:SetPoint("TOPLEFT",f.icon,"TOPRIGHT",10,-2)
    f.title:SetPoint("RIGHT",f,"RIGHT",-14,0)
    f.title:SetJustifyH("LEFT")
    f.subtitle=f:CreateFontString(nil,"OVERLAY","GameFontHighlightSmall")
    f.subtitle:SetPoint("TOPLEFT",f.icon,"BOTTOMLEFT",0,-8)
    f:SetScript("OnHide",function() I.selection=nil; if E.UI then E.UI:Publish() end end)
    f:SetAttribute("_onstate-combat", [[if newstate == "1" then self:Hide() end]])
    RegisterStateDriver(f,"combat","[combat]1;0")
    table.insert(UISpecialFrames,"WoWImitoItemMenu")
    if E.Actions then E.Actions:RegisterBlockingFrame(f) end
    f:Hide()
end
