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
-- Imito Touch: adapters for the original 3.3.5a interface.
-- No chat transcript, account data or quest database is saved by this file.
local E = WoWImito
local UI = {}
E.UI = UI
local floor, min, max = math.floor, math.min, math.max
local TRACKER = { x = 1272, y = 310, width = 400, height = 200 }
local TRACKER_SCALE = 1.14
local INCOMING = {
    CHAT_MSG_WHISPER = true, CHAT_MSG_BN_WHISPER = true,
    CHAT_MSG_PARTY = true, CHAT_MSG_PARTY_LEADER = true,
    CHAT_MSG_GUILD = true, CHAT_MSG_OFFICER = true,
    CHAT_MSG_RAID = true, CHAT_MSG_RAID_LEADER = true, CHAT_MSG_RAID_WARNING = true,
}
local INVITES = {
    PARTY_INVITE = true, GUILD_INVITE = true, CHAT_CHANNEL_INVITE = true,
    DUEL_REQUESTED = true, CONFIRM_SUMMON = true, RESURRECT = true,
    RESURRECT_NO_SICKNESS = true, RESURRECT_NO_TIMER = true,
}
local WINDOWS = {
    "ImitoExtraBarSlots", "ImmersionFrame", "ImmersionConfigFrame",
    "CharacterFrame", "SpellBookFrame", "QuestLogFrame", "WorldMapFrame", "GameMenuFrame", "EscapeMenu",
    "MerchantFrame", "BankFrame", "TradeFrame", "GossipFrame", "QuestFrame", "LootFrame",
    "MailFrame", "SendMailFrame", "FriendsFrame", "PlayerTalentFrame", "LFDParentFrame",
    "LFGDungeonReadyDialog", "ReadyCheckFrame", "CalendarFrame", "AchievementFrame",
    "PVPParentFrame", "PVPFrame", "LFRParentFrame",
    "TradeSkillFrame", "CraftFrame", "ClassTrainerFrame", "AuctionFrame", "GuildBankFrame",
    "ItemTextFrame", "ItemSocketingFrame", "DressUpFrame", "TaxiFrame", "PetStableFrame", "HelpFrame",
    "InterfaceOptionsFrame", "VideoOptionsFrame", "AudioOptionsFrame", "KeyBindingFrame",
    "BagnonFrameinventory", "BagnonFramebank", "BagnonFramekeys",
    "WoWImitoItemMenu", "ImitoItemDetails", "ImitoSocialDialog", "TutorialFrame", "CinematicFrame", "MovieFrame",
    "MacroFrame", "MacroPopupFrame", "MAOptions", "MAFrameEditor", "ImitoAddonOptions", "ImitoProfessions", "ImitoTouchSize", "ImitoTouchLayoutEditor",
    "AtlasLootDefaultFrame", "DBM_GUI_OptionsFrame", "MBB_ContainerFrame", "MBB_OptionsFrame",
    "XPerl_Options", "XPerl_Custom_Config", "XPerl_OptionsQuestionDialog", "XPerl_Options_TextureSelect",
    "XPerl_Assists_Frame", "XPerl_ColourPicker",
    "DropDownList1", "DropDownList2", "DropDownList3",
}
E.NativeWindowNames = WINDOWS
function E:IsInventoryWindow(name)
    return name and (name=="BagnonFrameinventory" or name=="BagnonFramekeys" or
        string.match(name,"^ContainerFrame%d+$")~=nil)
end
function E:KeepsGameplayControls(name)
    -- Small native popups still receive pointer clicks above the LOW-strata
    -- actions. Opening a minimap drawer must not hide the entire touch HUD.
    return self:IsInventoryWindow(name) or name=="LootFrame" or name=="MBB_ContainerFrame" or
        (name and string.match(name,"^DropDownList%d+$")~=nil)
end
-- These notices leave the world interactive while a corpse/instance timer is
-- visible. Keep their native buttons and secure-action guards untouched.
local WORLD_NOTICES={DEATH=true,RECOVER_CORPSE=true,RECOVER_CORPSE_INSTANCE=true,
    RESURRECT=true,RESURRECT_NO_SICKNESS=true,RESURRECT_NO_TIMER=true,
    INSTANCE_BOOT=true,INSTANCE_LOCK=true}
-- Stock 3.3.5a shows this text while the ghost runs to the instance entrance.
-- Other clients/addons may attach actions to the same dialog name.
local corpseTextFields={text=true,timeout=true,whileDead=true,interruptCinematic=true,notClosableByLogout=true}
local function isInstanceCorpseText(popup)
    if popup.which~="RECOVER_CORPSE_INSTANCE" then return false end
    local dialog=StaticPopupDialogs and StaticPopupDialogs[popup.which]
    if not dialog or not dialog.text then return false end
    for key in pairs(dialog) do
        if not corpseTextFields[key] then return false end
    end
    return true
end
local function accessible(frame)
    return frame and not (frame.IsForbidden and frame:IsForbidden())
end
local function visible(frame)
    if not accessible(frame) or not frame.IsVisible then return false end
    local shown = frame:IsVisible()
    if issecretvalue and issecretvalue(shown) then return true end
    if not shown then return false end
    local alpha
    if frame.GetEffectiveAlpha then alpha = frame:GetEffectiveAlpha() else alpha = frame:GetAlpha() end
    -- If the client hides opacity, its public visibility still owns input.
    if issecretvalue and issecretvalue(alpha) then return true end
    return alpha > 0
end
local function focused(frame)
    if not accessible(frame) or not frame.HasFocus then return false end
    local active = frame:HasFocus()
    if issecretvalue and issecretvalue(active) then return true end
    return active
end
function E:KeepsWorldNoticeControls(popup)
    if not popup or not WORLD_NOTICES[popup.which] then return false end
    local edit=popup.editBox
    if edit and (not accessible(edit) or visible(edit) or focused(edit)) then return false end
    if isInstanceCorpseText(popup) then return true end
    local layout=self.LayoutEditor
    if not layout or not layout.NativePosition then return false end
    local left,top,width,height=popup:GetLeft(),popup:GetTop(),popup:GetWidth(),popup:GetHeight()
    if not left or not top or width<=0 or height<=0 then return false end
    local ratio=popup:GetEffectiveScale()/UIParent:GetEffectiveScale()
    left,top,width,height=left*ratio,UIParent:GetHeight()-top*ratio,width*ratio,height*ratio
    -- Android owns these three movement hitboxes. If a player moved one under
    -- the notice, keep native pointer routing rather than move through a button.
    for _,id in ipairs({17,18,31}) do
        local x,y,radius=layout:NativePosition(id)
        if not x or not y or not radius then return false end
        local dx=x-math.max(left,math.min(left+width,x))
        local dy=y-math.max(top,math.min(top+height,y))
        if dx*dx+dy*dy<=(radius+2)*(radius+2) then return false end
    end
    return true
end
local function levelPanel(level, title, open)
    if UnitLevel("player") < level then
        E:Message(title .. " unlocks at level " .. level .. ".")
        return
    end
    open()
