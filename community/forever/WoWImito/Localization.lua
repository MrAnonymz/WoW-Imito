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
-- Presentation only. No global font/string hooks, game locale or protected API changes.
local E=WoWImito or ImitoLegacy
local L={}
E.Locale=L
local code=(E.Display and E.Display.language) or "en"
local catalog=E.LanguageCatalog or {}
local iterate=string.gmatch or string.gfind
local fonts={ar="Arabic",["zh-CN"]="Chinese",ja="Japanese"}
local font="Interface\\AddOns\\ImitoFonts\\"..(fonts[code] or "Latin")..".ttf"
local function secret(value) return issecretvalue and issecretvalue(value) end
local templates={}
-- Only complete, reviewed UI sentences are templates. Player input and game
-- data do not pass through this API. Escape every other Lua pattern character.
for key,value in pairs(catalog) do
    if string.find(key,"%%s") and not string.find(key,"%%[0-9]") then
        local escaped=string.gsub(key,"([%(%)%.%%%+%-%*%?%[%]%^%$])","%%%1")
        escaped=string.gsub(escaped,"%%%%s","(.-)")
        table.insert(templates,{pattern="^"..escaped.."$",value=value})
    end
end

function L:Translate(text)
    if code=="en" or secret(text) or type(text)~="string" then return text,false end
    local translated=catalog[text]
    if translated then return translated,true end
    -- Color decoration may surround an otherwise complete owned label.
    local plain=string.gsub(string.gsub(text,"|c%x%x%x%x%x%x%x%x",""),"|r","")
    if plain~=text and catalog[plain] then return catalog[plain],true end
    for _,entry in ipairs(templates) do
        local _,_,a,b,c=string.find(plain,entry.pattern)
        if a then
            return string.format(entry.value,catalog[a] or a,catalog[b] or b,catalog[c] or c),true
        end
    end
    -- Keep paragraph boundaries. Each paragraph/line is translated as a
    -- complete sentence, never by replacing words inside player content.
    if string.find(plain,"\n",1,true) then
        local changed=false
        local result=string.gsub(plain,"[^\n]+",function(line)
            local value,found=L:Translate(line)
            if found then changed=true end
            return value
        end)
        if changed then return result,true end
    end
    return text,false
end
function L:Label(text)
    local result,translated=self:Translate(text)
    if translated and code=="ar" then
        result=string.gsub(string.gsub(result,"|c%x%x%x%x%x%x%x%x",""),"|r","")
        return E.Arabic:Shape(result)
    end
    return result
end
function L:Font(region)
    if code=="en" or not region then return end
    local label=region.GetFontString and region:GetFontString() or region
    if not label or not label.GetFont or not label.SetFont then return end
    local current,size,flags=label:GetFont()
    if size and current~=font then label:SetFont(font,size,flags) end
end

-- The old engine does not wrap right-to-left paragraphs. Wrap logical words
-- first, then shape each line, keeping paragraph order and numeric runs intact.
function L:ArabicLines(region,text)
    local label=region.GetFontString and region:GetFontString() or region
    local width=label.GetWidth and label:GetWidth() or 0
    if region.GetFontString and region.GetWidth then width=region:GetWidth()-16 end
    if width<=0 then return E.Arabic:Shape(text) end
    if not self.measure then
        self.measure=UIParent:CreateFontString(nil,"BACKGROUND")
        self.measure:Hide()
    end
    local path,size,flags=label:GetFont()
    local original=text
    local cache=region.imitoArabicLayout
    if cache and cache.text==text and cache.width==width and cache.path==path and cache.size==size and cache.flags==flags then return cache.result end
    self.measure:SetFont(path,size,flags)
    local lines={}
    -- Decorative color escapes cannot be reversed as visible characters.
    text=string.gsub(string.gsub(text,"|c%x%x%x%x%x%x%x%x",""),"|r","")
    for paragraph in iterate(text.."\n","(.-)\n") do
        local line=""
        for word in iterate(paragraph,"%S+") do
            local candidate=line=="" and word or line.." "..word
            self.measure:SetText(E.Arabic:Shape(candidate))
            if line~="" and self.measure:GetStringWidth()>width then
                table.insert(lines,E.Arabic:Shape(line));line=word
            else line=candidate end
        end
        table.insert(lines,E.Arabic:Shape(line))
    end
    local result=table.concat(lines,"\n")
    region.imitoArabicLayout={text=original,width=width,path=path,size=size,flags=flags,result=result}
    return result
end
function L:Set(region,text)
    -- Never translate drafts, character names or passwords in an edit box.
    if region.GetObjectType and region:GetObjectType()=="EditBox" then region:SetText(text);return end
    region.imitoEnglishLabel=text
    local translated,found=self:Translate(text)
    self:Font(region)
    if not found then region:SetText(text);return end
    if code=="ar" then translated=self:ArabicLines(region,translated) end
    region:SetText(translated)
end
function E:FormatText(region,key,a,b,c)
    local translated=L:Translate(key)
    local result=string.format(translated,a,b,c)
    region.imitoEnglishLabel=string.format(key,a,b,c)
    L:Font(region)
    if code=="ar" then result=L:ArabicLines(region,result) end
    region:SetText(result)
end
function L:Message(text)
    if code=="en" then
        if UIErrorsFrame then UIErrorsFrame:AddMessage(text,1,.82,.35,1) end
        return
    end
    if not self.notice then
        local frame=CreateFrame("Frame",nil,UIParent)
        frame:SetWidth(math.min(700,UIParent:GetWidth()-40));frame:SetHeight(110)
        frame:SetPoint("TOP",UIParent,"TOP",0,-70);frame:SetFrameStrata("DIALOG")
        frame.label=frame:CreateFontString(nil,"OVERLAY","GameFontNormalLarge")
        frame.label:SetAllPoints(frame);frame.label:SetJustifyH("CENTER")
        frame.label:SetJustifyV("TOP");frame.label:SetTextColor(1,.82,.35)
        frame:SetScript("OnUpdate",function()
            if GetTime()>(L.noticeUntil or 0) then frame:Hide() end
        end)
        self.notice=frame
    end
    self:Set(self.notice.label,text);self.noticeUntil=GetTime()+5;self.notice:Show()
end
function E:Text(region,text)
    L:Set(region,text)
end
-- Apply after the final button size. Native templates can retain zero/tight
-- glyph bounds when translated before layout, especially on modern clients.
-- Keep the template's single label and its normal/hover/disabled appearance.
function E:FitButtonLabel(button)
    local label=button and button.GetFontString and button:GetFontString()
    if not label then return end
    label:SetWidth(math.max(1,button:GetWidth()-12))
    label:SetHeight(math.max(1,button:GetHeight()-4))
end
function E:Label(text)
    return L:Label(text)
end
