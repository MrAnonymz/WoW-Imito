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
-- Native Wrath UI adaptations. No protected actions are performed by timers.
local E = WoWImito
local M = {}
E.Mobile = M

local function visible(frame) return frame and frame:IsVisible() end

function M:Initialize()
    if self.initialized then return end
    self.initialized = true
    self:RefreshCursorMode()
    if E.NPC then E.NPC:ApplyNameDefaults() end
    if MBB_Options and not E.db.mobileButtonBagDefaults then
        MBB_Options.CollapseTimeout = 8
        MBB_Options.MaxButtonsPerLine = 6
        E.db.mobileButtonBagDefaults = true
    end
    if MADB and not E.db.mobileMoveAnythingDefaults then
        if MADB.closeGUIOnEscape == nil then MADB.closeGUIOnEscape = true end
        E.db.mobileMoveAnythingDefaults = true
    end
    if not E.db.mobileTutorialDefaults then
        SetCVar("showTutorials", "0")
        if TutorialFrame_ClearQueue then TutorialFrame_ClearQueue() end
        if TutorialFrame then TutorialFrame:Hide() end
        E.db.mobileTutorialDefaults = true
    end
    -- Modified 3.3.5 clients have a separate tutorial system. Its keyboard/mouse
    -- prompts cover the mobile action bar and ignore the stock showTutorials.
    -- Apply the client's own NoTutorials value once; later player edits persist.
    if not E.db.mobileCustomTutorialDefaults and Enum and Enum.TutorialExperience
            and Enum.TutorialExperience.NoTutorials and C_CVar and C_CVar.Set then
        local level = Enum.TutorialExperience.NoTutorials
        C_CVar.Set("tutorialLevel", level)
        if EventRegistry and EventRegistry.TriggerEvent then
            EventRegistry:TriggerEvent("TutorialSystem.ExperienceChanged", level)
        end
        E.db.mobileCustomTutorialDefaults = true
    end
    -- Tutorials have working Blizzard Close/Next handlers. Treat them as UI,
    -- so the Android spell/camera layer cannot consume their taps.
    if TutorialFrame then
        E.Actions:RegisterBlockingFrame(TutorialFrame)
        TutorialFrame:HookScript("OnShow", function() E.UI:Publish() end)
        TutorialFrame:HookScript("OnHide", function() E.UI:Publish() end)
    end
    self.dismount = E:CreateCircle(UIParent, "ImitoDismountButton", 34, "SecureActionButtonTemplate")
    self.dismount:SetAttribute("type", "macro")
    self.dismount:SetAttribute("macrotext", "/dismount")
    self.dismount:RegisterForClicks("LeftButtonUp")
    self.dismount:SetIcon("Interface\\Icons\\Ability_Mount_RidingHorse")
    E:Text(self.dismount.label,"Dismount")
    self.dismount.label:ClearAllPoints()
    self.dismount.label:SetPoint("TOP", self.dismount, "BOTTOM", 0, -2)
    self.dismount.label:SetFont(STANDARD_TEXT_FONT, 10, "OUTLINE")
    E:Center(self.dismount, 56, 354, 34)
    RegisterStateDriver(self.dismount, "visibility", "[mounted] show; hide")

    -- Each button belongs to its native full-screen frame. In-game movies hide
    -- UIParent, therefore neither button is parented to the mobile HUD.
    for _, frame in ipairs({CinematicFrame, MovieFrame}) do
        local movie = frame == MovieFrame
        local button = CreateFrame("Button", nil, frame, "UIPanelButtonTemplate")
        button:SetFrameStrata("FULLSCREEN_DIALOG")
        button:SetFrameLevel(frame:GetFrameLevel() + 10)
        button:SetSize(150, 40)
        button:SetPoint("BOTTOMRIGHT", frame, "BOTTOMRIGHT", -24, 28)
        E:Text(button,"Skip cinematic")
        button:SetScript("OnClick", function()
            if movie then frame:Hide() else StopCinematic() end
        end)
        frame:HookScript("OnShow", function()
            E.UI:Publish()
            E:UpdateBridge()
        end)
        frame:HookScript("OnHide", function() E.UI:Publish(); E:UpdateBridge() end)
        E.Actions:RegisterBlockingFrame(frame)
    end
