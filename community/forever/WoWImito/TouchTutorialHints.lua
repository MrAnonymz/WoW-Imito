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
-- Resolve the next player action and its real UI target.
local E=WoWImito or ImitoLegacy
local T=E.TouchTutorial
local H=T.helpers
local shown,busy,world,touch,publish,bank,menu,bags,chat,bounds=H.shown,H.busy,H.world,H.touch,H.publish,H.bank,H.menu,H.bags,H.chat,H.bounds
local steps=T.steps
-- Navigation follows the real menu. The tutorial never opens a destination
-- window or changes edit mode for the player.
function T:MenuTarget(title)
    local ui=E.UI or E;local viewport=bounds(ui.menuScroll) or bounds(menu())
    if not viewport then return end
    for i,row in ipairs(ui.menuRows or {}) do
        local label=row.imitoMenuTitle or row.menuLabel and (row.menuLabel.imitoEnglishLabel or row.menuLabel:GetText())
        if label==title then
            local ratio=row:GetEffectiveScale()/UIParent:GetEffectiveScale()
            local height=row:GetHeight()*ratio
            local columns=math.max(1,tonumber(ui.menuColumns) or 1)
            local rowIndex=math.floor((i-1)/columns)
            local column=i-1-rowIndex*columns
            local width=viewport[3]/columns
            local scroll=ui.menuScroll and ui.menuScroll:GetVerticalScroll() or 0
            local top=viewport[2]+rowIndex*(ui.menuRowHeight or row:GetHeight())*ratio-scroll*ratio
            if top>=viewport[2]-1 and top+height<=viewport[2]+viewport[4]+1 then
                return {viewport[1]+column*width,top,width,height},true
            end
            return viewport,false,top<viewport[2] and "down" or "up"
        end
    end
    return viewport,false
end
function T:SyncMenuHover()
    -- Android leaves the mouse at the last tapped row. Its native hover must
    -- not compete with the tutorial's current destination (or survive Stop).
    if self.visible and not self.prompt and shown(menu()) then
        self.menuHover=self.menuHover or {}
        for _,row in ipairs((E.UI or E).menuRows or {}) do
            local texture=row.GetHighlightTexture and row:GetHighlightTexture()
            if texture then
                if self.menuHover[texture]==nil then self.menuHover[texture]=texture:GetAlpha() end
                texture:SetAlpha(0)
            end
        end
    elseif self.menuHover then
        for texture,alpha in pairs(self.menuHover) do texture:SetAlpha(alpha) end
        self.menuHover=nil
    end
end
local function childButton(frame,label)
    if not shown(frame) or not frame.GetChildren then return end
    for _,b in ipairs({frame:GetChildren()}) do
        if shown(b) and b.GetText then
            local text=b.imitoEnglishLabel or b:GetText()
            if text and string.find(text,label,1,true) then return b end
        end
    end
end
local function editor() return E.Actions and E.Actions.editor or E.actionEditor end
local function selected() return E.Actions and E.Actions.selected or E.selectedAction end
local function spellbook() return AscensionSpellbookFrame or PlayerSpellsFrame end
local function spellbookClose() return WoWImitoForever.CloseButton(PlayerSpellsFrame) end
local function held(kind) return E.cursor and E.cursor.kind==kind or GetCursorInfo and GetCursorInfo()==kind end
local function same(a,b) return a and b and a[1]<b[1]+b[3] and b[1]<a[1]+a[3] and a[2]<b[2]+b[4] and b[2]<a[2]+a[4] end
local function coveringBag(rect)
    for _,name in ipairs({"ContainerFrame1","ContainerFrame2","ContainerFrame3","ContainerFrame4","ContainerFrame5","ContainerFrameCombinedBags","Bagnon","BagnonFrameinventory"}) do
        local f=getglobal(name)
        if same(rect,bounds(f)) then
            local close=getglobal(name.."CloseButton") or f.closeButton or f.CloseButton or f.close
            if shown(close) then return close end
        end
    end
