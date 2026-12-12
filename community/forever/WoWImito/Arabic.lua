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
-- Adapted from LibLocaleOverride-RTL, commit 3cef7a28acb60b39edc25b49362804e1fd53e667.
-- Copyright (c) 2026 Ian Plamondon. MIT; see Localization-LICENSE.txt.
-- Only app-owned, translated labels; never game text, chat or secure values.
local E=WoWImito or ImitoLegacy
local lib={}
E.Arabic=lib
local mod=math.fmod or math.mod
-- UTF-8 helpers (byte length from the lead byte; decode to a codepoint). No deps.
local function leadLen(b)
	if b < 128 then return 1 elseif b < 224 then return 2 elseif b < 240 then return 3 else return 4 end
end
local function codepoint(ch)
	local b1 = string.byte(ch,1)
	if b1 < 128 then return b1 end
	if b1 < 224 then return mod(b1,32) * 64 + mod(string.byte(ch,2),64) end
	if b1 < 240 then return mod(b1,16) * 4096 + mod(string.byte(ch,2),64) * 64 + mod(string.byte(ch,3),64) end
	return mod(b1,8) * 262144 + mod(string.byte(ch,2),64) * 4096 + mod(string.byte(ch,3),64) * 64 + mod(string.byte(ch,4),64)
end

-- Right-to-left scripts: Hebrew (U+0590-05FF), Arabic (U+0600-06FF) and its
-- presentation forms (U+FB50-FDFF, U+FE70-FEFF).
local function isRTLcp(cp)
	return (cp >= 1424 and cp <= 1535)
		or (cp >= 1536 and cp <= 1791)
		or (cp >= 64336 and cp <= 65023)
		or (cp >= 65136 and cp <= 65279)
end

local function isRTLchar(ch)
	return string.len(ch) >= 2 and isRTLcp(codepoint(ch))
end

-- Split a UTF-8 string into an array of single characters.
local function toChars(s)
	local t, i, n = {}, 1, string.len(s)
	while i <= n do
		local len = leadLen(string.byte(s,i))
		t[table.getn(t) + 1] = string.sub(s,i, i + len - 1)
		i = i + len
	end
	return t
end

-- True if the text contains any RTL character.
local function hasRTL(s)
	local i, n = 1, string.len(s)
	while i <= n do
		local len = leadLen(string.byte(s,i))
		if len >= 2 and isRTLcp(codepoint(string.sub(s,i, i + len - 1))) then return true end
		i = i + len
	end
	return false
end

-- Reverse chars[a..b] in place.
local function reverseRange(c, a, b)
	while a < b do c[a], c[b] = c[b], c[a]; a = a + 1; b = b - 1 end
end

-- BiDi bracket mirroring: a paired-punctuation glyph in an RTL run must be swapped
-- for its mirror, because reversing only the POSITION leaves "(" looking like a close
-- bracket and ")" like an open one. Without this, an Arabic name like
-- "البرتغالية (البرازيل)" renders with the parentheses visually backwards. We treat
-- these as RTL-context (mirrored, and NOT pulled into an LTR run) -- correct for the
-- dominant case where the parenthetical matches the base direction, which is every
-- localized language name here. A lone Latin parenthetical beside RTL text ALSO comes
-- out right (mirror + reversal cancel; measured in Tests/rtl_spec.lua). What does NOT:
-- brackets INSIDE a Latin phrase ("Foo (Bar)") split that phrase into separately
-- restored pieces -- see the limit stated on lib:Shape. No shipped label has that shape.
local MIRROR = {
	["("] = ")", [")"] = "(", ["["] = "]", ["]"] = "[",
	["{"] = "}", ["}"] = "{", ["<"] = ">", [">"] = "<",
}

