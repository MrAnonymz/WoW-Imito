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
-- Bounded counters on the existing update loop; no disk writes or stack scans
-- per frame. Only relative addon filenames/line numbers leave the error handler.
local E = WoWImito
local D = { seconds=0, frames=0, worst=0, stalls=0, errors=0 }
E.Diagnostics = D
local names = {"WoWImito","ImitoTouchUI","ConsolePort","ConsolePortBar","NotPlater-3.3.5",
    "OmniCC","Bagnon","Titan","Immersion","LoseControl","XPerl","SexyMap","DBM-Core","MBB","MoveAnything"}
local function bound(n) return math.max(0, math.min(511, math.floor(n or 0))) end
function D:Initialize()
    if self.started then return end
    self.started = true
    ImitoDiagnostics = {"format|1"}
    self.loaded={};self.loadedCount=0
    for i=1,math.min(GetNumAddOns(),512) do self:Loaded(GetAddOnInfo(i)) end
    local previous = geterrorhandler()
    seterrorhandler(function(message)
        D.errors = math.min(511, D.errors+1)
        if type(message)=="string" then
            local source,line
            if WoWImitoForever then
                -- A named Lua chunk quotes the source before the line number.
                local path,number = message:match('^%[string "(Interface[\\/]AddOns[\\/][%w_./\\+-]+%.lua)"%]:(%d+):')
                if not path then path,number = message:match("^(Interface[\\/]AddOns[\\/][%w_./\\+-]+):(%d+):") end
                if path and #path <= 170 and #number <= 6 and not path:find("..",1,true) then
                    source,line = path,number
                end
            else
                source,line = message:match("(Interface[\\/]AddOns[\\/][%w_./\\+-]+):(%d+)")
            end
            local category = message:find("nil value",1,true) and 1 or message:find("arithmetic",1,true) and 2
                or message:find("stack overflow",1,true) and 3 or message:find("Usage:",1,true) and 4
                or message:find("protected",1,true) and 5 or 6
            if message == "Invalid frame handle" or message:match(": Invalid frame handle$") then category = 5 end
            local id = 0
            if source then
                source = source:gsub("\\", "/")
                local addon = source:match("^Interface/AddOns/([^/]+)/")
                for n,name in ipairs(names) do if addon==name then id=n;break end end
                -- No error message arguments, player names, chat or macros.
                local record = "error|"..source.."|"..line.."|"..category
                if #record<220 and record~=D.lastError and D.errors<=16 then
                    ImitoDiagnostics[#ImitoDiagnostics+1]=record
                    D.lastError=record
                end
            end
            local number = math.min(262143, tonumber(line) or 0)
            D.errorPacket={id, number%512, math.floor(number/512), category}
        end
        if previous then return previous(message) end
    end)
end
function D:Loaded(name)
    if not self.started or self.loadedCount>=128 or type(name)~="string" or self.loaded[name] then return end
    if name:match("^[%w_.+-]+$") and #name<=80 and IsAddOnLoaded(name) then
        self.loaded[name]=true;self.loadedCount=self.loadedCount+1
        ImitoDiagnostics[#ImitoDiagnostics+1]="loaded|"..name
    end
end
function D:Update(elapsed)
    if not E.state.world then return end
    self.frames=self.frames+1; self.seconds=self.seconds+elapsed
    self.worst=math.max(self.worst,elapsed)
    if elapsed>.05 then self.stalls=self.stalls+1 end
    if self.seconds>=2 then
        local _,_,latency=GetNetStats()
        self.packet={bound(self.frames/self.seconds*2),bound(self.worst*1000),bound(self.stalls),bound((latency or 0)/10)}
        self.frames,self.seconds,self.worst,self.stalls=0,0,0,0
    end
end
function D:Packet(heartbeat)
    if heartbeat%10<4 and self.packet then return 5,self.packet end
    if heartbeat%10<6 and self.errorPacket then return 6,self.errorPacket end
end