end
local MENU = {
    { "Bags", "Interface\\Icons\\INV_Misc_Bag_08", function() OpenAllBags() end },
    { "Map", E.ART .. "FlatMap.tga", function() ToggleFrame(WorldMapFrame) end },
    { "Character", "Interface\\Icons\\INV_Chest_Plate04", function() ToggleCharacter("PaperDollFrame") end },
    { "Spellbook", "Interface\\Icons\\INV_Misc_Book_09", function()
        if E.Actions and E.Actions.SetEditMode and not InCombatLockdown() then E.Actions:SetEditMode(true) end
        WoWImitoForever.ToggleSpellBook(BOOKTYPE_SPELL)
    end },
    { "Quest Log", "Interface\\Icons\\INV_Misc_Book_07", function() WoWImitoForever.ToggleQuestLog() end },
    { "Link quest", "Interface\\Icons\\INV_Misc_Note_01", function() E.Social:Show("quests") end },
    { "Chat language", "Interface\\Icons\\INV_Misc_Book_11", function() E.Social:Show("languages") end },
    { "Macros", "Interface\\Icons\\INV_Misc_Note_02", function()
        ShowMacroFrame(); E.Actions:InstallMacroEditor(); E.Actions:SetEditMode(true)
    end },
    { "Touch UI", "Interface\\Icons\\Trade_Engineering", function() E:ShowTouchSize() end },
    { "Move UI", "Interface\\Icons\\INV_Misc_Gear_01", function()
        if MovAny and MovAny.ToggleGUI then MovAny:ToggleGUI()
        else
            E.Mobile:ShowAddons()
            E:Message("Enable MoveAnything in AddOns, then apply and reload the UI.")
        end
    end },
    { "AddOns", "Interface\\Icons\\INV_Misc_Book_09", function() E.Mobile:ShowAddons() end },
    { "Professions", "Interface\\Icons\\Trade_BlackSmithing", function() E.Mobile:ShowProfessions() end },
    { "Game Menu", "Interface\\Icons\\Trade_Engineering", function()
        -- ToggleGameMenu is the native ESC dispatcher, which also invokes
        -- protected spell-stop/target APIs. A normal addon click must request
        -- this panel directly, preserving Blizzard's panel handling in combat.
        local gameMenu = GameMenuFrame or EscapeMenu
        if not gameMenu then return end
        if gameMenu:IsShown() then
            PlaySound("igMainMenuQuit")
            HideUIPanel(gameMenu)
        else
            PlaySound("igMainMenuOpen")
            ShowUIPanel(gameMenu)
        end
    end },
    { "Battlegrounds / Arenas", "Interface\\Icons\\INV_BannerPVP_02", function()
        levelPanel(SHOW_PVP_LEVEL, "PvP", TogglePVPFrame)
    end },
    { "Dungeon Finder", "Interface\\Icons\\INV_Misc_GroupNeedMore", function()
        levelPanel(SHOW_LFD_LEVEL, "Dungeon Finder", ToggleLFDParentFrame)
    end },
    { "Friends", "Interface\\Icons\\INV_Misc_GroupLooking", function() ToggleFriendsFrame(1) end },
    { "Guild", "Interface\\Icons\\INV_Shirt_GuildTabard_01", function()
        if not IsInGuild() then
            E:Message("Join a guild to view its roster and information.")
            return
        end
        ToggleFriendsFrame(3)
    end },
    { "Talents", "Interface\\Icons\\Ability_Marksmanship", function()
        -- Run the client's own talent key binding: custom clients (CoA) open their
        -- talent window there, while their ToggleTalentFrame only opens pet talents.
        levelPanel(SHOW_TALENT_LEVEL, "Talents", function()
            if RunBinding then RunBinding("TOGGLETALENTS") else ToggleTalentFrame() end
        end)
    end },
    { "Achievements", "Interface\\Icons\\Achievement_General", function()
        if not CanShowAchievementUI() or not HasCompletedAnyAchievement() then
            E:Message("Achievements unlock after your first achievement.")
            return
        end
        ToggleAchievementFrame()
    end },
    { "Raid", "Interface\\Icons\\INV_Misc_GroupLooking", function() ToggleFriendsFrame(5) end },
    { "Raid Browser", "Interface\\Icons\\INV_Helmet_06", function() ToggleLFRParentFrame() end },
    { "Calendar", "Interface\\Icons\\INV_Misc_Note_01", function() ToggleCalendar() end },
    { "Reputation", "Interface\\Icons\\INV_Misc_Book_11", function() ToggleCharacter("ReputationFrame") end },
    { "Currency", "Interface\\Icons\\INV_Misc_Coin_01", function() ToggleCharacter("TokenFrame") end },
    { "Help", "Interface\\Icons\\INV_Misc_QuestionMark", function() ToggleHelpFrame() end },
}
do
    local order={"Game Menu","AddOns","Touch UI","Talents","Map","Guild","Friends","Dungeon Finder",
        "Character","Spellbook","Quest Log","Link quest","Chat language","Macros","Professions","Battlegrounds / Arenas",
        "Bags","Move UI","Achievements","Raid","Raid Browser","Calendar","Reputation","Currency","Help"}
    local byName={};for _,entry in ipairs(MENU) do byName[entry[1]]=entry end
    MENU={};for _,name in ipairs(order) do MENU[#MENU+1]=assert(byName[name]) end
    WoWImitoForever.ConfigureMenu(MENU)
end
local function blocked(frame)
    return frame and frame.IsProtected and frame:IsProtected() and InCombatLockdown()
end
local function nameKey(name)
    return string.lower((name or ""):gsub("%s", ""))
end
local function playerName(name)
    local player, realm = UnitName("player")
    local short, suffix = string.match(name or "", "^([^%-]+)%-(.*)$")
    if not short then return nameKey(name) == nameKey(player) end
    return nameKey(short) == nameKey(player) and
        nameKey(suffix) == nameKey(realm or (GetRealmName and GetRealmName()) or "")
end
local function messageID(text)
    if type(text) ~= "string" then return nil end
    local id = string.match(text, "|Hplayer:[^:]+:(%d+):")
    if not id then id = string.match(text, "|HBNplayer:[^:]+:[^:]+:(%d+):") end
    if id and tonumber(id) and tonumber(id) > 0 then return id end
end
local function backdrop(frame)
    frame:SetBackdrop({
        bgFile = "Interface\\Tooltips\\UI-Tooltip-Background",
        edgeFile = "Interface\\Tooltips\\UI-Tooltip-Border",
        tile = true, tileSize = 16, edgeSize = 14,
        insets = { left = 4, right = 4, top = 4, bottom = 4 },
    })
    frame:SetBackdropColor(0.025, 0.025, 0.025, 0.96)
    frame:SetBackdropBorderColor(0.72, 0.56, 0.27, 1)
end
local function textButton(parent, text, onClick)
    local b = CreateFrame("Button", nil, parent, "UIPanelButtonTemplate")
    E:Text(b,text)
    b:SetScript("OnClick", onClick)
    return b
end
local function line(parent, x, y, width, height)
    local t = parent:CreateTexture(nil, "OVERLAY")
    t:SetTexture(0.92, 0.87, 0.72, 1)
    t:SetPoint("CENTER", parent, "CENTER", x, y)
    t:SetWidth(width)
    t:SetHeight(height)
    return t
end

function UI:OnChatEvent(event, ...)
    if not INCOMING[event] then return end
    local _, sender, _, _, _, _, _, _, _, _, id, guid = ...
    if not id or tonumber(id) == nil or tonumber(id) <= 0 then return end
    id = tostring(id)
    local own = (guid and guid ~= "" and guid == UnitGUID("player")) or playerName(sender)
    local category = string.sub(event, 10)
    local conversation
    if category == "WHISPER" or category == "BN_WHISPER" then
        conversation = category .. ":" .. nameKey(sender)
    elseif string.sub(category, 1, 5) == "PARTY" then
        conversation = "PARTY"
    elseif category == "GUILD" or category == "OFFICER" then
        conversation = "GUILD"
    else
        conversation = "RAID"
    end
    self.incoming[id] = { own = own, conversation = conversation }
    self.recentIDs[#self.recentIDs + 1] = id
    -- Metadata is only needed until the native frames have processed this event.
    -- Unread records are independent and remain until their messages are viewed.
    if #self.recentIDs > 2048 then
        local old = table.remove(self.recentIDs, 1)
        self.incoming[old] = nil
        self.delivered[old] = nil
    end
end

function UI:OnDelivered(frame, text)
    local id = messageID(text)
    if not id then return end
    self.pending[id] = true
    self.chatStable[frame] = nil
end

function UI:ProcessDeliveries()
    for id in pairs(self.pending) do
        local info = self.incoming[id]
        if info and not self.delivered[id] then
            self.delivered[id] = true
            if not info.own and not self.unread[id] then
                self.unread[id] = info.conversation
                self.unreadCount = self.unreadCount + 1
                self.conversations[info.conversation] = (self.conversations[info.conversation] or 0) + 1
            end
        end
        self.pending[id] = nil
    end
end

function UI:MarkMessageRead(id)
    local conversation = id and self.unread[id]
    if not conversation then return end
    self.unread[id] = nil
    self.unreadCount = self.unreadCount - 1
    local remaining = self.conversations[conversation] - 1
    self.conversations[conversation] = remaining > 0 and remaining or nil
end

function UI:MarkVisibleRead()
    if not self.chatOpen then return end
    -- The chat can remain pinned throughout gameplay. Once everything has
    -- been read, avoid scanning native windows and parsing chat history on
    -- every UI tick. A later delivery must first acquire a fresh stable view.
    if self.unreadCount == 0 then
        if next(self.chatStable) then self.chatStable = {} end
        return
    end
    -- A map, bag or invitation can cover the chat while its frame is still
    -- logically visible. Conservatively wait until that native window closes.
    if self:NativeWindowState() then
        if next(self.chatStable) then self.chatStable = {} end
        return
    end
    for frame in pairs(self.chatFrames) do
        if visible(frame) and frame.GetCurrentScroll and frame.GetNumLinesDisplayed then
            -- These are the 3.3.5 native APIs, not retail GetScrollOffset().
            -- GetCurrentScroll is the number of history entries below the view;
            -- GetNumLinesDisplayed counts rendered entries (including wrapped ones).
            local count = frame:GetNumMessages()
            local offset = frame:GetCurrentScroll()
            local displayed = frame:GetNumLinesDisplayed()
            local signature = count .. ":" .. offset .. ":" .. displayed .. ":" .. frame:GetCurrentLine()
            -- Wait for a rendered, stable view after a show/tab/scroll/message event.
            if self.chatStable[frame] == signature then
                local last = min(count, count - offset)
                for index = max(1, last - displayed + 1), last do
                    self:MarkMessageRead(messageID(frame:GetMessageInfo(index)))
                end
            end
            self.chatStable[frame] = signature
        else
            self.chatStable[frame] = nil
        end
    end
end

function UI:SaveDrafts()
    self.drafts = self.drafts or {}
    for frame in pairs(self.chatFrames) do
        local edit = frame.editBox
        if edit then
            if visible(edit) or not self.drafts[edit] then self:CaptureDraft(edit) end
            edit:ClearFocus()
        end
    end
end

function UI:CaptureDraft(edit)
    self.drafts = self.drafts or {}
    self.drafts[edit] = {
        text = edit:GetText(), chatType = edit:GetAttribute("chatType"),
        tellTarget = edit:GetAttribute("tellTarget"), channelTarget = edit:GetAttribute("channelTarget"),
        language = edit.language, languageID = edit.languageID,
    }
end

function UI:RestoreDrafts()
    for edit, draft in pairs(self.drafts or {}) do
        -- Blizzard's IM-style OnHide clears the edit box. Restore its existing
        -- draft without focusing it or calling ChatEdit_ActivateChat.
        edit:SetText(draft.text or "")
        edit:SetAttribute("chatType", draft.chatType)
        edit:SetAttribute("tellTarget", draft.tellTarget)
        edit:SetAttribute("channelTarget", draft.channelTarget)
        edit.language, edit.languageID = draft.language, draft.languageID
    end
end

function UI:UpdateChatPlaceholder(edit)
    local placeholder = edit and edit.imitoPlaceholder
    if not placeholder then return end
    if self.chatOpen and visible(edit) and edit:GetText() == "" and not edit:HasFocus() then
        placeholder:Show()
    else
        placeholder:Hide()
    end
end

function UI:ShowChatInput()
    if not self.chatOpen then return end
    local frame = FCFDock_GetSelectedWindow and FCFDock_GetSelectedWindow(GENERAL_CHAT_DOCK) or ChatFrame1
    if not visible(frame) then return end
    local edit = frame.editBox
    if not edit or blocked(edit) then return end
    -- The native EditBox handles click-to-focus and text composition. Showing it
    -- is deliberately separate from ChatEdit_ActivateChat, which grabs focus.
    edit:SetAutoFocus(false)
    if not edit:IsShown() then edit:Show() end
    if not edit:HasFocus() then
        edit:SetAlpha(1)
        if edit.header then edit.header:Show() end
    end
    self:UpdateChatPlaceholder(edit)
end

function UI:CloseChat()
    if not self.chatOpen then return end
    self:SaveDrafts()
    self.chatOpen = false
    self.chatGate:Hide()
    self:RestoreDrafts()
    self.chatStable = {}
    self:Publish()
end

function UI:ToggleChat()
    if self.chatOpen then self:CloseChat(); return end
    self:CloseMenu()
    self.chatOpen = true
    self:AdoptChatFrames()
    self.chatGate:Show()
    self:RestoreDrafts()
    self:ShowChatInput()
    self.chatStable = {}
    self:Publish()
end

function UI:CloseMenu()
    if not self.menuOpen then return end
    self.menuOpen = false
    self.menuShield:Hide()
    self.menuPanel:Hide()
    self.menuButton.label:SetText("")
    self:Publish()
end

function UI:ToggleMenu()
    if self.menuOpen then self:CloseMenu(); return end
    self:CloseChat()
    self.menuOpen = true
    self.menuShield:Show()
    self.menuPanel:Show()
    self.menuButton.label:SetText("X")
    self:Publish()
end

function UI:ScrollMenu(delta)
    local frame = self.menuScroll
    frame:SetVerticalScroll(max(0, min(max(0, self.menuContent:GetHeight() - frame:GetHeight()),
        frame:GetVerticalScroll() - delta * (self.menuRowHeight or 36))))
end

function UI:CloseTransient()
    if self.menuOpen then self:CloseMenu(); return true end
    if self.chatOpen then self:CloseChat(); return true end
    return false
end

function UI:SelectMenu(index)
    local entry = MENU[index]
    if not entry then return end
    self:CloseMenu()
    entry[3]()
    self:RegisterNativeBlockers()
    self:Publish()
end

function UI:AdoptChatFrames()
    -- Reparenting preserves selected tabs, history, filters, native scripts and
    -- individual child IsShown states. Incoming whispers may change selection
    -- normally, but cannot show anything through this hidden ancestor.
    for _, name in ipairs(CHAT_FRAMES or {}) do
        local frame = _G[name]
        if frame and not self.chatFrames[frame] and not blocked(frame) then
            self.chatFrames[frame] = true
            frame:SetParent(self.chatGate)
            frame:SetFrameStrata("DIALOG")
            frame:SetFrameLevel(self.chatGate:GetFrameLevel() + 5)
            frame:SetFading(false)
            hooksecurefunc(frame, "AddMessage", function(f, text) self:OnDelivered(f, text) end)
            frame:HookScript("OnShow", function(f) self.chatStable[f] = nil end)
            -- Child button/edit scripts use GetParent() to find their chat
            -- window; retain that native hierarchy.
            for _, suffix in ipairs({ "ButtonFrame", "EditBox" }) do
                local child = _G[name .. suffix]
                if child and not blocked(child) then
                    child:SetFrameStrata("DIALOG")
                    child:SetFrameLevel(self.chatGate:GetFrameLevel() + 6)
                end
            end
            local edit = frame.editBox
            if edit then
                edit:SetAutoFocus(false)
                local placeholder = edit:CreateFontString(nil, "OVERLAY", "GameFontDisable")
                E:Text(placeholder,"Tap to type")
                placeholder:SetTextColor(0.65, 0.65, 0.65)
                if edit.header then placeholder:SetPoint("LEFT", edit.header, "RIGHT", 8, 0)
                else placeholder:SetPoint("LEFT", edit, "LEFT", 18, 0) end
                placeholder:SetPoint("RIGHT", edit, "RIGHT", -12, 0)
                placeholder:SetJustifyH("LEFT")
                placeholder:Hide()
                edit.imitoPlaceholder = placeholder
                edit:HookScript("OnEditFocusGained", function(box)
                    if not self.chatOpen then
                        -- ConsolePort's OPENCHAT and a physical Enter key must
                        -- reveal the same mobile chat window before focusing it.
                        self:CloseMenu()
                        self.chatOpen = true
                        self.chatGate:Show()
                        self.chatStable = {}
                    elseif not self.chatOpen then box:ClearFocus() end
                    self:UpdateChatPlaceholder(box)
                    self:Publish()
                end)
                edit:HookScript("OnEditFocusLost", function(box)
                    self:UpdateChatPlaceholder(box)
                    self:Publish()
                end)
                edit:HookScript("OnTextChanged", function(box, userInput)
                    if userInput and self.chatOpen and visible(box) then self:CaptureDraft(box) end
                    self:UpdateChatPlaceholder(box)
                end)
                edit:HookScript("OnEnterPressed", function(box)
                    -- A sent message must not reappear as a draft on reopening.
                    self:CaptureDraft(box)
                end)
            end
        end
        if frame then
            for _, child in pairs({ _G[name .. "Tab"], frame.minFrame }) do
                if child and not blocked(child) then
                    -- Docked tabs must stay in the native dock/overflow list.
                    -- Only UIParent-level tabs/minimized frames need the gate.
                    if child:GetParent() == UIParent then child:SetParent(self.chatGate) end
                    if not self.chatRootHooks[child] then
                        self.chatRootHooks[child] = true
                        hooksecurefunc(child, "SetParent", function(f, parent)
                            if parent == UIParent and not blocked(f) then f:SetParent(self.chatGate) end
                        end)
                    end
                end
            end
        end
    end
    for _, name in ipairs({ "GeneralDockManager", "ChatFrameMenuButton", "ChatFrameChannelButton" }) do
        local frame = _G[name]
        if frame and frame:GetParent() ~= self.chatGate and not blocked(frame) then
            frame:SetParent(self.chatGate)
        end
    end
    if not InCombatLockdown() then self:LayoutChat() end
end

function UI:RegisterNativeBlockers()
    if not E.Actions or not E.Actions.RegisterBlockingFrame then return end
    local function register(frame)
        if accessible(frame) and frame.GetParent and frame:GetParent() == UIParent then E.Actions:RegisterBlockingFrame(frame) end
    end
    for _, name in ipairs(WINDOWS) do register(_G[name]) end
    for name in pairs(UIPanelWindows or {}) do register(_G[name]) end
    for i = 1, (NUM_CONTAINER_FRAMES or 13) do register(_G["ContainerFrame" .. i]) end
    for i = 1, (STATICPOPUP_NUMDIALOGS or 4) do register(_G["StaticPopup" .. i]) end
end

function UI:LayoutChat()
    if not ChatFrame1 then return end
    -- One larger native dock; undocked windows retain the player's positions.
    E:Point(ChatFrame1, 156, 310, 820, 342)
    ChatFrame1:SetClampedToScreen(true)
    for frame in pairs(self.chatFrames) do
        local font, size, flags = frame:GetFont()
        -- Undo the 1.3.8 forced minimum once, then respect later player edits.
        if not E.db.originalChatFontDefaults then size = size == 20 and 16 or max(size or 14, 16) end
        if font then frame:SetFont(font, size or 16, flags) end
        if frame ~= ChatFrame1 and frame.isDocked then
            frame:ClearAllPoints()
            frame:SetAllPoints(ChatFrame1)
        end
        if frame.editBox and (frame == ChatFrame1 or frame.isDocked) then
            E:Point(frame.editBox, 156, 658, 820, 62)
            local editFont, _, editFlags = frame.editBox:GetFont()
            if editFont then frame.editBox:SetFont(editFont, 32, editFlags) end
            -- The original border has fixed 32px textures; increasing only the
            -- EditBox height leaves a thin frame cutting through the larger text.
            local editName = frame.editBox:GetName()
            if editName then
                for _, suffix in ipairs({"Left","Mid","Right","FocusLeft","FocusMid","FocusRight"}) do
                    local texture = _G[editName .. suffix]
                    if texture then texture:SetHeight(64) end
                end
            end
            local header = frame.editBox.header
            if header and header.GetFont then
                local headerFont, _, headerFlags = header:GetFont()
                if headerFont then header:SetFont(headerFont, 32, headerFlags) end
            end
        end
    end
    E.db.originalChatFontDefaults = true
    if FCF_DockUpdate then FCF_DockUpdate() end
end

function UI:NativeWindowState(nativeOnly)
    local open, invite, focus, bags, other = false, false, false, false, false
    local function observe(name)
        if visible(_G[name]) then
            open=true
            if E:KeepsGameplayControls(name) or E:KeepsWorldNoticeControls(_G[name]) then bags=true else other=true end
        end
    end
    -- MBB's expansion flag also stays set with an empty drawer, and its mouse
    -- leave timeout may never start on touch. Only actual windows count here.
    for i=1,10 do
        if visible(_G["AceGUI30Frame"..i]) or visible(_G["MAFrameEditor"..i]) then open,other=true,true end
    end
    for _, name in ipairs(WINDOWS) do
        observe(name)
    end
    for name in pairs(UIPanelWindows or {}) do
        observe(name)
    end
    for i = 1, (NUM_CONTAINER_FRAMES or 13) do
        observe("ContainerFrame" .. i)
    end
    for i = 1, (STATICPOPUP_NUMDIALOGS or 4) do
        local popup = _G["StaticPopup" .. i]
        if visible(popup) then
            open=true
            if E:KeepsWorldNoticeControls(popup) then bags=true else other=true end
            if INVITES[popup.which] then invite = true end
            if focused(popup.editBox) then focus = true end
        end
    end
    if visible(LFGDungeonReadyDialog) or visible(ReadyCheckFrame) then invite = true end
    if not nativeOnly and self.chatOpen then
        for frame in pairs(self.chatFrames) do
            if visible(frame.editBox) and focused(frame.editBox) then focus = true end
        end
    end
    -- Covers native search/mail/trade edit boxes without inspecting their text.
    if GetCurrentKeyBoardFocus then
        local edit = GetCurrentKeyBoardFocus()
        if visible(edit) then focus = true end
    end
    return open, invite, focus, bags and not other and not focus and
        (nativeOnly or not self.chatOpen and not self.menuOpen)
end

function UI:UpdateChatAttention()
    if not self.chatPulse then return end
    local attention = false
    if not self.chatOpen then
        for conversation, count in pairs(self.conversations) do
            if count > 0 and (conversation == "PARTY" or conversation == "GUILD" or
                string.sub(conversation, 1, 8) == "WHISPER:" or
                string.sub(conversation, 1, 11) == "BN_WHISPER:") then attention = true; break end
        end
    end
    if attention == self.chatAttention then return end
    self.chatAttention = attention
    self.chatPulse:Stop()
    if attention then
        self.chatAttentionTint:Show()
        self.chatAttentionDim:SetAlpha(.05)
        self.chatAttentionDim:Show()
        self.chatPulse:Play()
    else
        self.chatAttentionTint:Hide()
        self.chatAttentionDim:Hide()
    end
end

function UI:Publish()
    if E.PinnedChat then E.PinnedChat:Refresh() end
    if not self.initialized then return end
    local native, invite, focus, inventoryOnly = self:NativeWindowState()
    if invite and self.menuOpen then self:CloseMenu(); return end
    self.invitePending = invite
    local label = invite and "!" or (self.unreadCount > 99 and "99+" or
        (self.unreadCount > 0 and tostring(self.unreadCount) or ""))
    if self.badgeLabel ~= label or self.badgeInvite ~= invite then
        self.badgeLabel, self.badgeInvite = label, invite
        E:Text(self.badgeText,label)
        self.badge:SetBackdropColor(invite and 0.75 or 0.55, invite and 0.46 or 0.035, 0.025, 1)
        if label == "" then self.badge:Hide() else self.badge:Show() end
    end
    self:UpdateChatAttention()
    local interface = native or self.chatOpen or (E.state and E.state.editMode) or false
    E:SetUIState({
        interfaceOpen = interface, menuOpen = self.menuOpen, chatOpen = self.chatOpen,
        invitePending = invite, unreadCount = self.unreadCount, textFocus = focus,
        inventoryOnly = inventoryOnly or false,
        trackerRect = self.trackerActive and TRACKER or false,
    })
end

function UI:GetStatus()
    -- UIParent can hide this root without stopping the independent bridge.
    -- Do not keep routing input to a hidden utility panel or an old edit box.
    if self.root and not self.root:IsVisible() then
        local native, invite, focus, inventoryOnly = self:NativeWindowState(true)
        return {
            interfaceOpen = native, menuOpen = false, chatOpen = false,
            unreadCount = self.unreadCount, invitePending = invite, textFocus = focus,
            inventoryOnly = inventoryOnly or false, trackerRect = false,
        }
    end
    return {
        menuOpen = self.menuOpen, chatOpen = self.chatOpen,
        unreadCount = self.unreadCount, invitePending = self.invitePending,
        trackerRect = self.trackerActive and TRACKER or false,
    }
end

function UI:ScrollTracker(delta)
    if not self.trackerActive then return end
    self.trackerOffset = max(0, min(self.trackerMax or 0, (self.trackerOffset or 0) + delta))
    self.tracker:SetVerticalScroll(self.trackerOffset)
    self.trackerSlider:SetValue(self.trackerOffset)
    self:ClipTrackerButtons()
end

function UI:FitTrackerPopups()
    if not self.tracker or not WatchFrameLines then return end
    local viewportScale = self.tracker:GetEffectiveScale()
    local lineScale = WatchFrameLines:GetEffectiveScale()
    local left, lineLeft = self.tracker:GetLeft(), WatchFrameLines:GetLeft()
    local gutter = self.trackerSlider and self.trackerSlider:GetWidth() or 24
    local available = self.tracker:GetWidth() - gutter - 4
    if not left or not lineLeft or viewportScale <= 0 or lineScale <= 0 or available <= 0 then return end
    for i = 1, (WATCHFRAME_NUM_POPUPS or 0) do
        local frame = _G["WatchFrameAutoQuestPopUp" .. i]
        if frame and frame:GetParent() == WatchFrameLines and frame:IsShown() and not blocked(frame) then
            local width = frame:GetWidth()
            if width and width > 0 then
                -- CoA's native cards start 30 points outside WatchFrameLines.
                -- Fit only these cards; retain their native animation, height,
                -- quest callbacks and the conservative native scroll extent.
                local scale = min(1, available * viewportScale / (width * lineScale))
                if math.abs(frame:GetScale() - scale) > 0.0001 then frame:SetScale(scale) end
                local frameScale = frame:GetEffectiveScale()
                local target = (left + 2) * viewportScale
                local current = frame:GetLeft()
                if not current or math.abs(current * frameScale - target) > 0.01 then
                    frame:SetPoint("LEFT", WatchFrameLines, "LEFT", (target - lineLeft * lineScale) / frameScale, 0)
                end
            end
        end
    end
end

function UI:ClipTrackerButtons()
    if not WatchFrame or not self.tracker then return end
    local top, bottom = self.tracker:GetTop(), self.tracker:GetBottom()
    local left, right = self.tracker:GetLeft(), self.tracker:GetRight()
    if not top or not bottom or not left or not right then return end
    local viewportScale = self.tracker:GetEffectiveScale()
    -- Display only (option): quest lines, POI numbers and the header ignore taps;
    -- quest item buttons, quest popup cards and the collapse button stay tappable.
    local function keeps(frame)
        if frame == WatchFrameCollapseExpandButton then return true end
        local name = frame.GetName and frame:GetName()
        return type(name) == "string" and (string.find(name, "^WatchFrameItem%d+$") or
            string.find(name, "^WatchFrameAutoQuestPopUp%d+$")) and true or false
    end
    local function clip(frame)
        if not frame or blocked(frame) or not frame:IsShown() then return end
        local ft, fb, fl, fr = frame:GetTop(), frame:GetBottom(), frame:GetLeft(), frame:GetRight()
        if not ft or not fb or not fl or not fr then return end
        local frameScale = frame:GetEffectiveScale()
        if frameScale <= 0 then return end
        -- GetTop/Left and hit insets use each frame's own scaled coordinates.
        -- Stock QuestPOI buttons have scale0.9, unlike their viewport parent.
        local ratio = viewportScale / frameScale
        local ct, cb, cl, cr = top * ratio, bottom * ratio, left * ratio, right * ratio
        local intersects = (self.trackerActive or (self.trackerShown and keeps(frame))) and
            ft > cb and fb < ct and fr > cl and fl < cr
        frame:EnableMouse(intersects and true or false)
        if intersects then
            frame:SetHitRectInsets(max(0, cl - fl), max(0, fr - cr), max(0, ft - ct), max(0, cb - fb))
        end
    end
    clip(WatchFrameHeader)
    clip(WatchFrameCollapseExpandButton)
    for _, button in pairs(WATCHFRAME_LINKBUTTONS or {}) do clip(button) end
    for i = 1, (WATCHFRAME_NUM_ITEMS or 0) do clip(_G["WatchFrameItem" .. i]) end
    for i = 1, (WATCHFRAME_NUM_POPUPS or 0) do clip(_G["WatchFrameAutoQuestPopUp" .. i]) end
    -- Native quest POI buttons are created dynamically and are not members of
    -- WATCHFRAME_LINKBUTTONS. Include them in the same hit clipping.
    if WatchFrameLines then
        for _, child in ipairs({ WatchFrameLines:GetChildren() }) do
            if child:IsObjectType("Button") then clip(child) end
        end
    end
end

function UI:UpdateTracker(force)
    if not WatchFrame or self.layingOutTracker then return end
    self:FitTrackerPopups()
    local hasContent = WatchFrameHeader and WatchFrameHeader:IsShown()
    self.trackerShown = hasContent and WatchFrame:IsShown() or false
    -- Display only leaves no tracker rect for the router: a drag over the list
    -- turns the camera and a tap cannot open the Quest Log by accident.
    self.trackerActive = self.trackerShown and not (E.db and E.db.trackerDisplayOnly) or false
    local height = max(30, 38 - (WatchFrame.nextOffset or 0)) * TRACKER_SCALE
    local viewportHeight = self.tracker:GetHeight()
    if not force and self.trackerLastActive == self.trackerActive and self.trackerLastShown == self.trackerShown and
            self.trackerLastHeight == height and self.trackerLastViewport == viewportHeight then return end
    self.trackerLastActive, self.trackerLastHeight, self.trackerLastViewport = self.trackerActive, height, viewportHeight
    self.trackerLastShown = self.trackerShown
    self.trackerMax = max(0, height - viewportHeight)
    self.trackerSlider:SetMinMaxValues(0, self.trackerMax)
    if self.trackerMax > 0 and self.trackerActive then self.trackerSlider:Show() else self.trackerSlider:Hide() end
    -- Keep the native WatchFrame visible for event/layout updates, but release
    -- the viewport's mouse area when it contains no objectives.
    self.tracker:EnableMouse(self.trackerActive)
    self.tracker:EnableMouseWheel(self.trackerActive)
    if self.trackerActive then self:ScrollTracker(0) else
        self.trackerOffset = 0
        self.tracker:SetVerticalScroll(0)
        self:ClipTrackerButtons()
    end
end

function UI:LayoutTracker()
    if not WatchFrame or InCombatLockdown() or self.layingOutTracker then return end
    self.layingOutTracker = true
    E:Point(self.tracker, TRACKER.x, TRACKER.y, TRACKER.width, TRACKER.height)
    WatchFrame:SetParent(self.tracker)
    WatchFrame:SetScale(TRACKER_SCALE)
    WatchFrame:SetClampedToScreen(false)
    WatchFrame:ClearAllPoints()
    WatchFrame:SetPoint("TOPLEFT", self.tracker, "TOPLEFT", 0, 0)
    WatchFrame:SetWidth(max(80, (self.tracker:GetWidth() - 24) / TRACKER_SCALE))
    -- Native WatchFrame drops entries below its own bottom. Give it room to
    -- produce all native rows; the ScrollFrame alone bounds drawing/hit input.
    WatchFrame:SetHeight(32768)
    WATCHFRAME_EXPANDEDWIDTH = WatchFrame:GetWidth()
    WATCHFRAME_MAXLINEWIDTH = max(40, WATCHFRAME_EXPANDEDWIDTH - 12)
    self.tracker:SetScrollChild(WatchFrame)
    self.trackerSlider:ClearAllPoints()
    local sx, sy = UIParent:GetWidth() / 1672, UIParent:GetHeight() / 941
    self.trackerSlider:SetPoint("TOPRIGHT", self.tracker, "TOPRIGHT", 0, -12 * sy)
    self.trackerSlider:SetPoint("BOTTOMRIGHT", self.tracker, "BOTTOMRIGHT", 0, 12 * sy)
    self.trackerSlider:SetWidth(24 * sx)
    self.trackerSlider:GetThumbTexture():SetWidth(24 * sx)
    self.trackerSlider:GetThumbTexture():SetHeight(36 * sy)
    self.layingOutTracker = false
    if WatchFrame_Update then WatchFrame_Update(WatchFrame) end
    self:UpdateTracker(true)
end

-- Enlarge the original Wrath frames, including their live scripts and textures.
-- Do not recreate unit frames or replace the native friends button.
function UI:LayoutFriendsButton(button, count)
    local width,height=button:GetWidth(),button:GetHeight()
    -- Keep native social artwork whole; micro-menu crop coordinates cut its top.
    for _,getter in ipairs({"GetNormalTexture","GetPushedTexture","GetHighlightTexture"}) do
        local texture=button[getter] and button[getter](button)
        if texture then
            texture:ClearAllPoints();texture:SetPoint("CENTER",button,"CENTER",0,height*.1)
            texture:SetWidth(width*.75);texture:SetHeight(height*.65)
            texture:SetTexCoord(0,1,0,1)
        end
    end
    if count then
        local path,_,flags=count:GetFont()
        count:SetFont(path or "Fonts\\FRIZQT__.TTF",height*.19,flags)
        count:ClearAllPoints();count:SetPoint("BOTTOM",button,"BOTTOM",0,height*.04)
        count:SetWidth(width*.9);count:SetHeight(height*.21);count:SetJustifyH("CENTER")
    end
end

function UI:LayoutNativeHUD()
    local sx, sy = UIParent:GetWidth() / 1672, UIParent:GetHeight() / 941
    local inset = E.Titan and E.Titan:TopInset() or 0
    local function scale(frame, factor)
        if not frame or E:UserMoved(frame) then return end
        frame.imitoBaseScale = frame.imitoBaseScale or frame:GetScale()
        frame:SetScale(frame.imitoBaseScale * factor)
    end
    local function font(region, size)
        if not region then return end
        local path = region:GetFont()
        if path then region:SetFont(path, size, "OUTLINE") end
    end
    scale(PlayerFrame, 1.50)
    if PlayerFrame and not E:UserMoved(PlayerFrame) then
        PlayerFrame:ClearAllPoints()
        PlayerFrame:SetPoint("TOPLEFT", UIParent, "TOPLEFT", 8*sx/PlayerFrame:GetScale(), -(8*sy+inset)/PlayerFrame:GetScale())
    end
    if TargetFrame then
        -- Native SecureUnitButton's existing menu callback handles the target
        -- type, available commands and combat restrictions. No replacement menu.
        TargetFrame:SetAttribute("*type1", "menu")
        if not E:UserMoved(TargetFrame) then
            TargetFrame:ClearAllPoints()
            TargetFrame:SetPoint("TOPLEFT", UIParent, "TOPLEFT", 430*sx/TargetFrame:GetScale(), -(8*sy+inset)/TargetFrame:GetScale())
        end
    end
    if XPerl_Target then
        XPerl_Target:SetAttribute("*type1", "menu")
        if XPerl_Target.nameFrame then XPerl_Target.nameFrame:SetAttribute("*type1", "menu") end
    end
    for _, bar in pairs({PlayerFrameHealthBar, PlayerFrameManaBar}) do
        bar.forceShow, bar.showNumeric = true, true
        font(bar.TextString, 13)
        if TextStatusBar_UpdateTextString then TextStatusBar_UpdateTextString(bar) end
    end
    font(PlayerLevelText, 15)
    font(PlayerName, 14)
    scale(MinimapCluster, 1.15)
    if MinimapCluster and not E:UserMoved(MinimapCluster) then
        MinimapCluster:ClearAllPoints()
        MinimapCluster:SetPoint("TOPRIGHT", UIParent, "TOPRIGHT", -4*sx/MinimapCluster:GetScale(), -(4*sy+inset)/MinimapCluster:GetScale())
    end
    scale(BuffFrame, 1.18)
    scale(ConsolidatedBuffs, 1.18)
    scale(TemporaryEnchantFrame, 1.18)
    if ConsolidatedBuffs and MinimapCluster and not E:UserMoved(ConsolidatedBuffs) then
        ConsolidatedBuffs:ClearAllPoints()
        ConsolidatedBuffs:SetPoint("TOPRIGHT", MinimapCluster, "TOPLEFT", -12, -12)
    end
    if BuffFrame and ConsolidatedBuffs and not E:UserMoved(BuffFrame) then
        BuffFrame:ClearAllPoints()
        BuffFrame:SetPoint("TOPRIGHT", ConsolidatedBuffs, "TOPRIGHT", 0, 0)
    end
    if FriendsMicroButton then
        -- Keep the native social logic, with access through Menu only.
        FriendsMicroButton:SetParent(self.friendsLayout)
        FriendsMicroButton:EnableMouse(false)
    end
end

function UI:LayoutExperience()
    if E.Experience then E.Experience:Initialize();E.Experience:Layout() end
end

function UI:SetLayout()
    if not self.initialized then return end
    if InCombatLockdown() then self.layoutPending = true; return end
    E:Center(self.menuButton, 36.0, 570.376347521, 36)
    E:Center(self.bagButton, 36.0, 653.190214042, 36)
    E:Center(self.chatButton, 36.000004406, 738.019590236, 36)
    E:Center(self.sheathButton, 480.756942146, 900.715334492, 30)
    E:Center(self.mapButton, 36.0, 488.71540393, 36)
    local mx, my = E:TouchPosition(112, 260)
    local size = E:GetTouchScale()
    local sx,sy=UIParent:GetWidth()/E.WIDTH,UIParent:GetHeight()/E.HEIGHT
    -- A small action-bar scale must not shrink the menu's touch targets.
    -- Size in screen-relative units, including high-resolution game modes.
    local unit=math.min(sx,sy)
    local menuUnit=unit*math.max(1,size)
    local rowHeight=max(76,88*menuUnit)
    local cardWidth=max(240,320*menuUnit)
    local maxWidth=UIParent:GetWidth()-24
    local columns=max(1,min(3,floor((maxWidth-14)/cardWidth)))
    local rows=math.ceil(#MENU/columns)
    local menuWidth=min(maxWidth,columns*cardWidth+14)
    local menuHeight=min(UIParent:GetHeight()-24,rows*rowHeight+14)
    self.menuColumns=columns
    local padding=12*unit
    mx=max(padding/sx,min(mx,(UIParent:GetWidth()-menuWidth-padding)/sx))
    my=max(padding/sy,min(my,(UIParent:GetHeight()-menuHeight-padding)/sy))
    E:Point(self.menuPanel, mx, my, menuWidth/sx, menuHeight/sy)
    if E.LayoutEditor then E.LayoutEditor:Popup(self.menuPanel) end
    self.menuScroll:ClearAllPoints()
    self.menuScroll:SetPoint("TOPLEFT", self.menuPanel, "TOPLEFT", 7, -7)
    self.menuScroll:SetPoint("BOTTOMRIGHT", self.menuPanel, "BOTTOMRIGHT", -7, 7)
    local width = max(100, self.menuPanel:GetWidth() - 14)
    self.menuRowHeight=rowHeight
    self.menuContent:SetWidth(width)
    self.menuContent:SetHeight(rowHeight * rows)
    local cellWidth=width/columns
    for i, button in ipairs(self.menuRows) do
        button:ClearAllPoints()
        button:SetPoint("TOPLEFT", self.menuContent, "TOPLEFT", ((i-1)%columns)*cellWidth, -floor((i-1)/columns)*rowHeight)
        button:SetWidth(cellWidth)
        button:SetHeight(rowHeight)
        local iconSize=min(rowHeight-12,max(28,38*menuUnit))
        button.menuIcon:SetWidth(iconSize);button.menuIcon:SetHeight(iconSize)
        local face,_,flags=button.menuLabel:GetFont()
        if face then button.menuLabel:SetFont(face,max(14,22*menuUnit),flags) end
        E:LayoutMenuHelp(button,menuUnit)
    end
    self:ScrollMenu(0)
    E:Point(self.chatBackground, 105, 265, 920, 465)
    -- Keep the exit/compose row above the native corpse notice, which can
    -- remain visible while a ghost opens chat. Closing chat restores movement.
    self.chatClose:ClearAllPoints()
    self.chatClose:SetPoint("BOTTOMRIGHT", self.chatBackground, "TOPRIGHT", -9, 9)
    self.chatClose:SetWidth(78); self.chatClose:SetHeight(32)
    self.compose:ClearAllPoints()
    self.compose:SetPoint("BOTTOMRIGHT", self.chatBackground, "TOPRIGHT", -97, 9)
    self.compose:SetWidth(108); self.compose:SetHeight(32)
    self:LayoutNativeHUD()
    self:LayoutChat()
    self:LayoutTracker()
    self:LayoutExperience()
    if E.PinnedChat then E.PinnedChat:Layout() end
    self.layoutPending = false
end

function UI:Initialize(core)
    if self.initialized then return end
    E = core
    self.menuOpen, self.chatOpen, self.unreadCount = false, false, 0
    self.unread, self.conversations, self.incoming, self.recentIDs = {}, {}, {}, {}
    self.pending, self.delivered, self.chatFrames, self.chatStable, self.chatRootHooks = {}, {}, {}, {}, {}
    self.root = CreateFrame("Frame", "WoWImitoUtilityRoot", UIParent)
    self.root:SetAllPoints(UIParent)
    self.root:SetFrameStrata("MEDIUM")
    self.friendsLayout=CreateFrame("Frame","WoWImitoFriendsLayout",UIParent)
    self.friendsLayout:EnableMouse(false);self.friendsLayout:Hide()
    self.menuButton = E:CreateCircle(self.root, "WoWImitoMenuButton", 31, nil, "empty")
    self.bagButton = E:CreateCircle(self.root, "WoWImitoBagButton", 32, nil, "empty")
    self.chatButton = E:CreateCircle(self.root, "WoWImitoChatButton", 35, nil, "empty")
    self.sheathButton = E:CreateCircle(self.root, "WoWImitoSheathButton", 30)
    self.sheathButton:SetFrameLevel(40)
    E:SetControlArt(self.sheathButton, E.ART .. "FlatSheath.tga")
    self.sheathButton:RegisterForClicks("LeftButtonUp")
    self.sheathButton:SetScript("OnClick", function() E.Social:ToggleWeapon() end)
    self.mapButton = E:CreateCircle(self.root, "WoWImitoMapButton", 36)
    self.mapButton:SetFrameLevel(40)
    E:SetControlArt(self.mapButton, E.ART .. "FlatMap.tga")
    self.mapButton:RegisterForClicks("LeftButtonUp")
    self.mapButton:SetScript("OnClick", function() ToggleFrame(WorldMapFrame) end)
    self.menuButton:SetScript("OnClick", function() self:ToggleMenu() end)
    self.bagButton:SetScript("OnClick",function() self:CloseMenu();OpenAllBags() end)
    self.chatButton:SetScript("OnClick", function() self:ToggleChat() end)
    E:SetControlArt(self.menuButton, E.ART .. "FlatMenu.tga")
    E:SetControlArt(self.bagButton, E.ART .. "FlatBag.tga")
    E:SetControlArt(self.chatButton, E.ART .. "FlatChat.tga")
    -- Keep the new gold border intact. Unread-message attention is confined
    -- to the centered inner glyph; the badge remains independently readable.
    self.chatAttentionTint = self.chatButton:CreateTexture(nil, "OVERLAY")
    self.chatAttentionTint:SetTexture(.18, .95, .86)
    self.chatAttentionTint:SetBlendMode("MOD")
    self.chatAttentionTint:SetPoint("CENTER", self.chatButton.glyph, "CENTER")
    self.chatAttentionTint:Hide()
    self.chatAttentionDim = self.chatButton:CreateTexture(nil, "OVERLAY")
    self.chatAttentionDim:SetTexture(0, 0, 0)
    self.chatAttentionDim:SetAllPoints(self.chatAttentionTint)
    self.chatAttentionDim:SetAlpha(.05)
    self.chatAttentionDim:Hide()
    local chatLayout = self.chatButton.LayoutCircle
    self.chatButton.LayoutCircle = function(button, width, height)
        chatLayout(button, width, height)
        self.chatAttentionTint:SetWidth(width * .5)
        self.chatAttentionTint:SetHeight(height * .5)
    end
    -- Only the bubble gently darkens/brightens over two seconds. A native
    -- texture animation avoids per-frame Lua and leaves the badge readable.
    self.chatPulse = self.chatAttentionDim:CreateAnimationGroup()
    self.chatPulse:SetLooping("BOUNCE")
    local pulse = self.chatPulse:CreateAnimation("Alpha")
    pulse:SetFromAlpha(.05); pulse:SetToAlpha(.4); pulse:SetDuration(1); pulse:SetSmoothing("IN_OUT")
    self.menuButton.ring:Hide()
    self.chatButton.ring:Hide()
    for _, button in ipairs({self.menuButton,self.chatButton}) do
        for _, row in ipairs(button.iconRows) do row:Hide() end
    end
    self.badge = CreateFrame("Frame", nil, self.chatButton)
    self.badge:SetWidth(29); self.badge:SetHeight(24)
    self.badge:SetPoint("TOPRIGHT", self.chatButton, "TOPRIGHT", 3, 3)
    backdrop(self.badge)
    self.badgeText = self.badge:CreateFontString(nil, "OVERLAY", "GameFontNormal")
    self.badgeText:SetPoint("CENTER")
    self.badgeText:SetTextColor(1, 0.95, 0.8)
    self.menuShield = CreateFrame("Button", "WoWImitoMenuShield", UIParent)
    self.menuShield:SetAllPoints(UIParent); self.menuShield:SetFrameStrata("DIALOG")
    self.menuShield:RegisterForClicks("AnyUp")
    self.menuShield:SetScript("OnClick", function() self:CloseMenu() end)
    self.menuShield:Hide()
    self.menuPanel = CreateFrame("Frame", "WoWImitoMenuPanel", self.menuShield)
    self.menuPanel:SetFrameLevel(self.menuShield:GetFrameLevel() + 2)
    self.menuPanel:EnableMouse(true)
    self.menuPanel:Hide()
    backdrop(self.menuPanel)
    self.menuPanel:SetScript("OnHide", function() if self.menuOpen then self:CloseMenu() end end)
    self.menuScroll = CreateFrame("ScrollFrame", nil, self.menuPanel)
    self.menuContent = CreateFrame("Frame", nil, self.menuScroll)
    self.menuScroll:SetScrollChild(self.menuContent)
    self.menuScroll:EnableMouseWheel(true)
    self.menuScroll:SetScript("OnMouseWheel", function(_, delta) self:ScrollMenu(delta) end)
    self.menuRows = {}
    for i, entry in ipairs(MENU) do
        local index = i
        local b = CreateFrame("Button", nil, self.menuContent)
        local icon = b:CreateTexture(nil, "ARTWORK")
        icon:SetTexture(entry[2]); icon:SetWidth(32); icon:SetHeight(32)
        icon:SetPoint("LEFT", b, "LEFT", 8, 0)
        local label = b:CreateFontString(nil, "OVERLAY", "GameFontNormal")
        label:SetPoint("LEFT", icon, "RIGHT", 9, 0); label:SetPoint("RIGHT", b, "RIGHT", -5, 0)
        label:SetJustifyH("LEFT"); E:Text(label,entry[1])
        b.menuIcon,b.menuLabel=icon,label
        E:AddMenuHelp(b,entry[1])
        b:SetHighlightTexture("Interface\\QuestFrame\\UI-QuestTitleHighlight")
        b:SetScript("OnClick", function() self:SelectMenu(index) end)
        self.menuRows[i] = b
    end
    self.chatGate = CreateFrame("Frame", "WoWImitoChatPanel", UIParent)
    self.chatGate:SetAllPoints(UIParent); self.chatGate:SetFrameStrata("DIALOG"); self.chatGate:Hide()
    self.chatGate:SetScript("OnHide", function() if self.chatOpen then self:CloseChat() end end)
    self.chatBackground = CreateFrame("Frame", nil, self.chatGate)
    self.chatBackground:SetFrameLevel(self.chatGate:GetFrameLevel() + 1)
    backdrop(self.chatBackground); self.chatBackground:EnableMouse(true)
    self.chatClose = textButton(self.chatBackground, "Close", function() self:CloseChat() end)
    self.compose = textButton(self.chatBackground, "Write", function()
        local frame = FCFDock_GetSelectedWindow and FCFDock_GetSelectedWindow(GENERAL_CHAT_DOCK) or ChatFrame1
        if frame and frame.editBox then
            ChatEdit_ActivateChat(frame.editBox)
            self:Publish()
        end
    end)
    if E.PinnedChat then E.PinnedChat:Initialize(self.chatBackground) end
    self.tracker = CreateFrame("ScrollFrame", "WoWImitoQuestViewport", UIParent)
    self.tracker:SetFrameStrata("LOW")
    self.tracker:EnableMouseWheel(true)
    self.tracker:SetScript("OnMouseWheel", function(_, delta) self:ScrollTracker(-delta * 36) end)
    self.trackerSlider = CreateFrame("Slider", "WoWImitoQuestScrollBar", self.tracker)
    self.trackerSlider:SetOrientation("VERTICAL"); self.trackerSlider:SetValueStep(1)
    self.trackerSlider:SetThumbTexture("Interface\\Buttons\\UI-ScrollBar-Knob")
    self.trackerSlider:GetThumbTexture():SetWidth(16); self.trackerSlider:GetThumbTexture():SetHeight(28)
    self.trackerSlider:SetScript("OnValueChanged", function(_, value)
        self.trackerOffset = value
        self.tracker:SetVerticalScroll(value)
        self:ClipTrackerButtons()
    end)
    for _, name in ipairs({ "WoWImitoMenuPanel", "WoWImitoChatPanel" }) do
        table.insert(UISpecialFrames, name)
    end
    if E.Actions and E.Actions.RegisterBlockingFrame then
        E.Actions:RegisterBlockingFrame(self.menuPanel)
        E.Actions:RegisterBlockingFrame(self.chatGate)
    end
    self.initialized = true
    if E.Map then E.Map:Initialize() end
    self:AdoptChatFrames()
    self:RegisterNativeBlockers()
    if ChatEdit_ActivateChat then
        hooksecurefunc('ChatEdit_ActivateChat',function(edit)
            if E.Controller and E.Controller.cpActive and not self.chatOpen then
                self:CloseMenu()
                self.chatOpen=true
                self.chatGate:Show()
                self.chatStable={}
                edit:SetFocus()
                self:Publish()
            end
        end)
    end
    if Bagnon and Bagnon.CreateFrame then
        hooksecurefunc(Bagnon, "CreateFrame", function() self:RegisterNativeBlockers() end)
    end
    if FCF_OpenTemporaryWindow then
        hooksecurefunc("FCF_OpenTemporaryWindow", function() self:AdoptChatFrames() end)
    end
    if FCF_OpenNewWindow then hooksecurefunc("FCF_OpenNewWindow", function() self:AdoptChatFrames() end) end
    if FCF_MinimizeFrame then hooksecurefunc("FCF_MinimizeFrame", function() self:AdoptChatFrames() end) end
    if WatchFrame_Update then hooksecurefunc("WatchFrame_Update", function() self:UpdateTracker(true) end) end
    if UIParent_ManageFramePositions then
        hooksecurefunc("UIParent_ManageFramePositions", function() self.layoutPending = true end)
    end
    if WatchFrame_SetWidth then hooksecurefunc("WatchFrame_SetWidth", function() self.layoutPending = true end) end
    -- Titan adjusts native frames after a display change. Reapply our edge
    -- anchor after that pass, while honoring explicit MoveAnything positions.
    if TitanMovableFrame_MoveFrames then
        hooksecurefunc("TitanMovableFrame_MoveFrames", function()
            if not InCombatLockdown() then self:LayoutNativeHUD() end
        end)
    end
    for event in pairs(INCOMING) do self.root:RegisterEvent(event) end
    self.root:RegisterEvent("ADDON_LOADED"); self.root:RegisterEvent("PLAYER_REGEN_ENABLED")
    self.root:RegisterEvent("PLAYER_ENTERING_WORLD"); self.root:RegisterEvent("UPDATE_CHAT_WINDOWS")
    self.root:RegisterEvent("UPDATE_FLOATING_CHAT_WINDOWS")
    self.root:SetScript("OnEvent", function(_, event, ...)
        if INCOMING[event] then self:OnChatEvent(event, ...)
        elseif event == "PLAYER_REGEN_ENABLED" then self.layoutPending = true
        else self.adoptPending = true; self.layoutPending = true end
    end)
    local elapsed = 0
    self.root:SetScript("OnUpdate", function(_, dt)
        elapsed = elapsed + dt
        if elapsed < 0.15 then return end
        elapsed = 0
        if self.adoptPending and not InCombatLockdown() then
            self.adoptPending = false; self:AdoptChatFrames(); self:RegisterNativeBlockers()
        end
        if self.layoutPending and not InCombatLockdown() then self:SetLayout() end
        self:ShowChatInput()
        self:ProcessDeliveries()
        self:MarkVisibleRead()
        self:UpdateTracker()
        self:Publish()
    end)
    self:SetLayout()
    self:Publish()
end
