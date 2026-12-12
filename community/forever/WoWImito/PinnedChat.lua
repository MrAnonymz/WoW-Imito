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
-- Compact read-only mirror of the player's main chat. Event driven, bounded
-- history; no polling, copied channels or second set of chat/network handlers.
local E=WoWImito or ImitoLegacy
local P={};E.PinnedChat=P
function P:OnFirstWorldEntry()
    if self.enteredWorld then return end
    self.enteredWorld=true
    local chat=E.UI or E
    if chat.chatOpen then chat:CloseChat() end
    self:Refresh()
end
function P:Enabled() return E.db and E.db.chatPinned==true end
local function fitLabel(button)
    E:FitButtonLabel(button)
end
function P:Refresh()
    if not self.frame then return end
    local chat=E.UI or E
    local world=E.state and E.state.world or E.world
    local visible=world and self.enteredWorld and self:Enabled() and not chat.chatOpen and
        (E~=WoWImito or E.touchUI) and not (E.Controller and E.Controller.cpActive)
    visible=not not visible
    if self.visible~=visible then
        self.visible=visible
        if visible then self.frame:Show() else self.frame:Hide() end
    end
    local pinned=self:Enabled()
    local changed=self.toggle and self.lastPinned~=pinned
    if changed then
        self.lastPinned=pinned;E:Text(self.toggle,pinned and "Pin: on" or "Pin: off")
        fitLabel(self.toggle)
    end
    local chatOpen=not not chat.chatOpen
    if chatOpen and not self.chatWasOpen then
        fitLabel(self.toggle)
        fitLabel(chat.compose)
        fitLabel(chat.chatClose)
    end
    self.chatWasOpen=chatOpen
end
function P:Toggle()
    if not E.db then return end
    E.db.chatPinned=not self:Enabled();self:Layout();self:Refresh()
end
function P:Layout()
    if not self.frame then return end
    local s=math.min(UIParent:GetWidth()/1672,UIParent:GetHeight()/941)
    local f=self.frame
    f:ClearAllPoints();f:SetWidth(math.max(250,350*s));f:SetHeight(math.max(95,125*s))
    local left,top=100*s,410*s
    local editor=E.LayoutEditor
    if editor then
        local x,y,r=editor:NativePosition(17)
        local gap=math.max(12,24*s)
        left=math.max(left,x-f:GetWidth()/2)
        top=y-r-gap-f:GetHeight()
        -- Leave the map/menu column and the movement circle accessible.
        for _,id in ipairs({14,34}) do
            local control=editor.frames[id]
            if control then
                local cx=control:GetCenter()
                if cx then
                    local ratio=control:GetEffectiveScale()/UIParent:GetEffectiveScale()
                    left=math.max(left,(cx+control:GetWidth()/2)*ratio+gap)
                end
            end
        end
    end
    left=math.max(4,math.min(UIParent:GetWidth()-f:GetWidth()-4,left))
    top=math.max(4,math.min(UIParent:GetHeight()-f:GetHeight()-4,top))
    f:SetPoint("TOPLEFT",UIParent,"TOPLEFT",left,-top)
    if E.LayoutEditor then E.LayoutEditor:Place(f,32) end
end
function P:Initialize(panel)
    if self.frame then return end
    local f=CreateFrame("Frame","ImitoPinnedChat",UIParent);self.frame=f
    f:Hide();self.visible=false
    f:SetFrameStrata("LOW");f:EnableMouse(false);f:SetClampedToScreen(true)
    f:SetBackdrop({bgFile="Interface\\Tooltips\\UI-Tooltip-Background",edgeFile="Interface\\Tooltips\\UI-Tooltip-Border",edgeSize=12})
    f:SetBackdropColor(.025,.03,.045,.8);f:SetBackdropBorderColor(.55,.46,.25,.8)
    local messages=CreateFrame("ScrollingMessageFrame",nil,f);self.messages=messages
    messages:SetPoint("TOPLEFT",f,"TOPLEFT",10,-9);messages:SetPoint("BOTTOMRIGHT",f,"BOTTOMRIGHT",-10,9)
    messages:SetFont(STANDARD_TEXT_FONT or "Fonts\\FRIZQT__.TTF",14,"OUTLINE")
    messages:SetJustifyH("LEFT");messages:SetMaxLines(80);messages:SetFading(false);messages:EnableMouse(false)
    if ChatFrame1 and ChatFrame1.AddMessage then
        local original=ChatFrame1.AddMessage
        ChatFrame1.AddMessage=function(chat,message,r,g,b,id,addToStart)
            original(chat,message,r,g,b,id,addToStart)
            if type(message)=="string" then messages:AddMessage(message,r or 1,g or 1,b or 1) end
        end
    end
    local button=CreateFrame("Button",nil,panel,"UIPanelButtonTemplate");self.toggle=button
    button:SetWidth(100);button:SetHeight(32);button:SetPoint("BOTTOMLEFT",panel,"TOPRIGHT",8,9)
    button:SetScript("OnClick",function() P:Toggle() end)
    self:Layout();self:Refresh()
end
