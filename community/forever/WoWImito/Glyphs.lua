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
-- Wrath's Shift+Right-click removal, exposed as an explicit touch choice.
-- Never call RemoveGlyphFromSocket: the unchanged native confirmation owns it.
local E=WoWImito
if type(GetGlyphSocketInfo)~="function" or type(GetActiveTalentGroup)~="function" then return end
local G={};E.Glyphs=G
local function visible(frame) return frame and frame:IsVisible() end
local function occupied(id)
    if type(id)~="number" or id<1 or id>6 or id~=math.floor(id) then return end
    local group=PlayerTalentFrame and PlayerTalentFrame.talentGroup
    if group~=GetActiveTalentGroup() then return end
    local enabled,kind,spell=GetGlyphSocketInfo(id,group)
    if enabled and type(spell)=="number" and spell>0 then return group,spell end
end
local function idle()
    return not InCombatLockdown() and not GetCursorInfo() and
        not (SpellIsTargeting and SpellIsTargeting())
end
function G:Reset()
    self.armed=nil
    if self.button then E:Text(self.button,"Remove glyph...") end
end
function G:CheckPending()
    local p=self.pending
    if not p then return false end
    if not visible(p.dialog) or p.dialog.which~="IMITO_CONFIRM_REMOVE_GLYPH" or p.dialog.data~=p.id then
        self.pending=nil;return false
    end
    local group,spell=occupied(p.id)
    if group~=p.group or spell~=p.spell or InCombatLockdown() or not visible(GlyphFrame) then
        self.pending=nil;StaticPopup_Hide("IMITO_CONFIRM_REMOVE_GLYPH");return false
    end
    return true
end
function G:Confirmation()
    local which="IMITO_CONFIRM_REMOVE_GLYPH"
    if StaticPopupDialogs[which] then return which end
    local native=StaticPopupDialogs.CONFIRM_REMOVE_GLYPH
    local copy={};for key,value in pairs(native) do copy[key]=value end
    copy.OnAccept=function(frame)
        if G:CheckPending() and G.pending.dialog==frame then
            G.pending=nil;return native.OnAccept(frame)
        end
    end
    StaticPopupDialogs[which]=copy
    return which
end
function G:Request(id)
    if not self.armed or not E.touchUI or not visible(GlyphFrame) then return end
    if not idle() then self:Reset();return end
    local group,spell=occupied(id)
    local name=spell and GetSpellInfo(spell)
    if not name then
        E:Message("Choose an occupied glyph in your active talent group.");return
    end
    self:Reset()
    -- Native text and Yes/No behavior in an owned copy. Revalidate the original
    -- glyph on Yes too, in case its update event has not yet been delivered.
    local dialog=StaticPopup_Show(self:Confirmation(),name)
    if dialog then
        dialog.data=id
        self.pending={dialog=dialog,id=id,group=group,spell=spell}
    end
end
function G:Install()
    if self.button or not E.touchUI or InCombatLockdown() or not GlyphFrame or
        not StaticPopupDialogs or not StaticPopupDialogs.CONFIRM_REMOVE_GLYPH or
        type(StaticPopupDialogs.CONFIRM_REMOVE_GLYPH.OnAccept)~="function" then return end
    local b=CreateFrame("Button","WoWImitoRemoveGlyph",GlyphFrame,"UIPanelButtonTemplate")
    self.button=b;b:SetWidth(180);b:SetHeight(32)
    -- Native glyph hit regions end at y=108; this fits its lower content strip.
    b:SetPoint("BOTTOM",GlyphFrame,"BOTTOM",-14,74)
    b:SetFrameLevel(GlyphFrame:GetFrameLevel()+10);self:Reset()
    b:SetScript("OnClick",function()
        if G.armed then G:Reset();return end
        if not idle() then
            E:Message("Finish the current action before removing a glyph.");return
        end
        local found=false
        for id=1,6 do if occupied(id) then found=true;break end end
        if not found then E:Message("Choose an occupied glyph in your active talent group.");return end
        G.armed=true;E:Text(b,"Cancel");E:Message("Tap the glyph you want to remove.")
    end)
    GlyphFrame:HookScript("OnHide",function() G:Reset();G:CheckPending() end)
    GlyphFrame:HookScript("OnShow",function()
        b:SetFrameLevel(GlyphFrame:GetFrameLevel()+10);G:Reset()
    end)
    for id=1,6 do
        local glyph=_G["GlyphFrameGlyph"..id]
        if glyph then
            glyph:HookScript("OnMouseDown",function(frame,mouse)
                -- Observe before the native click can consume a glyph cursor.
                frame.imitoRemovePress=mouse=="LeftButton" and G.armed and idle()
            end)
            glyph:HookScript("OnClick",function(frame,mouse)
                local requested=frame.imitoRemovePress;frame.imitoRemovePress=nil
                if requested and mouse=="LeftButton" then G:Request(frame:GetID()) end
            end)
        end
    end
end
local events=CreateFrame("Frame")
for _,name in ipairs({"ADDON_LOADED","PLAYER_LOGIN","PLAYER_REGEN_ENABLED",
    "PLAYER_REGEN_DISABLED","GLYPH_ADDED","GLYPH_REMOVED","GLYPH_UPDATED",
    "ACTIVE_TALENT_GROUP_CHANGED","PLAYER_TALENT_UPDATE","CURSOR_UPDATE"}) do events:RegisterEvent(name) end
events:SetScript("OnEvent",function(_,name)
    G:CheckPending()
    if name=="PLAYER_REGEN_DISABLED" or name=="ACTIVE_TALENT_GROUP_CHANGED" then G:Reset() end
    if name=="CURSOR_UPDATE" and not idle() then G:Reset() end
    if name=="ADDON_LOADED" or name=="PLAYER_LOGIN" or name=="PLAYER_REGEN_ENABLED" then G:Install() end
end)