end

function M:RefreshCursorMode()
    -- With a working hardware cursor Android already owns visibility. Replacing
    -- its texture every frame also generates native cursor/window work in Wine.
    -- Keep the software fallback when either the driver or the CVar rejects it.
    local hardware = GetVideoCaps and select(7, GetVideoCaps())
    self.hardwareCursor = (hardware == 1 or hardware == true) and GetCVar("gxCursor") == "1"
end

function M:UpdateCursor()
    if self.hardwareCursor then return end
    -- Wrath can reject gxCursor=1 and draw its pointer into the game image.
    -- A transparent native cursor works with either graphics backend, without
    -- moving the pointer (which would disturb camera drags and UI hit testing).
    -- Keep the real cursor for a carried item/spell or ground-targeted ability.
    if E.state.world and not GetCursorInfo() and not SpellIsTargeting() then
        SetCursor("Interface\\AddOns\\WoWImito\\Textures\\TransparentCursor")
    end
end

function M:EditorRect()
    local edit = GetCurrentKeyBoardFocus and GetCurrentKeyBoardFocus()
    if not edit or not edit:IsVisible() or not edit.GetLeft or not edit:GetLeft() then return nil end
    local ratio = edit:GetEffectiveScale() / UIParent:GetEffectiveScale()
    local sw, sh = UIParent:GetWidth(), UIParent:GetHeight()
    local x, y = edit:GetLeft() * ratio, sh - edit:GetTop() * ratio
    local width, height = edit:GetWidth() * ratio, edit:GetHeight() * ratio
    local multiline = edit.IsMultiLine and edit:IsMultiLine()
    -- Native cursor geometry follows scrolling/line breaks without reading or
    -- copying any text (including credentials, mail or macro contents).
    if multiline and not edit.imitoCursorHook and edit:HasScript("OnCursorChanged") then
        edit.imitoCursorHook = true
        edit:HookScript("OnCursorChanged", function(box, cx, cy, cw, ch)
            box.imitoCaret = {cx, cy, cw, ch}
        end)
    end
    if multiline then
        local caret = edit.imitoCaret
        local fullWidth = width
        width = math.min(width, sw * .43)
        if caret then
            x = x + math.max(0, caret[1] * ratio - width * .75)
            y = y - caret[2] * ratio
            height = math.max(18 * ratio, caret[4] * ratio)
        else
            -- A native dialog can focus another editor programmatically (for
            -- example Name -> macro body). Its last click may be on a button
            -- below the editor. Only follow taps actually inside this field;
            -- otherwise show its first line until native caret geometry arrives.
            local cx, cy = GetCursorPosition()
            local scale = UIParent:GetEffectiveScale()
            cx, cy = cx / scale, sh - cy / scale
            if cx >= x and cx <= x + fullWidth and cy >= y and cy <= y + height then
                y = math.max(y, cy - 12 * ratio)
            end
            height = 24 * ratio
        end
    end
    x = math.max(0, math.min(sw - 1, x)); y = math.max(0, math.min(sh - 1, y))
    return {x / sw, y / sh, math.min(width, sw - x) / sw, math.min(height, sh - y) / sh}, multiline
end

local addonGroups = {
    {"WoW Imito Touch UI", "ImitoTouchUI"},
    {"ConsolePort (controller UI)", "ConsolePort"},
    {"Titan Panel", "Titan"},
    {"AtlasLoot Enhanced", "AtlasLoot"}, {"GearScoreLite", "GearScoreLite"},
    {"SexyMap", "SexyMap"}, {"X-Perl UnitFrames", "XPerl"}, {"Immersion", "Immersion"},
    {"Deadly Boss Mods", "DBM-"}, {"NotPlater", "NotPlater-3.3.5"},
    {"LoseControl", "LoseControl"},
    {"OmniCC", "OmniCC"}, {"MinimapButtonBag", "MBB"}, {"MoveAnything", "MoveAnything"},
}
local nativeTouchChoice = 'WoW UI + touch movement'
local presentationGroups = {ImitoTouchUI=true,ConsolePort=true,ImitoNativeTouch=true}
if not WoWImitoForever then table.insert(addonGroups,3,{nativeTouchChoice,'ImitoNativeTouch'}) end