end
local function coveringWindow(rect)
    for _,name in ipairs({"PlayerSpellsFrame","AscensionSpellbookFrame","MacroFrame","CharacterFrame","FriendsFrame","SocialUIFrame","WorldMapFrame",
        "GameMenuFrame","OptionsFrame","UIOptionsFrame","HelpFrame","MerchantFrame","GossipFrame",
        "QuestFrame","ClassTrainerFrame","TradeFrame","MailFrame","TalentFrame","TradeSkillFrame","CraftFrame"}) do
        local f=getglobal(name)
        if same(rect,bounds(f)) then
            local close=WoWImitoForever.CloseButton(f) or getglobal(name.."CloseButton") or name=="PlayerSpellsFrame" and SpellBookCloseButton
            if shown(close) then return close end
        end
    end
end
local function spellButton() return WoWImitoForever.LearnedSpellButton() end
local function bagItem(usable) return WoWImitoForever.BagItem(usable) end
function T:Notify(kind,slot)
    if not self.visible or self.prompt then return end
    local s=steps[self.index]
    if s.practice==kind then
        if kind=="rows" then
            if E:IsSecondSpellRowEnabled() then self.rowsShown=true else self.rowsHidden=true end
            self.positionKey=nil;return
        end
        self.done=true
        if kind=="spell" or kind=="macro" then self.lastAssignedSlot=slot end
    end