-- Logical -> visual for RTL base direction: reverse the whole sequence, then put
-- each maximal run of non-RTL characters (Latin, digits, %d/%s, punctuation) back
-- in reading order so numbers and placeholders aren't mirrored. Paired brackets are
-- mirrored and held in RTL order so they wrap RTL content the right way round.
local function visualOrder(s)
	local c = toChars(s)
	local n = table.getn(c)
	for i = 1, n do local m = MIRROR[c[i]]; if m then c[i] = m end end
	reverseRange(c, 1, n)
	local runStart
	for i = 1, n do
		-- Brackets count as RTL-context here so they aren't re-reversed back into an
		-- adjacent LTR run (which would undo the mirror and re-mirror the position).
		if isRTLchar(c[i]) or MIRROR[c[i]] then
			if runStart then reverseRange(c, runStart, i - 1); runStart = nil end
		elseif not runStart then
			runStart = i
		end
	end
	if runStart then reverseRange(c, runStart, n) end
	return table.concat(c)
end

-- ----------------------------------------------------------------------------
-- Arabic contextual reshaping
--
-- Per-letter form tables generated from the Unicode Arabic Presentation Forms via
-- python-arabic-reshaper (github.com/mpcabd/python-arabic-reshaper, MIT, (c) 2019
-- Abdullah Diab) -- covers Arabic, Persian and Urdu letters. The reshaping/ligature
-- approach was seeded by Arabic_Reshaper_LUA (github.com/DiNaSoR/Arabic_Reshaper_LUA,
-- MIT). Each base letter maps to its four contextual presentation forms (isolated /
-- initial / medial / final, U+FB50-FEFF); a missing initial falls back to isolated,
-- a missing medial to final. WoW does no Arabic shaping, so we substitute the correct
-- form ourselves before the BiDi reverse; the bundled Noto Sans Arabic carries the
-- presentation-form glyphs.
-- ----------------------------------------------------------------------------
local AR_FORMS = {
	["\216\161"] = { iso = "\239\186\128", ini = "\239\186\128", mid = "\239\186\128", fin = "\239\186\128" }, -- HAMZA
	["\216\162"] = { iso = "\239\186\129", ini = "\239\186\129", mid = "\239\186\130", fin = "\239\186\130" }, -- ALEF WITH MADDA ABOVE
	["\216\163"] = { iso = "\239\186\131", ini = "\239\186\131", mid = "\239\186\132", fin = "\239\186\132" }, -- ALEF WITH HAMZA ABOVE
	["\216\164"] = { iso = "\239\186\133", ini = "\239\186\133", mid = "\239\186\134", fin = "\239\186\134" }, -- WAW WITH HAMZA ABOVE
	["\216\165"] = { iso = "\239\186\135", ini = "\239\186\135", mid = "\239\186\136", fin = "\239\186\136" }, -- ALEF WITH HAMZA BELOW
	["\216\166"] = { iso = "\239\186\137", ini = "\239\186\139", mid = "\239\186\140", fin = "\239\186\138" }, -- YEH WITH HAMZA ABOVE
	["\216\167"] = { iso = "\239\186\141", ini = "\239\186\141", mid = "\239\186\142", fin = "\239\186\142" }, -- ALEF
	["\216\168"] = { iso = "\239\186\143", ini = "\239\186\145", mid = "\239\186\146", fin = "\239\186\144" }, -- BEH
	["\216\169"] = { iso = "\239\186\147", ini = "\239\186\147", mid = "\239\186\148", fin = "\239\186\148" }, -- TEH MARBUTA
	["\216\170"] = { iso = "\239\186\149", ini = "\239\186\151", mid = "\239\186\152", fin = "\239\186\150" }, -- TEH
	["\216\171"] = { iso = "\239\186\153", ini = "\239\186\155", mid = "\239\186\156", fin = "\239\186\154" }, -- THEH
	["\216\172"] = { iso = "\239\186\157", ini = "\239\186\159", mid = "\239\186\160", fin = "\239\186\158" }, -- JEEM
	["\216\173"] = { iso = "\239\186\161", ini = "\239\186\163", mid = "\239\186\164", fin = "\239\186\162" }, -- HAH
	["\216\174"] = { iso = "\239\186\165", ini = "\239\186\167", mid = "\239\186\168", fin = "\239\186\166" }, -- KHAH
	["\216\175"] = { iso = "\239\186\169", ini = "\239\186\169", mid = "\239\186\170", fin = "\239\186\170" }, -- DAL
	["\216\176"] = { iso = "\239\186\171", ini = "\239\186\171", mid = "\239\186\172", fin = "\239\186\172" }, -- THAL
	["\216\177"] = { iso = "\239\186\173", ini = "\239\186\173", mid = "\239\186\174", fin = "\239\186\174" }, -- REH
	["\216\178"] = { iso = "\239\186\175", ini = "\239\186\175", mid = "\239\186\176", fin = "\239\186\176" }, -- ZAIN
	["\216\179"] = { iso = "\239\186\177", ini = "\239\186\179", mid = "\239\186\180", fin = "\239\186\178" }, -- SEEN
	["\216\180"] = { iso = "\239\186\181", ini = "\239\186\183", mid = "\239\186\184", fin = "\239\186\182" }, -- SHEEN
	["\216\181"] = { iso = "\239\186\185", ini = "\239\186\187", mid = "\239\186\188", fin = "\239\186\186" }, -- SAD
	["\216\182"] = { iso = "\239\186\189", ini = "\239\186\191", mid = "\239\187\128", fin = "\239\186\190" }, -- DAD
	["\216\183"] = { iso = "\239\187\129", ini = "\239\187\131", mid = "\239\187\132", fin = "\239\187\130" }, -- TAH
	["\216\184"] = { iso = "\239\187\133", ini = "\239\187\135", mid = "\239\187\136", fin = "\239\187\134" }, -- ZAH
	["\216\185"] = { iso = "\239\187\137", ini = "\239\187\139", mid = "\239\187\140", fin = "\239\187\138" }, -- AIN
	["\216\186"] = { iso = "\239\187\141", ini = "\239\187\143", mid = "\239\187\144", fin = "\239\187\142" }, -- GHAIN
	["\217\129"] = { iso = "\239\187\145", ini = "\239\187\147", mid = "\239\187\148", fin = "\239\187\146" }, -- FEH
	["\217\130"] = { iso = "\239\187\149", ini = "\239\187\151", mid = "\239\187\152", fin = "\239\187\150" }, -- QAF
	["\217\131"] = { iso = "\239\187\153", ini = "\239\187\155", mid = "\239\187\156", fin = "\239\187\154" }, -- KAF
	["\217\132"] = { iso = "\239\187\157", ini = "\239\187\159", mid = "\239\187\160", fin = "\239\187\158" }, -- LAM
	["\217\133"] = { iso = "\239\187\161", ini = "\239\187\163", mid = "\239\187\164", fin = "\239\187\162" }, -- MEEM
	["\217\134"] = { iso = "\239\187\165", ini = "\239\187\167", mid = "\239\187\168", fin = "\239\187\166" }, -- NOON
	["\217\135"] = { iso = "\239\187\169", ini = "\239\187\171", mid = "\239\187\172", fin = "\239\187\170" }, -- HEH
	["\217\136"] = { iso = "\239\187\173", ini = "\239\187\173", mid = "\239\187\174", fin = "\239\187\174" }, -- WAW
	["\217\137"] = { iso = "\239\187\175", ini = "\239\175\168", mid = "\239\175\169", fin = "\239\187\176" }, -- ALEF MAKSURA
	["\217\138"] = { iso = "\239\187\177", ini = "\239\187\179", mid = "\239\187\180", fin = "\239\187\178" }, -- YEH
	["\217\177"] = { iso = "\239\173\144", ini = "\239\173\144", mid = "\239\173\145", fin = "\239\173\145" }, -- ALEF WASLA
	["\217\183"] = { iso = "\239\175\157", ini = "\239\175\157", mid = "\239\175\157", fin = "\239\175\157" }, -- U WITH HAMZA ABOVE
	["\217\185"] = { iso = "\239\173\166", ini = "\239\173\168", mid = "\239\173\169", fin = "\239\173\167" }, -- TTEH
	["\217\186"] = { iso = "\239\173\158", ini = "\239\173\160", mid = "\239\173\161", fin = "\239\173\159" }, -- TTEHEH
	["\217\187"] = { iso = "\239\173\146", ini = "\239\173\148", mid = "\239\173\149", fin = "\239\173\147" }, -- BEEH
	["\217\190"] = { iso = "\239\173\150", ini = "\239\173\152", mid = "\239\173\153", fin = "\239\173\151" }, -- PEH
	["\217\191"] = { iso = "\239\173\162", ini = "\239\173\164", mid = "\239\173\165", fin = "\239\173\163" }, -- TEHEH
	["\218\128"] = { iso = "\239\173\154", ini = "\239\173\156", mid = "\239\173\157", fin = "\239\173\155" }, -- BEHEH
	["\218\131"] = { iso = "\239\173\182", ini = "\239\173\184", mid = "\239\173\185", fin = "\239\173\183" }, -- NYEH
	["\218\132"] = { iso = "\239\173\178", ini = "\239\173\180", mid = "\239\173\181", fin = "\239\173\179" }, -- DYEH
	["\218\134"] = { iso = "\239\173\186", ini = "\239\173\188", mid = "\239\173\189", fin = "\239\173\187" }, -- TCHEH
	["\218\135"] = { iso = "\239\173\190", ini = "\239\174\128", mid = "\239\174\129", fin = "\239\173\191" }, -- TCHEHEH
	["\218\136"] = { iso = "\239\174\136", ini = "\239\174\136", mid = "\239\174\137", fin = "\239\174\137" }, -- DDAL
	["\218\140"] = { iso = "\239\174\132", ini = "\239\174\132", mid = "\239\174\133", fin = "\239\174\133" }, -- DAHAL
	["\218\141"] = { iso = "\239\174\130", ini = "\239\174\130", mid = "\239\174\131", fin = "\239\174\131" }, -- DDAHAL
	["\218\142"] = { iso = "\239\174\134", ini = "\239\174\134", mid = "\239\174\135", fin = "\239\174\135" }, -- DUL
	["\218\145"] = { iso = "\239\174\140", ini = "\239\174\140", mid = "\239\174\141", fin = "\239\174\141" }, -- RREH
	["\218\152"] = { iso = "\239\174\138", ini = "\239\174\138", mid = "\239\174\139", fin = "\239\174\139" }, -- JEH
	["\218\164"] = { iso = "\239\173\170", ini = "\239\173\172", mid = "\239\173\173", fin = "\239\173\171" }, -- VEH
	["\218\166"] = { iso = "\239\173\174", ini = "\239\173\176", mid = "\239\173\177", fin = "\239\173\175" }, -- PEHEH
	["\218\169"] = { iso = "\239\174\142", ini = "\239\174\144", mid = "\239\174\145", fin = "\239\174\143" }, -- KEHEH
	["\218\173"] = { iso = "\239\175\147", ini = "\239\175\149", mid = "\239\175\150", fin = "\239\175\148" }, -- NG
	["\218\175"] = { iso = "\239\174\146", ini = "\239\174\148", mid = "\239\174\149", fin = "\239\174\147" }, -- GAF
	["\218\177"] = { iso = "\239\174\154", ini = "\239\174\156", mid = "\239\174\157", fin = "\239\174\155" }, -- NGOEH
	["\218\179"] = { iso = "\239\174\150", ini = "\239\174\152", mid = "\239\174\153", fin = "\239\174\151" }, -- GUEH
	["\218\186"] = { iso = "\239\174\158", ini = "\239\174\158", mid = "\239\174\159", fin = "\239\174\159" }, -- NOON GHUNNA
	["\218\187"] = { iso = "\239\174\160", ini = "\239\174\162", mid = "\239\174\163", fin = "\239\174\161" }, -- RNOON
	["\218\190"] = { iso = "\239\174\170", ini = "\239\174\172", mid = "\239\174\173", fin = "\239\174\171" }, -- HEH DOACHASHMEE
	["\219\128"] = { iso = "\239\174\164", ini = "\239\174\164", mid = "\239\174\165", fin = "\239\174\165" }, -- HEH WITH YEH ABOVE
	["\219\129"] = { iso = "\239\174\166", ini = "\239\174\168", mid = "\239\174\169", fin = "\239\174\167" }, -- HEH GOAL
	["\219\133"] = { iso = "\239\175\160", ini = "\239\175\160", mid = "\239\175\161", fin = "\239\175\161" }, -- KIRGHIZ OE
	["\219\134"] = { iso = "\239\175\153", ini = "\239\175\153", mid = "\239\175\154", fin = "\239\175\154" }, -- OE
	["\219\135"] = { iso = "\239\175\151", ini = "\239\175\151", mid = "\239\175\152", fin = "\239\175\152" }, -- U
	["\219\136"] = { iso = "\239\175\155", ini = "\239\175\155", mid = "\239\175\156", fin = "\239\175\156" }, -- YU
	["\219\137"] = { iso = "\239\175\162", ini = "\239\175\162", mid = "\239\175\163", fin = "\239\175\163" }, -- KIRGHIZ YU
	["\219\139"] = { iso = "\239\175\158", ini = "\239\175\158", mid = "\239\175\159", fin = "\239\175\159" }, -- VE
	["\219\140"] = { iso = "\239\175\188", ini = "\239\175\190", mid = "\239\175\191", fin = "\239\175\189" }, -- FARSI YEH
	["\219\144"] = { iso = "\239\175\164", ini = "\239\175\166", mid = "\239\175\167", fin = "\239\175\165" }, -- E
	["\219\146"] = { iso = "\239\174\174", ini = "\239\174\174", mid = "\239\174\175", fin = "\239\174\175" }, -- YEH BARREE
	["\219\147"] = { iso = "\239\174\176", ini = "\239\174\176", mid = "\239\174\177", fin = "\239\174\177" }, -- YEH BARREE WITH HAMZA ABOVE
}

