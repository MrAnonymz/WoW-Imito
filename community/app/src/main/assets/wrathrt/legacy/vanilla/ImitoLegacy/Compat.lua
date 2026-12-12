-- Original 1.12.1 APIs. Local adapters only: never replace a missing Blizzard
-- API globally or pretend Wrath secure templates exist in this client.
local E=ImitoLegacy
function E:Busy() return UnitAffectingCombat("player") end
function E:Hook(frame,script,callback)
    local original=frame:GetScript(script)
    frame:SetScript(script,function()
        if original then original() end
        callback()
    end)
end
function E.HookGlobal(name,callback)
    local original=getglobal(name)
    if type(original)~="function" then return end
    setglobal(name,function(...)
        local result={original(unpack(arg))}
        callback(unpack(arg))
        return unpack(result)
    end)
end
function E.Match(text,pattern)
    local first,last,a,b,c=string.find(text,pattern)
    if not first then return end
    if a~=nil then return a,b,c end
    return string.sub(text,first,last)
end
function E.Modified() return IsShiftKeyDown() or IsControlKeyDown() or IsAltKeyDown() end
function E.Cursor()
    if CursorHasItem() then return "item",E.cursor and E.cursor.id end
    if CursorHasSpell() or (E.cursor and E.cursor.kind=="macro") then
        local c=E.cursor;if c then return c.kind,c.id end
        return "spell"
    end
    E.cursor=nil
end
E.HookGlobal("ClearCursor",function() E.cursor=nil end)
function E.ItemID(link) return tonumber(link and E.Match(link,"item:(%d+)")) end
function E.ItemInfo(id)
    if not id then return end
    local name,link,quality,level,kind,subkind,stack,equip,texture=GetItemInfo(id)
    return name,link,quality,level,nil,kind,subkind,stack,equip,texture
end
function E:RebuildBags()
    self.bagsDirty=false
    self.bagItems={}
    for bag=0,4 do
        for slot=1,GetContainerNumSlots(bag) do
            local link=GetContainerItemLink(bag,slot);local id=E.ItemID(link)
            if id then
                local texture,count,locked=GetContainerItemInfo(bag,slot)
                local item=self.bagItems[id] or {count=0,texture=texture}
                item.count=item.count+(count or 0)
                if not locked and not item.bag then item.bag,item.slot=bag,slot end
                self.bagItems[id]=item
            end
        end
    end
end
function E:EnsureBags()
    if self.bagsDirty or not self.bagItems then self:RebuildBags() end
end
function E.ItemCount(id)
    E:EnsureBags()
    local item=E.bagItems[id];return item and item.count or 0
end
function E.ItemCooldown(id)
    E:EnsureBags()
    local item=E.bagItems[id]
    if item and item.bag then return GetContainerItemCooldown(item.bag,item.slot) end
    return 0,0,0
end
function E:FindSpell(name,rank)
    for tab=1,GetNumSpellTabs() do
        local _,_,offset,count=GetSpellTabInfo(tab)
        for slot=offset+1,offset+count do
            local n,r=GetSpellName(slot,BOOKTYPE_SPELL)
            if n==name and (rank==nil or rank==r) then return slot end
        end
    end
end
local bagEvents=CreateFrame("Frame")
bagEvents:RegisterEvent("BAG_UPDATE");bagEvents:RegisterEvent("PLAYER_ENTERING_WORLD")
bagEvents:RegisterEvent("ITEM_LOCK_CHANGED")
-- A loot/sort operation emits several events in one frame. Rebuild once when
-- the next reader needs it; bag changes do not invalidate learned spell slots.
bagEvents:SetScript("OnEvent",function() E.bagsDirty=true end)