function M:ShowProfessions()
    if InCombatLockdown() then E:Message("Professions are available out of combat."); return end
    if not self.professions then
        local frame=CreateFrame("Frame","ImitoProfessions",UIParent)
        self.professions=frame; frame.rows={}
        frame:SetWidth(330); frame:SetPoint("CENTER"); frame:SetFrameStrata("DIALOG"); frame:EnableMouse(true)
        frame:SetBackdrop({bgFile="Interface\\DialogFrame\\UI-DialogBox-Background",
            edgeFile="Interface\\DialogFrame\\UI-DialogBox-Border",tile=true,tileSize=32,edgeSize=32,
            insets={left=8,right=8,top=8,bottom=8}})
        local title=frame:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
        title:SetPoint("TOP",0,-18);E:Text(title,"Professions")
        local close=CreateFrame("Button",nil,frame,"UIPanelButtonTemplate")
        close:SetSize(120,32); close:SetPoint("BOTTOM",0,16);E:Text(close,"Close")
        close:SetScript("OnClick",function()frame:Hide();E.UI:Publish()end)
        table.insert(UISpecialFrames,"ImitoProfessions");E.Actions:RegisterBlockingFrame(frame)
    end
    local known={}
    for tab=1,GetNumSpellTabs() do
        local _,_,offset,count=GetSpellTabInfo(tab)
        for slot=offset+1,offset+count do
            local name=GetSpellName(slot,BOOKTYPE_SPELL); if name then known[name]=true end
        end
    end
    local frame, count=self.professions,0
    local function row(label, spell)
        count=count+1
        local b=frame.rows[count]
        if not b then
            b=CreateFrame("Button",nil,frame,"UIPanelButtonTemplate,SecureActionButtonTemplate")
            b:RegisterForClicks("LeftButtonUp");frame.rows[count]=b
        end
        b:SetSize(286,36);b:SetPoint("TOPLEFT",22,-48-(count-1)*42);E:Text(b,label)
        b:SetAttribute("type",spell and "spell" or nil);b:SetAttribute("spell",spell)
        b:SetScript("PostClick",function()
            if not spell then ToggleCharacter("SkillFrame") end
            if not InCombatLockdown() then frame:Hide() end
            E.UI:Publish()
        end)
        b:Show()
    end
    for _,id in ipairs({2259,2018,7411,4036,45357,25229,2108,3908,2656,2550,3273}) do
        local name=GetSpellInfo(id);if name and known[name] then row(name,name) end
    end
    row("All profession skills",nil)
    for i=count+1,#frame.rows do frame.rows[i]:Hide() end
    frame:SetHeight(112+count*42);if E.NPC then E.NPC:Track(frame) end;frame:Show();E.UI:Publish()
end

function M:UpdateAddonSelectionStatus()
    local frame=self.addons
    if not frame or not frame.status then return end
    local active=E.Controller and E.Controller.cpActive and 'ConsolePort' or
        E.touchUI and 'Touch UI' or E.Presentation:UsesNativeTouch() and nativeTouchChoice or 'WoW UI'
    local selected='WoW UI'
    for _,check in ipairs(frame.checks) do
        if check:GetChecked() then
            if check.group=='ConsolePort' then selected='ConsolePort'
            elseif check.group=='ImitoTouchUI' then selected='Touch UI'
            elseif check.group=='ImitoNativeTouch' then selected=nativeTouchChoice end
        end
    end
    E:FormatText(frame.status,'Active: |cffffffff%s|r\nAfter reload: |cffffd100%s|r',E.Locale:Translate(active),E.Locale:Translate(selected))