-- LAM + ALEF-variant fold into one ligature. a = isolated/initial glyph (LAM not
-- joined on its right), b = final/medial glyph (LAM joined to a preceding letter).
-- Like ALEF, the ligature never joins forward.
local LAM = "\217\132"
local LAM_ALEF = {
	["\216\167"] = { a = "\239\187\187", b = "\239\187\188" }, -- + ALEF
	["\216\162"] = { a = "\239\187\181", b = "\239\187\182" }, -- + ALEF MADDA
	["\216\163"] = { a = "\239\187\183", b = "\239\187\184" }, -- + ALEF HAMZA ABOVE
	["\216\165"] = { a = "\239\187\185", b = "\239\187\186" }, -- + ALEF HAMZA BELOW
}

-- Letters whose Unicode joining type is D but for which Unicode encodes NO initial
-- and no medial presentation form, so the shape of AR_FORMS cannot reveal it.
-- Source: ArabicShaping.txt (`06BA; DOTLESS NOON; D; NOON`). Checked against that
-- file for all 76 rows: this is the complete set, not a sample.
local FORCE_DUAL = {
	["\218\186"] = true,  -- U+06BA NOON GHUNNA -- only U+FB9E iso and U+FB9F fin exist
}

-- Does a letter join to the FOLLOWING letter? Having distinct initial and medial
-- forms is a PROXY for that, not the property itself: it answers "did Unicode
-- encode four distinct legacy compatibility glyphs", which is an encoding fact,
-- while joining is a linguistic one. They agree for 75 of the 76 rows -- right-
-- joining letters (ALEF, DAL, REH, WAW...), HAMZA and TEH MARBUTA all fall out
-- correctly -- and FORCE_DUAL carries the one row where they do not. Getting it
-- wrong corrupts the letter AFTER this one, which is why it is worth the table.
local function dualJoining(rule, ch)
	if rule == nil then return false end
	if ch ~= nil and FORCE_DUAL[ch] then return true end
	return rule.ini ~= rule.iso and rule.mid ~= rule.fin