end
function T:Hint()
    local s=steps[self.index];local text=s.text;local id=self.targetID or s.id;local rect
    local phase="explain";local round;local explicitFocus=false
    local function focus(f,message,key)
        rect=bounds(f);id=nil;round=false;text=message;phase=key;explicitFocus=true
    end
    local function route(title)
        id=14;rect=nil;phase="menu"
        -- Windows which hide the touch menu must first be closed by the player.
        local close,what
        if chat() then close=E.UI and E.UI.chatClose or E.chatClose;what="chat"
        elseif shown(spellbook()) then close=spellbookClose();what="spellbook"
        elseif shown(MacroFrame) then close=WoWImitoForever.CloseButton(MacroFrame);what="macro window"
        elseif shown(WoWImitoForever.SocialFrame()) then close=WoWImitoForever.CloseButton(WoWImitoForever.SocialFrame());what="Friends"
        elseif shown(WorldMapFrame) then close=WoWImitoForever.CloseButton(WorldMapFrame);what="quest log"
        end
        if shown(close) then focus(close,"Tap |cffffd67bClose / X|r to close "..what.." first.","close-window");return end
        if shown(menu()) then
            local visible,direction;rect,visible,direction=self:MenuTarget(title);phase=visible and "menu-entry" or "menu-scroll"
            text=visible and ("Tap the highlighted |cffffd67b"..title.."|r entry.") or
                ("|cffffd67bSwipe "..(direction or "up").." inside the menu|r to find |cffffd67b"..title.."|r.")
        else text="Tap the glowing |cffffd67bMenu|r button." end
    end
    local function place(kind,panel,close)
        id=self.targetID or s.id;phase="place"
        text="Tap the |cffffd67bglowing spell slot|r to place your "..kind.."."
        if same(bounds(E.LayoutEditor.frames[id]),bounds(panel)) and shown(close) then
            focus(close,"Your "..kind.." is selected. Tap the |cffffd67bX|r to uncover the glowing slot.","uncover-slot")
        end
    end
    if s.practice=="move" or s.practice=="camera" or s.practice=="jump" or s.practice=="target" or s.practice=="autorun" or s.practice=="walk" then
        if chat() then focus(E.UI and E.UI.chatClose or E.chatClose,"Tap |cffffd67bClose|r to close chat first.","close-chat")
        elseif shown(menu()) then
            id=14;phase="close-menu-first";text="Tap |cffffd67bMenu|r again to close it and return to the controls."
        elseif s.practice=="autorun" and self.nativeActions>0 then text="Tap |cffffd67bAutorun|r again to stop.";phase="stop-autorun"
        elseif s.practice=="walk" and self.nativeActions>0 then text="Tap |cffffd67bW / R|r again to return to your previous movement mode.";phase="restore-walk" end
    elseif s.practice=="spell" then
        if held("spell") then place("spell",spellbook(),spellbookClose())
        elseif not shown(spellbook()) then route("Spellbook")
        elseif spellbook().imitoAssign and not E.spellPicking then
            focus(spellbook().imitoAssign,"Tap |cffffd67bAssign spells|r to select a spell without casting it.","assign-mode")
        else focus(spellButton() or spellbook(),"Tap a |cffffd67blearned, active spell|r to select it.","choose-spell") end
    elseif s.practice=="clear" then
        local ed=editor();local sel=selected()
        if held("spell") or held("macro") then
            focus(childButton(ed,"Done"),"Tap |cffffd67bDone|r to cancel the held spell before clearing a slot.","finish-placement")
        elseif not shown(ed) then route(E.Actions and "Spellbook" or "Edit action slots")
        elseif shown(spellbook()) then focus(spellbookClose(),"Tap the spellbook's |cffffd67bX|r. Leave the action editor open.","close-book")
        elseif sel and sel.kind=="spell" then focus(childButton(ed,"Clear"),"Tap |cffffd67bClear|r to remove the selected slot's assignment.\n\nYou keep the learned spell.","clear-slot")
        else
            id=self.lastAssignedSlot or 1;if id>6 then id=id+19 end
            text="Tap a |cffffd67bfilled spell slot|r to select it.\n\nThe action editor is open, so this selects the slot without casting.";phase="select-clear"
        end
    elseif s.practice=="details" or s.practice=="item" or s.practice=="linkItem" then
        local inv=E.Inventory;local itemMenu=inv and inv.frame;local slots=inv and inv.slots
        if s.practice=="linkItem" and chat() and not self.done then
            focus(E.UI and E.UI.chatClose or E.chatClose,"Tap |cffffd67bClose|r, then open your bags.","close-chat")
        elseif s.practice=="details" and E.ItemDetails and shown(E.ItemDetails.frame) then
            focus(childButton(E.ItemDetails.frame,"Close"),"The item stats appear here. Equipment can be compared with what you wear.\n\nTap |cffffd67bClose|r when done.","details-close")
            self.sawDetails=true
        elseif self.sawDetails and s.practice=="details" then self.done=true
        elseif s.practice=="item" and shown(slots) then
            focus(childButton(slots,string.char(64+bank()).." ") or slots,"Choose an |cffffd67bitem slot|r. A, B and C are your three pages.","choose-item-slot")
        elseif shown(itemMenu) and s.practice=="linkItem" then
            focus(childButton(itemMenu,"Link in chat"),"Tap |cffffd67bLink in chat|r to add the item to your draft.","link-item")
        elseif shown(itemMenu) then
            local b=childButton(itemMenu,s.practice=="details" and "Item details" or string.char(64+bank()).." - Quick slot")
            if b and s.practice=="item" then focus(b,"Choose a |cffffd67bquick slot|r. Its page and slot number are shown on the button.","choose-item-slot")
            else
                b=childButton(itemMenu,s.practice=="details" and "Item details" or "Assign to quick slot")
                focus(b or childButton(itemMenu,"Cancel"), b and (s.practice=="details" and "Tap |cffffd67bItem details / Compare|r." or "Tap |cffffd67bAssign to quick slot|r.") or "This item cannot be assigned. Tap |cffffd67bCancel|r and choose food or another usable item.","item-action")
            end
        elseif not bags() then id=13;text="Tap the |cffffd67bBags|r button.";phase="bags"
        elseif E.state and E.state.editMode then
            focus(childButton(editor(),"Done"),"Tap |cffffd67bDone|r to leave action editing, then reopen Bags.","finish-editor")
        else
            focus(bagItem(s.practice=="item"),"Tap "..(s.practice~="item" and "an |cffffd67bitem in your bags|r." or "|cffffd67bfood, a potion or another usable item|r in your bags.").."\n\nIf your bags are empty, tap |cffb7cbd9Skip|r.","choose-item")
        end
    elseif s.practice=="macro" then
        if held("macro") then place("macro",MacroFrame,WoWImitoForever.CloseButton(MacroFrame))
        elseif not shown(MacroFrame) then route("Macros")
        elseif MacroPopupFrame and shown(MacroPopupFrame) then
            local name=MacroPopupFrame.BorderBox.IconSelectorEditBox and MacroPopupFrame.BorderBox.IconSelectorEditBox:GetText() or ""
            if not string.find(name,"%S") then
                focus(MacroPopupFrame.BorderBox.IconSelectorEditBox,"Tap the |cffffd67bname field|r and give your macro a short name, such as |cffffd67bPractice|r.","macro-name")
            elseif not MacroPopupFrame.IconSelector:GetSelectedIndex() and MacroPopupFrame.mode~=IconSelectorPopupFrameModes.Edit then
                focus(MacroPopupButton1,"Tap an |cffffd67bicon|r for the macro.","macro-icon")
            else focus(childButton(MacroPopupFrame,"Okay"),"Tap |cffffd67bOkay|r to create the macro.","create-macro") end
        elseif not WoWImitoForever.SelectedMacroIndex() or not GetMacroInfo(WoWImitoForever.SelectedMacroIndex()) then
            focus(MacroNewButton or MacroFrameNewButton or childButton(MacroFrame,"New"),"Tap |cffffd67bNew|r to create a macro, or select an existing one.\n\nYou can |cffb7cbd9Skip|r this practice.","new-macro")
        else
            local _,_,body=GetMacroInfo(WoWImitoForever.SelectedMacroIndex())
            body=MacroFrameText and MacroFrameText:GetText() or body or ""
            if not string.find(body,"%S") then
                focus(MacroFrameText,"Tap the |cffffd67bcommands field|r and enter your macro.\n\nTry |cffffd67b/startattack [harm,nodead]|r to start melee auto-attack on your current enemy when you tap the slot.","macro-body")
            else
                local assign=E.Actions and E.Actions.macroAssign or MacroFrame.imitoAssign
                local label=assign and (assign.imitoEnglishLabel or assign.GetText and assign:GetText()) or "Assign to controls"
                focus(assign,"Tap |cffffd67b"..label.."|r.\n\nThe macro is saved before you choose its spell slot.","assign-macro")
            end
        end
    elseif s.practice=="chat" then
        if not chat() then id=16;phase="open-chat";text="Tap the glowing |cffffd67bChat|r button."
        else
            local compose=E.UI and E.UI.compose or E.compose
            focus(compose,"Tap |cffffd67bWrite|r to open the keyboard.\n\nNo message is sent by the tutorial.","write-chat")
            local edit=GetCurrentKeyBoardFocus and GetCurrentKeyBoardFocus() or E.edit
            if shown(edit) then self.done=true end
        end
    elseif s.practice=="layout" or s.practice=="appearance" or s.practice=="rows" then
        local l=E.LayoutEditor
        if not l.editing then
            if not self.done then route("Touch UI") end
        elseif s.practice=="rows" then
            if self.rowsShown and self.rowsHidden then
                focus(l.toolbar.guideSave,"You tried both settings. Leave |cffffd67bone or two spell rows|r visible, then tap |cff8ee6acSave|r. Hidden slots keep their spells.","save-rows")
            else
                local enabled=E:IsSecondSpellRowEnabled()
                local instruction=enabled and "Turn |cffffd67bSecond spell row|r |cffffd67boff|r to hide the extra spell slots." or "Turn |cffffd67bSecond spell row|r |cffffd67bon|r to show the extra spell slots."
                focus(l.toolbar.secondRow,instruction.."\n\nHidden slots keep their assigned spells. Try both settings before saving.",enabled and "hide-rows" or "show-rows")
            end
        elseif s.practice=="appearance" then
            if E:GetTouchScale()~=self.beforeScale then self.appearanceChanged=true end
            if self.appearanceChanged then focus(l.toolbar.guideSave,"Tap |cff8ee6acSave|r to keep the new size. The guide will continue after saving.","save-size")
            else
                local larger=E:GetTouchScale()<=.5
                focus(larger and l.toolbar.guideLarger or l.toolbar.guideSmaller,"Tap |cffffd67b"..(larger and "Larger" or "Smaller").."|r once to resize the buttons.\n\nThe movement joystick keeps its size.","resize")
            end
        else
            local p=l.draft and l.draft[17];local current=p and tostring(p[1])..":"..tostring(p[2]) or "default"
            if current~=self.beforeMovement then focus(l.toolbar.guideSave,"Tap |cff8ee6acSave|r to keep the new position. The guide will continue after saving.","save-layout")
            else id=17;text="|cffffd67bDrag the glowing Movement control|r to a comfortable position.";phase="drag-layout" end
        end
    elseif s.practice=="friends" then
        if shown(WoWImitoForever.SocialFrame()) then self.done=true else route("Friends") end
    elseif s.practice=="quest" then
        if shown(WorldMapFrame) then self.done=true else route("Quest Log") end
    elseif s.practice=="map" then
        if shown(WorldMapFrame) then self.done=true else route("Map") end
    elseif s.practice=="closeQuest" then
        focus(WoWImitoForever.CloseButton(WorldMapFrame),"Tap the quest log's |cffffd67bX|r to return to the world.","close-quest")
        self.done=not shown(WorldMapFrame)
    elseif s.practice=="closeMap" then
        local m=E.Map or E;local close=childButton(m.toolbar or E.mapToolbar,"Close") or WoWImitoForever.CloseButton(WorldMapFrame)
        focus(close,s.text,"close-map");self.done=not shown(WorldMapFrame)
    elseif s.practice=="menu" and not shown(menu()) then route("Touch UI")
    elseif s.practice=="xp" then
        local f=E.Experience and E.Experience.frame
        local open=GameTooltip and f and GameTooltip:IsOwned(f) and shown(GameTooltip)
        if open then self.sawXP=true;text="Your progress and rested bonus appear here.\n\nTap the |cffffd67bXP bar|r again to close the details.";phase="close-xp"
        elseif self.sawXP then self.done=true end
    elseif s.anchor=="class" then
        local c=E.ClassBars
        if c then
            local pet=shown(c.petToggle);id=pet and 21 or 20
            local open=shown(pet and c.petDrawer or c.formDrawer)
            if open then self.sawClass=true;text="These are your character's special controls.\n\nTap the |cffffd67bclass / pet button|r again to close the panel.";phase="close-class"
            elseif self.sawClass then self.done=true end
        end
    elseif s.practice=="bank" and shown(editor()) then
        focus(childButton(editor(),"Done"),"Tap |cffffd67bDone|r to finish action editing first.","finish-editor")
    end
    if id and not rect and not explicitFocus then
        local control=bounds(E.LayoutEditor.frames[id])
        local close=coveringBag(control) or coveringWindow(control)
        if close then focus(close,"Tap the window's |cffffd67bX|r to uncover the controls.","close-window") end
    end
    -- The player may open the full map at any point. Its hidden UIParent
    -- makes a menu/spell target unavailable until the map is closed.
    if shown(WorldMapFrame) and s.practice~="map" and s.practice~="closeMap" and s.practice~="quest" and s.practice~="closeQuest" then
        local m=E.Map or E
        focus(childButton(m.toolbar or E.mapToolbar,"Close") or WoWImitoForever.CloseButton(WorldMapFrame),
            "Tap |cffffd67bClose|r to return from the map first.","close-map-first")
    end
    self.focusID=id;self.targetRect=rect;self.focusRound=round;self.phase=phase;self.explicitFocus=explicitFocus
    if self.hintText~=text then self.hintText=text;E:Text(self.frame.text,text);self.positionKey=nil end
