-- Insert a native item hyperlink into the player's draft. Never send a message.
-- Uses only APIs/syntax available in the original Vanilla, TBC and Wrath clients.
local E = WoWImito or ImitoLegacy
function E:InsertChatLink(link)
    if not link then return end
    if self.UI and self.UI.ToggleChat then
        if not self.UI.chatOpen then self.UI:ToggleChat() end
    elseif self.OpenChat then self:OpenChat() end
    local chat = FCFDock_GetSelectedWindow and FCFDock_GetSelectedWindow(GENERAL_CHAT_DOCK)
        or DEFAULT_CHAT_FRAME or ChatFrame1
    local edit = ChatEdit_GetActiveWindow and ChatEdit_GetActiveWindow()
        or (chat and chat.editBox) or ChatFrameEditBox
    if not edit then self:Message("Open chat and try inserting the link again."); return end
    if ChatEdit_ActivateChat then
        ChatEdit_ActivateChat(edit)
        edit:Insert(" "..link)
    elseif edit:IsShown() then
        -- Original clients defer ChatFrame_OpenChat's text until OnUpdate.
        -- Preserve that pending draft instead of having it erase the new link.
        if edit.setText then edit.text = (edit.text or "").." "..link
        else edit:Insert(" "..link) end
        edit:SetFocus()
    else
        ChatFrame_OpenChat((edit:GetText() or "").." "..link, chat)
        edit:SetFocus()
    end
    if self.UI and self.UI.Publish then self.UI:Publish() end
    return true
end
function E:LinkItemInChat(link)
    if not self:InsertChatLink(link) then return end
    if self.TouchTutorial then self.TouchTutorial:Notify("linkItem") end
end