end

function M:ShowAddons()
    if InCombatLockdown() then E:Message("AddOn changes are available out of combat."); return end
    if not self.addons then
        local frame = CreateFrame("Frame", "ImitoAddonOptions", UIParent)
        self.addons = frame
        frame:SetSize(370, 168 + #addonGroups * 36); frame:SetPoint("CENTER"); frame:SetFrameStrata("DIALOG"); frame:EnableMouse(true)
        frame:SetBackdrop({bgFile="Interface\\DialogFrame\\UI-DialogBox-Background",
            edgeFile="Interface\\DialogFrame\\UI-DialogBox-Border", tile=true, tileSize=32, edgeSize=32,
            insets={left=8,right=8,top=8,bottom=8}})
        local title = frame:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
        title:SetPoint("TOP",0,-18); E:Text(title,"AddOns")
        frame.status=frame:CreateFontString(nil,"OVERLAY","GameFontHighlight")
        frame.status:SetPoint("TOP",0,-40);frame.status:SetWidth(330)
        frame.checks = {}
        for i, group in ipairs(addonGroups) do
            local check = CreateFrame("CheckButton", nil, frame, "UICheckButtonTemplate")
            check:SetSize(32,32); check:SetPoint("TOPLEFT",22,-85-(i-1)*36)
            local label=check:CreateFontString(nil,"OVERLAY","GameFontNormal")
            label:SetPoint("LEFT",check,"RIGHT",8,0); E:Text(label,group[1]); check.group=group[2]
            frame.checks[i]=check
            check:SetScript("OnClick",function(self)
                if self:GetChecked() and presentationGroups[self.group] then
                    for _, peer in ipairs(frame.checks) do
                        if peer~=self and presentationGroups[peer.group] then peer:SetChecked(false) end
                    end
                end
                M:UpdateAddonSelectionStatus()
            end)
        end
        local apply = CreateFrame("Button",nil,frame,"UIPanelButtonTemplate")
        apply:SetSize(185,32); apply:SetPoint("BOTTOMLEFT",20,20); E:Text(apply,"Apply & reload UI")
        apply:SetScript("OnClick",function()
            if InCombatLockdown() then return end
            for _, check in ipairs(frame.checks) do
                if check.group=='ImitoNativeTouch' then
                    E.db.nativeHudTouch=not not check:GetChecked()
                elseif presentationGroups[check.group] then
                    E.Presentation:Select(check.group,check:GetChecked())
                else
                    for index=1,GetNumAddOns() do
                        local name=GetAddOnInfo(index)
                        if name and string.sub(name,1,#check.group)==check.group then
                            if check:GetChecked() then EnableAddOn(name) else DisableAddOn(name) end
                        end
                    end
                end
            end
            ReloadUI()
        end)
        local close=CreateFrame("Button",nil,frame,"UIPanelButtonTemplate")
        close:SetSize(100,32); close:SetPoint("BOTTOMRIGHT",-20,20); E:Text(close,"Close")
        close:SetScript("OnClick",function() frame:Hide(); E.UI:Publish() end)
        table.insert(UISpecialFrames,"ImitoAddonOptions")
        E.Actions:RegisterBlockingFrame(frame)
    end
    for _, check in ipairs(self.addons.checks) do
        if check.group=='ImitoNativeTouch' then
            check:SetChecked(E.Presentation:UsesNativeTouch())
        else
            local name = check.group == "DBM-" and "DBM-Core" or check.group
            local _, _, _, enabled = GetAddOnInfo(name)
            check:SetChecked(enabled == true or enabled == 1)
        end
    end
    self:UpdateAddonSelectionStatus()
    if E.NPC then E.NPC:Track(self.addons) end
    self.addons:Show(); E.UI:Publish()
end

function M:Layout()
    if E.NPC then E.NPC:Layout() end
    if self.dismount and not InCombatLockdown() then E:Center(self.dismount, 56, 354, 34) end
end

function M:Cinematic() return visible(CinematicFrame) or visible(MovieFrame) end