end
function T:Target(step)
    if self.targetRect then return self.targetRect end
    -- A missing/hidden destination must never point back to an unrelated spell
    -- slot from the step's original anchor.
    if self.explicitFocus then return end
    if step.anchor=="class" and E.ClassBars then
        local c=E.ClassBars
        local r=bounds(shown(c.petToggle) and c.petToggle or c.formToggle)
        if r then self.anchorRound=true;return r end
    end
    if self.focusID and E.LayoutEditor then
        local r=bounds(E.LayoutEditor.frames[self.focusID]);if r then return r end
    end
    if self.targetID and E.LayoutEditor then
        local r=bounds(E.LayoutEditor.frames[self.targetID]);if r then return r end
    end
    if step.id and E.LayoutEditor then
        local f=E.LayoutEditor.frames[step.id];local r=bounds(f);if r then return r end
        if step.id==17 or step.id==18 or step.id==31 then
            local x,y,radius=E.LayoutEditor:NativePosition(step.id);return {x-radius,y-radius,2*radius,2*radius}
        end
    end
    if step.anchor=="class" and E.LayoutEditor then
        for _,id in ipairs({20,21,22,23,24,25}) do local r=bounds(E.LayoutEditor.frames[id]);if r then self.anchorRound=true;return r end end
    elseif step.anchor=="tracker" then
        local r=bounds(E.Tracker and E.Tracker.viewport) or bounds(ObjectivesWatchFrame) or bounds(QuestWatchFrame)
        if r then return r end
        self.anchorRound=true;return bounds(Minimap)
    end
end
