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
-- Player-initiated native UI actions. No messages, macros or game actions run
-- in the background. Shared with original 1.12/2.4.3 (Lua 5.0 syntax).
local E=WoWImito or ImitoLegacy
local S={};E.Social=S
local function editBox()
    local chat=FCFDock_GetSelectedWindow and FCFDock_GetSelectedWindow(GENERAL_CHAT_DOCK)
        or DEFAULT_CHAT_FRAME or ChatFrame1
    return (ChatEdit_GetActiveWindow and ChatEdit_GetActiveWindow()) or (chat and chat.editBox) or ChatFrameEditBox
end
local function count(t) local n=0;for _ in ipairs(t) do n=n+1 end;return n end
function S:Languages()
    local result={}
    local size=GetNumLanguages or (C_ChatInfo and C_ChatInfo.GetNumLanguages)
    local get=GetLanguageByIndex or (C_ChatInfo and C_ChatInfo.GetLanguageByIndex)
    if size and get then
        for i=1,size() do
            local name,id=get(i)
            if name and name~="" then table.insert(result,{name=name,id=id}) end
        end
    end
    return result
end
function S:SetLanguage(language)
    -- Re-read known languages when clicked (forms and quests can change them).
    for _,known in ipairs(self:Languages()) do
        if known.name==language.name and known.id==language.id then
            if E.UI and E.UI.ToggleChat then
                if not E.UI.chatOpen then E.UI:ToggleChat() end
            elseif E.OpenChat then E:OpenChat() end
            local edit=editBox()
            if not edit then E:Message("Open chat to choose its language.");return end
            if edit.SetGameLanguage then edit:SetGameLanguage(known.name,known.id)
            else
                edit.language,edit.languageID=known.name,known.id
                if ChatEdit_UpdateHeader then ChatEdit_UpdateHeader(edit) end
            end
            -- Capture after the change so hiding/reopening chat preserves it.
            if E.UI and E.UI.CaptureDraft then E.UI:CaptureDraft(edit) end
            E:Message("Chat language: "..known.name)
            return true
        end
    end
    E:Message("That language is no longer available to this character.")
end
function S:Quests()
    local result={}
    local modern=C_QuestLog and C_QuestLog.GetInfo and C_QuestLog.GetNumQuestLogEntries
    local size=modern or GetNumQuestLogEntries
    if not size then return result end
    for i=1,size() do
        local title,header,id
        if modern then
            local info=C_QuestLog.GetInfo(i)
            if info then title,header,id=info.title,info.isHeader,info.questID end
        elseif GetQuestLogTitle then
            local level,tag,collapsed,complete,daily
            title,level,tag,header,collapsed,complete,daily,id=GetQuestLogTitle(i)
        end
        if title and not header then table.insert(result,{name=title,index=i,id=id,modern=not not modern}) end
    end
    return result
end
function S:LinkQuest(quest)
    -- A log index can refer to a different quest after abandoning/completing one.
    for _,current in ipairs(self:Quests()) do
        if (quest.id and quest.id>0 and quest.id==current.id) or
                (not (quest.id and quest.id>0) and quest.name==current.name) then
            local link=GetQuestLink and GetQuestLink(current.modern and current.id or current.index)
            -- Original Vanilla has no native quest hyperlinks. Insert its title
            -- as text, without inventing a link that the client cannot open.
            return E:InsertChatLink(link or ("["..current.name.."]"))
        end
    end
    E:Message("This quest is no longer in your quest log.")
end
function S:ToggleWeapon()
    if ToggleSheath then ToggleSheath() end
end
function S:Show(kind)
    local entries=kind=="quests" and self:Quests() or self:Languages()
    if count(entries)==0 then
        E:Message(kind=="quests" and "Your quest log is empty." or "No character languages are available.")
        return
    end
    if not self.frame then self:Create() end
    self.entries,self.kind,self.page=entries,kind,1
    E:Text(self.frame.title,kind=="quests" and "Link quest in chat" or "Character language")
    self:Page(0);self.frame:Show()
end
function S:Page(delta)
    local pages=math.max(1,math.ceil(count(self.entries)/6))
    self.page=math.max(1,math.min(pages,self.page+delta))
    local f=self.frame
    for i,b in ipairs(f.rows) do
        local entry=self.entries[(self.page-1)*6+i]
        if entry then
            b:SetText(entry.name);b:Show()
            b:SetScript("OnClick",function()
                f:Hide()
                if S.kind=="quests" then S:LinkQuest(entry) else S:SetLanguage(entry) end
            end)
        else b:Hide() end
    end
    f.page:SetText(self.page.." / "..pages)
    if self.page>1 then f.previous:Enable() else f.previous:Disable() end
    if self.page<pages then f.next:Enable() else f.next:Disable() end
    f:SetScale(math.min(1.4,(UIParent:GetWidth()-24)/480,(UIParent:GetHeight()-24)/470))
end
function S:Create()
    local f=CreateFrame("Frame","ImitoSocialDialog",UIParent);self.frame=f
    f:Hide();f:SetWidth(480);f:SetHeight(470);f:SetPoint("CENTER",UIParent,"CENTER")
    f:SetFrameStrata("DIALOG");f:SetFrameLevel(100);f:EnableMouse(true);f:SetClampedToScreen(true)
    f:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",edgeSize=16})
    f:SetBackdropColor(.025,.03,.045,.98);f:SetBackdropBorderColor(.72,.56,.27,1)
    f.title=f:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
    f.title:SetPoint("TOP",f,"TOP",0,-18)
    local function button(text,x,y,width,callback)
        local b=CreateFrame("Button",nil,f,"UIPanelButtonTemplate")
        b:SetPoint("TOPLEFT",f,"TOPLEFT",x,y);b:SetWidth(width);b:SetHeight(44)
        E:Text(b,text);b:SetScript("OnClick",callback);return b
    end
    f.rows={}
    for i=1,6 do f.rows[i]=button("",20,-48-(i-1)*50,440,nil) end
    f.previous=button("Previous",20,-352,140,function() S:Page(-1) end)
    f.next=button("Next",320,-352,140,function() S:Page(1) end)
    f.page=f:CreateFontString(nil,"OVERLAY","GameFontHighlight")
    f.page:SetPoint("TOP",f,"TOP",0,-367)
    button("Close",160,-408,160,function() f:Hide() end)
    table.insert(UISpecialFrames,"ImitoSocialDialog")
    local function publish() if E.UI and E.UI.Publish then E.UI:Publish() end end
    f:SetScript("OnShow",publish);f:SetScript("OnHide",publish)
    if E.Actions and E.Actions.RegisterBlockingFrame then E.Actions:RegisterBlockingFrame(f) end
end
