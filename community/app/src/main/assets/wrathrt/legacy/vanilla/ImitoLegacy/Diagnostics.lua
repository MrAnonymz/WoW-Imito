-- Bounded counters on the existing update loop; no disk writes or stack scans
-- per frame. Only relative addon filenames/line numbers leave the error handler.
local E = ImitoLegacy
local mod = math.fmod or math.mod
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
            local source,line = ImitoLegacy.Match(message,"(Interface[\\/]AddOns[\\/][%w_!./\\+-]+):(%d+)")
            local category = string.find(message,"nil value",1,true) and 1 or string.find(message,"arithmetic",1,true) and 2
                or string.find(message,"stack overflow",1,true) and 3 or string.find(message,"Usage:",1,true) and 4
                or string.find(message,"protected",1,true) and 5 or 6
            local id = 0
            if source then
                source = string.gsub(source,"\\", "/")
                local addon = ImitoLegacy.Match(source,"^Interface/AddOns/([^/]+)/")
                for n,name in ipairs(names) do if addon==name or (n==1 and addon=="ImitoLegacy") or (n==5 and addon=="NotPlater-2.4.3") or (n==6 and addon=="!OmniCC") then id=n;break end end
                -- No error message arguments, player names, chat or macros.
                local record = "error|"..source.."|"..line.."|"..category
                if string.len(record)<220 and record~=D.lastError and D.errors<=16 then
                    ImitoDiagnostics[table.getn(ImitoDiagnostics)+1]=record
                    D.lastError=record
                end
            end
            local number = math.min(262143, tonumber(line) or 0)
            D.errorPacket={id, mod(number,512), math.floor(number/512), category}
        end
        if previous then return previous(message) end
    end)
end
function D:Loaded(name)
    if not self.started or self.loadedCount>=128 or type(name)~="string" or self.loaded[name] then return end
    if ImitoLegacy.Match(name,"^[%w_!.+-]+$") and string.len(name)<=80 and IsAddOnLoaded(name) then
        self.loaded[name]=true;self.loadedCount=self.loadedCount+1
        ImitoDiagnostics[table.getn(ImitoDiagnostics)+1]="loaded|"..name
    end
end
function D:Update(elapsed)
    if not E.world then return end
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
    if mod(heartbeat,10)<4 and self.packet then return 5,self.packet end
    if mod(heartbeat,10)<6 and self.errorPacket then return 6,self.errorPacket end
end