end

-- Substitute each Arabic base letter with its contextual presentation form and
-- fold LAM+ALEF ligatures. Output is STILL logical order; visualOrder() reverses
-- it. Non-Arabic characters (e.g. Hebrew) pass through untouched.
local function reshapeArabic(s)
	local c = toChars(s)
	local n = table.getn(c)
	-- Pass 1: fold ligatures and classify each unit.
	local units, i = {}, 1
	while i <= n do
		local nextCh = c[i + 1]
		local lig = c[i] == LAM and nextCh and LAM_ALEF[nextCh]
		if lig then
			local prevCh = c[i - 1]
			local joinBack = dualJoining(AR_FORMS[prevCh], prevCh)
			units[table.getn(units) + 1] = { ch = joinBack and lig.b or lig.a, isArabic = true, joinsFwd = false }
			i = i + 2
		else
			local rule = AR_FORMS[c[i]]
			units[table.getn(units) + 1] = { ch = c[i], rule = rule, isArabic = rule ~= nil, joinsFwd = dualJoining(rule, c[i]) }
			i = i + 1
		end
	end
	-- Pass 2: pick the contextual form for each plain letter unit.
	local out = {}
	for k = 1, table.getn(units) do
		local u = units[k]
		if not u.rule then
			out[k] = u.ch
		else
			local prev, nxt = units[k - 1], units[k + 1]
			local joinPrev = prev ~= nil and prev.joinsFwd
			local joinNext = u.joinsFwd and nxt ~= nil and nxt.isArabic
			if joinPrev and joinNext then out[k] = u.rule.mid
			elseif joinPrev then out[k] = u.rule.fin
			elseif joinNext then out[k] = u.rule.ini
			else out[k] = u.rule.iso end
		end
	end
	return table.concat(out)
