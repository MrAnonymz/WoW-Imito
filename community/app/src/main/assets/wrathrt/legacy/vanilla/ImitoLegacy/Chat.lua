-- Keep Blizzard history, channels and tabs; gate only their presentation.
local E=ImitoLegacy
function E:OpenChat()
    if not self.chatGate then return end
    self:LayoutChat()
    self.menu:Hide();self.chatOpen=true;self.chatGate:Show()
    self.unread=0;self:UpdateChatAttention()
end
function E:CloseChat()
    self.chatOpen=false
    ChatFrameEditBox:ClearFocus();ChatFrameEditBox:Hide()
    if self.chatGate:IsShown() then self.chatGate:Hide() end
end
function E:ToggleChat()
    if self.chatOpen then self:CloseChat() else self:OpenChat() end
end
function E:LayoutChat()
    local panel=self.chatBackground
    if not panel or self.chatLayoutBusy then return end
    self.chatLayoutBusy=true
    local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
    panel:ClearAllPoints();panel:SetPoint("TOPLEFT",UIParent,"TOPLEFT",105*sx,-265*sy)
    panel:SetWidth(920*sx);panel:SetHeight(465*sy)
    for chat in pairs(self.chatFrames or {}) do
        chat:ClearAllPoints();chat:SetPoint("TOPLEFT",panel,"TOPLEFT",32,-64)
        chat:SetWidth(panel:GetWidth()-50);chat:SetHeight(panel:GetHeight()-84)
    end
    ChatFrameEditBox:ClearAllPoints();ChatFrameEditBox:SetPoint("TOPLEFT",panel,"BOTTOMLEFT",6,-8)
    ChatFrameEditBox:SetWidth(math.min(508,panel:GetWidth()-12))
    self.chatLayoutBusy=false
end
function E:CreateChat()
    self.chatOpen=false;self.chatFrames={}
    self.chatGate=CreateFrame("Frame","ImitoLegacyChatPanel",UIParent)
    self.chatGate:SetAllPoints(UIParent);self.chatGate:SetFrameStrata("DIALOG")
    self.chatGate:Hide()
    self.chatGate:SetScript("OnHide",function() if E.chatOpen then E:CloseChat() end end)
    table.insert(UISpecialFrames,"ImitoLegacyChatPanel")
    local panel=CreateFrame("Frame",nil,self.chatGate)
    self.chatBackground=panel
    local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
    panel:SetWidth(920*sx);panel:SetHeight(465*sy);panel:SetPoint("TOPLEFT",UIParent,"TOPLEFT",105*sx,-265*sy)
    self:Backdrop(panel)
    panel:EnableMouse(true)
    for i=1,(NUM_CHAT_WINDOWS or 7) do
        local chat=getglobal("ChatFrame"..i)
        if chat then
            chat:SetParent(self.chatGate);chat:SetFrameStrata("DIALOG");chat:SetFrameLevel(panel:GetFrameLevel()+2)
            chat:ClearAllPoints();chat:SetPoint("TOPLEFT",panel,"TOPLEFT",18,-34)
            chat:SetWidth(panel:GetWidth()-36);chat:SetHeight(panel:GetHeight()-84);chat:SetFading(false)
            local font,_,flags=chat:GetFont();if font then chat:SetFont(font,14,flags) end
            self.chatFrames[chat]=true
            local tab=getglobal("ChatFrame"..i.."Tab")
            if tab then tab:SetParent(self.chatGate) end
        end
    end
    if ChatMenuButton then ChatMenuButton:SetParent(self.chatGate) end
    if ChatFrameMenuButton then ChatFrameMenuButton:SetParent(self.chatGate) end
    for i,entry in ipairs({{"Write",function() E:OpenChat();ChatFrame_OpenChat("") end},
                          {"Close",function() E:CloseChat() end}}) do
        local b=CreateFrame("Button",nil,panel,"UIPanelButtonTemplate")
        -- Leave the chat exit above native corpse/instance notices.
        b:SetWidth(100);b:SetHeight(28);b:SetPoint("BOTTOMRIGHT",panel,"TOPRIGHT",-9-(2-i)*110,9)
        E:Text(b,entry[1]);b:SetScript("OnClick",entry[2])
        if entry[1]=="Write" then self.compose=b else self.chatClose=b end
    end
    -- Keep the native global edit box under UIParent: its native OnShow sets
    -- focus, and must still work for Enter, reply shortcuts and item links.
    ImitoLegacy:Hook(ChatFrameEditBox,"OnShow",function() E:OpenChat() end)
    ChatFrameEditBox:ClearAllPoints();ChatFrameEditBox:SetPoint("TOPLEFT",panel,"BOTTOMLEFT",6,-8)
    ChatFrameEditBox:SetWidth(508)
    local font,_,flags=ChatFrameEditBox:GetFont();if font then ChatFrameEditBox:SetFont(font,16,flags) end
    local button=ImitoLegacyChatButton
    self.chatBadge=button:CreateFontString(nil,"OVERLAY","NumberFontNormal")
    self.chatBadge:SetPoint("TOPRIGHT",button,"TOPRIGHT",2,2)
    self.chatTint=button:CreateTexture(nil,"OVERLAY")
    self.chatTint:SetTexture(.18,.95,.86);self.chatTint:SetBlendMode("MOD")
    self.chatTint:SetPoint("TOPLEFT",button,"TOPLEFT",button:GetWidth()*.25,-button:GetHeight()*.25)
    self.chatTint:SetPoint("BOTTOMRIGHT",button,"BOTTOMRIGHT",-button:GetWidth()*.25,button:GetHeight()*.25)
    self.chatTint:Hide();self.unread=0
    -- Native chat docking runs on display/form changes and otherwise anchors
    -- the chat back at the bottom of UIParent. Preserve native history/tabs;
    -- restore only our panel geometry, at those events rather than per frame.
    for _,name in ipairs({"FCF_UpdateDockPosition","FCF_UpdateCombatLogPosition","FCF_DockUpdate"}) do
        if type(getglobal(name))=="function" then ImitoLegacy.HookGlobal(name,function() E:LayoutChat() end) end
    end
    if self.PinnedChat then self.PinnedChat:Initialize(panel) end
    self:LayoutChat()
    self:CloseChat()
end
function E:UpdateChatAttention()
    if not self.chatBadge then return end
    local count=self.unread or 0
    if count>0 then
        self.chatBadge:SetText(count>99 and "99+" or tostring(count));self.chatTint:Show()
        -- The 2.4.3 UI has no AnimationGroup. Reuse the existing 5Hz bridge
        -- tick; no extra per-frame update or transient texture allocations.
        self.chatTint:SetAlpha(.6+.2*math.sin(GetTime()*math.pi))
    else self.chatBadge:SetText("");self.chatTint:Hide() end
end
local incoming=CreateFrame("Frame")
for _,name in ipairs({"CHAT_MSG_WHISPER","CHAT_MSG_PARTY","CHAT_MSG_GUILD","CHAT_MSG_OFFICER",
    "CHAT_MSG_RAID","CHAT_MSG_RAID_LEADER","CHAT_MSG_RAID_WARNING","PARTY_INVITE_REQUEST","GUILD_INVITE_REQUEST"}) do incoming:RegisterEvent(name) end
incoming:SetScript("OnEvent",function()
    if not E.ready or E.chatOpen then return end
    if string.find(event,"^CHAT_MSG_") and arg2==UnitName("player") then return end
    E.unread=math.min(999,(E.unread or 0)+1);E:UpdateChatAttention()
end)