end

--- Convert logical-order text to the visual order WoW's LTR renderer needs. Arabic
--- is reshaped to contextual presentation forms first, then RTL text (Hebrew/Arabic)
--- is BiDi-reordered; text with no RTL characters is returned unchanged, so wrapping a
--- string that MIGHT be RTL costs nothing -- including format() results, which is where
--- it MUST be applied (after %d/%s are filled, never on the raw template).
---
--- KNOWN LIMIT, not a guarantee of safety for any string: this is the UI-label subset
--- of BiDi, not the embedding-level algorithm (see the header). Paired brackets are
--- ALWAYS treated as RTL-context (see MIRROR and visualOrder), so they split any Latin
--- run they sit inside: "Foo (Bar) <hebrew>" comes back with "(Bar)" and "Foo" swapped,
--- where real BiDi keeps a Latin phrase whole. A lone parenthetical -- "<hebrew> (Beta)"
--- -- is fine (measured in Tests/rtl_spec.lua, both cases). Every label this library
--- ships avoids the failing shape; a consumer wrapping arbitrary strings is not bound
--- by that and should know.
function lib:Shape(text)
	-- A SECRET string (WoW Forever / retail 12.x) cannot be compared or scanned from tainted code;
	-- hand it back unshaped. issecretvalue is absent on Classic, where this is a no-op.
	if issecretvalue and issecretvalue(text) then return text end
	if not text or text == "" or not hasRTL(text) then return text end
	return visualOrder(reshapeArabic(text))
end

