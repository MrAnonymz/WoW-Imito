-- Copyright 2026 WoW Imito author (MrAnonymz). Original Touch UI code: personal use with WoW Imito.
-- Redistribution and reuse require prior written permission, subject to applicable law and existing licenses.
-- Isolated legacy adapter. No Wrath templates or global API replacements.
ImitoLegacy = { world = false, buttons = {}, dirty = true }
local E = ImitoLegacy
E.WIDTH, E.HEIGHT = 1672, 941
E.ART = "Interface\\AddOns\\ImitoLegacy\\Art\\"
local floor, mod = math.floor, math.fmod or math.mod
function E:Busy() return InCombatLockdown and InCombatLockdown() end
function E:RegisterBinaryState(header,condition)
    -- The 2.4.3 driver writes state-state, while SecureStateHeader uses state.
    -- Translate through the native secure transition map, also during combat.
    header:SetAttribute("statemap-state-0","0")
    header:SetAttribute("statemap-state-1","1")
    RegisterStateDriver(header,"state",condition)
end
function E:Hook(frame,script,callback)
    if frame:GetScript(script) then frame:HookScript(script,callback)
    else frame:SetScript(script,callback) end
end
function E:Message(text)
    if self.Locale then self.Locale:Message(text) else UIErrorsFrame:AddMessage(text,1,.82,.35) end
end
function E:IsSecondSpellRowEnabled()
    return not self.db or self.db.secondSpellRow ~= false
end

function E:LayoutFriendsButton(button, count)
    local width,height=button:GetWidth(),button:GetHeight()
    -- Keep native social artwork whole; micro-menu crop coordinates cut its top.
    for _,getter in ipairs({"GetNormalTexture","GetPushedTexture","GetHighlightTexture"}) do
        local texture=button[getter] and button[getter](button)
        if texture then
            texture:ClearAllPoints();texture:SetPoint("CENTER",button,"CENTER",0,height*.1)
            texture:SetWidth(width*.75);texture:SetHeight(height*.65)
            texture:SetTexCoord(0,1,0,1)
        end
    end
    if count then
        local path,_,flags=count:GetFont()
        count:SetFont(path or "Fonts\\FRIZQT__.TTF",height*.19,flags)
        count:ClearAllPoints();count:SetPoint("BOTTOM",button,"BOTTOM",0,height*.04)
        count:SetWidth(width*.9);count:SetHeight(height*.21);count:SetJustifyH("CENTER")
    end
end
function E:GetTouchScale()
    return math.max(.5,math.min(1.25,tonumber(self.db and self.db.touchScale) or 1))
end
function E:Position(frame,x,y,w,h)
    local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
    local unit=math.min(sx,sy)*self:GetTouchScale()
    local edge=x>self.WIDTH/2 and self.WIDTH or 0
    frame:ClearAllPoints()
    frame:SetPoint("CENTER",UIParent,"TOPLEFT",edge*sx+(x-edge)*unit,-self.HEIGHT*sy-(y-self.HEIGHT)*unit)
    frame:SetWidth(w*unit);frame:SetHeight(h*unit)
    if self.LayoutEditor then self.LayoutEditor:Control(frame,x,y) end
end
-- Match Wrath's nine-region icon: merge the middle under the existing frame.
-- Keep Lua 5.0-compatible geometry for the generated Vanilla package.
local circleBands={}
for index=1,9 do
    local t,z,chord
    if index==5 then t,z,chord=4/16-1/128,12/16+1/128,1
    else
        local i=index<5 and index or index+7
        t=math.max(0,(i-1)/16-1/128);z=math.min(1,i/16+1/128)
        local v=math.min(math.abs(t*2-1),math.abs(z*2-1))
        chord=math.sqrt(math.max(0,1-v*v))
    end
    circleBands[index]={t,z,chord}
end
function E:Circle(name,template,art)
    local b=CreateFrame("Button",name,UIParent,template)
    b:SetFrameStrata("LOW");b:SetFrameLevel(15)
    b.rows={}
    for i=1,9 do b.rows[i]=b:CreateTexture(nil,"BACKGROUND") end
    b.ring=b:CreateTexture(nil,"OVERLAY");b.ring:SetTexture(self.ART..(art or "FlatFrame.tga"));b.ring:SetAllPoints(b)
    b.count=b:CreateFontString(nil,"OVERLAY","NumberFontNormal");b.count:SetPoint("BOTTOMRIGHT",b,"BOTTOMRIGHT",-6,6)
    b.timer=b:CreateFontString(nil,"OVERLAY","GameFontNormalLarge");b.timer:SetPoint("CENTER",b,"CENTER")
    function b:LayoutIcon()
        local size,inset=self.iconScale or .87,self.iconInset or .08
        local span=1-2*inset
        local w,h=self:GetWidth()*size,self:GetHeight()*size
        for i,band in ipairs(circleBands) do
            local t,z,chord=band[1],band[2],band[3]
            local row=self.rows[i];row:ClearAllPoints()
            row:SetPoint("TOPLEFT",self,"CENTER",-w*chord/2,h/2-t*h)
            row:SetWidth(math.max(.1,w*chord));row:SetHeight(math.max(.1,(z-t)*h))
            row:SetTexCoord(inset+span*(1-chord)/2,inset+span*(1+chord)/2,inset+span*t,inset+span*z)
        end
    end
    function b:SetIcon(texture)
        if self.iconInitialized and self.lastTexture==texture then return end
        self.iconInitialized=true;self.lastTexture=texture
        local path,empty=texture or "Interface\\Buttons\\WHITE8X8",not texture
        -- A failed classic SetTexture keeps its previous image. Cache the
        -- requested path but display a safe fallback, never edit the macro.
        if texture and not self.rows[1]:SetTexture(path) then
            path="Interface\\Icons\\INV_Misc_QuestionMark"
            if not self.rows[1]:SetTexture(path) then
                path,empty="Interface\\Buttons\\WHITE8X8",true
                self.rows[1]:SetTexture(path)
            end
        elseif not texture then self.rows[1]:SetTexture(path) end
        for index,row in ipairs(self.rows) do
            if index>1 then row:SetTexture(path) end
            if not empty then row:SetVertexColor(1,1,1) else row:SetVertexColor(.035,.04,.045) end
        end
    end
    return b
end
function E:Layout()
    if self:Busy() then self.layoutPending=true;return end
    self.layoutPending=false
    for i,b in ipairs(self.spells or {}) do
        local x,y,r=1370,770,73
        if i>1 then
            local radius=i>6 and 330 or 200
            local a=math.rad(i>6 and (164+(i-7)*23) or (164+(i-2)*35))
            x=1370+radius*math.cos(a);y=770+radius*math.sin(a);r=54
        end
        self:Position(b,x,y,r*2,r*2);b:LayoutIcon()
        if i>6 then if self:IsSecondSpellRowEnabled() then b:Show() else b:Hide() end end
    end
    local positions={{1614,730,50},{1614,840,50},{1512,891,48}}
    for i,b in ipairs(self.items or {}) do local p=positions[i];self:Position(b,p[1],p[2],p[3]*2,p[3]*2);b:LayoutIcon() end
    if self.bankButton then
        self:Position(self.bankButton,1370.000304655,905.0,160,72)
        for i,label in ipairs(self.bankLabels) do
            label:ClearAllPoints();label:SetPoint("CENTER",self.bankButton,"CENTER",(i-2)*self.bankButton:GetWidth()/3,0)
        end
    end
    if self.target then self:Position(self.target,1614,510,100,100) end
    if self.jump then self:Position(self.jump,1614,620,100,100) end
    for _,b in ipairs(self.utilities or {}) do
        local size=b.designSize or 72
        self:Position(b,b.designX or 56,b.designY,size,size)
        if b.iconAspect then
            local texture=b:GetNormalTexture();texture:ClearAllPoints();texture:SetPoint("CENTER",b,"CENTER",b:GetWidth()*(b.iconOffsetX or 0),0)
            texture:SetWidth(b:GetWidth()*b.iconAspect);texture:SetHeight(b:GetHeight()*(b.iconHeightRatio or 1))
        end
    end
    if self.chatTint then
        local b=ImitoLegacyChatButton
        self.chatTint:ClearAllPoints();self.chatTint:SetPoint("CENTER",b,"CENTER")
        self.chatTint:SetWidth(b:GetWidth()*.5);self.chatTint:SetHeight(b:GetHeight()*.5)
    end
    if self.LayoutMenu then self:LayoutMenu() end
    if self.LayoutChat then self:LayoutChat() end
    if self.PinnedChat then self.PinnedChat:Layout() end
    if self.LayoutNativeHUD then self:LayoutNativeHUD() end
    if self.Experience then self.Experience:Layout() end
    if self.ClassBars then self.ClassBars:Layout() end
    if self.Tracker then self.Tracker:Update() end
    if self.LayoutEditor then self.LayoutEditor:AfterLayout() end
    if self.strip then
        self.strip:SetScale(UIParent:GetEffectiveScale())
        local sx,sy=UIParent:GetWidth()/self.WIDTH,UIParent:GetHeight()/self.HEIGHT
        self.strip:ClearAllPoints();self.strip:SetPoint("TOPLEFT",UIParent,"TOPLEFT",0,-933*sy)
        self.strip:SetWidth(ImitoTouchContract.BATCH_STRIP_CELLS*8*sx);self.strip:SetHeight(8*sy)
        for i,t in ipairs(self.strip.cells) do
            t:ClearAllPoints();t:SetPoint("TOPLEFT",self.strip,"TOPLEFT",(i-1)*8*sx,0)
            t:SetWidth(8*sx);t:SetHeight(8*sy)
        end
    end
end
local function xor3(a,b)
    local result,power=0,1
    for i=1,3 do
        if mod(a,2)~=mod(b,2) then result=result+power end
        a,b,power=floor(a/2),floor(b/2),power*2
    end
    return result
end
function E:Packet(reuse)
    local P=ImitoTouchContract
    local flags=self.world and P.WORLD or 0
    local mapOpen=WorldMapFrame:IsVisible()
    local menuOpen=self.menu and self.menu:IsVisible()
    local editing=self.LayoutEditor and self.LayoutEditor.editing
    -- Live menu/map/focus callbacks can precede the inventory scan. Never send
    -- the mutually exclusive inventory marker alongside their current flags.
    local interfaceOpen=self.interfaceOpen or self.edit or editing or mapOpen or menuOpen or self.chatOpen or self.focus
    local inventory=self.inventoryOnly and self.world and interfaceOpen and
        not (self.edit or editing or mapOpen or menuOpen or self.chatOpen or self.focus)
    local capture=self.Controller and self.Controller.cpActive and self.Controller.BindingCapture and
        self.Controller:BindingCapture() and self.world and not (menuOpen or self.chatOpen or self.focus or mapOpen)
    if capture or interfaceOpen then flags=flags+P.UI end
    if menuOpen then flags=flags+P.MENU end
    if self.chatOpen then flags=flags+P.CHAT end
    if self.Tracker and self.Tracker.viewport and self.Tracker.viewport:IsVisible() then flags=flags+P.TRACKER end
    if self.focus then flags=flags+P.TEXT_FOCUS end
    if self:Busy() then flags=flags+P.COMBAT end
    if self:GetBank()==2 then flags=flags+P.BANK_B end
    if mapOpen and self.world then flags=flags+P.MAP end
    local controller=self.Controller and self.Controller.cpActive
    local c={P.MAGIC_FIRST,P.MAGIC_SECOND,capture and P.MODE_LEGACY_BINDING or controller and P.MODE_LEGACY_CONTROLLER or inventory and P.MODE_INVENTORY or P.MODE_TOUCH,mod(flags,8),mod(floor(flags/8),8),mod(floor(flags/64),8),mod(self.heartbeat,8),floor(self.heartbeat/8)}
    local check=P.BASE_CHECKSUM;for i=3,8 do check=xor3(check,c[i]) end;c[9]=check
    if reuse then for i=10,23 do c[i]=reuse[i] end;return self.LayoutEditor and self.LayoutEditor:AppendBatch(c,reuse) or c end
    local rect=self:EditorRect()
    c[10]=rect and ((self.edit.IsMultiLine and self.edit:IsMultiLine()) and P.EXT_MULTILINE or P.EXT_EDITOR) or P.EXT_LAYOUT
    local values=rect or {floor(self:GetTouchScale()*100+.5),self:GetBank(),
        (P.HEADER_WALK+P.HEADER_XP)+(self.LayoutEditor and self.LayoutEditor:HasSheath() and P.HEADER_SHEATH or 0)+(self.LayoutEditor and self.LayoutEditor:HasMap() and P.HEADER_MAP or 0)+(self.TouchTutorial and self.TouchTutorial.visible and P.HEADER_TUTORIAL or 0)+(self.db.fourWayMovement and P.HEADER_FOUR_WAY or 0)+(self:IsSecondSpellRowEnabled() and P.HEADER_EXPANDED or 0)+(self.LayoutEditor and self.LayoutEditor.editing and P.PREVIEW_LAYOUT or 0),self.LayoutEditor and self.LayoutEditor:Revision() or 0}
    local normalized=rect~=nil
    -- Keep every second packet for live layout/bank state. Text focus always
    -- takes precedence; diagnostics reuse the existing strip/readback only.
    local needsHeader=self.LayoutEditor and self.LayoutEditor:NeedsHeader()
    local priority=not rect and self.LayoutEditor and self.LayoutEditor:BridgePriority()
    local kind,diagnostic
    if not rect and self.Diagnostics then kind,diagnostic=self.Diagnostics:Packet(self.heartbeat) end
    if self.LayoutEditor then self.LayoutEditor:RememberDiagnostic(kind,diagnostic) end
    if priority==-3 then kind,diagnostic=self.LayoutEditor:TakeDiagnostic() end
    if not rect and not needsHeader and (priority==-3 or (priority==nil and mod(self.heartbeat,2)==1)) then
        if kind then c[10]=kind;values=diagnostic
        else
            local battery=self.Titan and self.Titan:BatteryRect()
            c[10]=battery and P.EXT_BATTERY or P.EXT_TUTORIAL
            values=battery or {0,0,0,0};normalized=battery~=nil
        end
    end
    if not rect and not needsHeader and (priority==-1 or (priority==nil and mod(self.heartbeat,4)==3)) and self.TouchTutorial and self.TouchTutorial:Rect() then
        c[10],values,normalized=P.EXT_TUTORIAL,self.TouchTutorial:Rect(),true
    elseif not rect and not needsHeader and self.LayoutEditor and ((priority and priority~=0 and priority~=-3) or (priority==nil and mod(self.heartbeat,2)==1 and mod(self.heartbeat,10)~=3)) then
        local layout=self.LayoutEditor:Packet(priority and priority>0 and priority or nil)
        if layout then c[10],values,normalized=P.EXT_CONTROL,layout,false end
    end
    if c[10]==P.EXT_LAYOUT and self.LayoutEditor then self.LayoutEditor:HeaderPublished(values[4]) end
    for i=1,4 do
        local value=math.max(0,math.min(P.VALUE_MAX,normalized and floor(values[i]*P.RECT_DENOMINATOR+.5) or values[i]))
        for digit=1,3 do table.insert(c,mod(value,8));value=floor(value/8) end
    end
    check=P.EXTENSION_CHECKSUM;for i=10,22 do check=xor3(check,c[i]) end;c[23]=check
    return self.LayoutEditor and self.LayoutEditor:AppendBatch(c,reuse) or c
end
function E:Publish()
    if not self.strip then return end
    if not self.world then self.bridgePacketCache=nil;self.strip:Hide();return end
    self.strip:Show()
    -- Only the final texture state reaches Android. Keep an extension packet
    -- visible for one 5 Hz sampling interval; duplicate UI/tutorial callbacks
    -- still refresh safety flags without consuming unseen layout coordinates.
    local now=GetTime()
    local reuse=self.bridgePacketCache and now>=self.bridgePacketAt and now-self.bridgePacketAt<.199
    if not reuse then self.heartbeat=mod((self.heartbeat or 0)+1,64) end
    local packet=self:Packet(reuse and self.bridgePacketCache)
    if not reuse then self.bridgePacketCache=packet;self.bridgePacketAt=now end
    for i,value in ipairs(packet) do
        local t=self.strip.cells[i]
        if t.value~=value then
            t.value=value
            t:SetVertexColor(mod(value,2),mod(floor(value/2),2),mod(floor(value/4),2),1)
        end
    end
end
function E:Initialize()
    if self.ready or self:Busy() then return end
    local fresh=type(ImitoLegacyDB)~="table"
    ImitoLegacyDB=fresh and {secondSpellRow=true} or ImitoLegacyDB
    self.db=ImitoLegacyDB;self.db.items=self.db.items or {{},{},{}}
    if self.Diagnostics then self.Diagnostics:Initialize() end
    for i=1,3 do if type(self.db.items[i])~="table" then self.db.items[i]={} end end
    self:CreateActions();self:CreateUI()
    self.strip=CreateFrame("Frame","ImitoLegacyStateStrip",UIParent)
    -- The full native map hides UIParent. Keep Android's state/IME bridge
    -- alive there, as in Wrath, so map gestures cannot become camera gestures.
    self.strip:SetParent(nil);self.strip:SetScale(UIParent:GetEffectiveScale())
    self.strip:SetFrameStrata("TOOLTIP");self.strip:SetFrameLevel(1000);self.strip:EnableMouse(false);self.strip.cells={}
    for i=1,ImitoTouchContract.BATCH_STRIP_CELLS do
        local t=self.strip:CreateTexture(nil,"OVERLAY")
        t:SetTexture(1,1,1,1)
        t:SetBlendMode("DISABLE")
        self.strip.cells[i]=t
    end
    self.ready=true
    if self.Titan then self.Titan:Initialize() end
    self:Layout();self:Refresh();self:Publish()
    if self.Map then self.Map:Initialize() end
    if self.Tracker then self.Tracker:Initialize() end
    if self.RefreshCursorMode then self:RefreshCursorMode() end
    if self.InitializeMobile then self:InitializeMobile() end
end
local events=CreateFrame("Frame")
for _,name in ipairs({"PLAYER_LOGIN","PLAYER_ENTERING_WORLD","PLAYER_LEAVING_WORLD","PLAYER_REGEN_ENABLED","ACTIONBAR_SLOT_CHANGED","ACTIONBAR_PAGE_CHANGED","UPDATE_BONUS_ACTIONBAR","SPELLS_CHANGED","UI_SCALE_CHANGED","DISPLAY_SIZE_CHANGED","UPDATE_BINDINGS","ADDON_LOADED","CVAR_UPDATE"}) do events:RegisterEvent(name) end
events:SetScript("OnEvent",function()
    if E.RefreshCursorMode and (event=="DISPLAY_SIZE_CHANGED" or
            event=="CVAR_UPDATE" and type(arg1)=="string" and string.lower(arg1)=="gxcursor") then E:RefreshCursorMode() end
    if event=="ADDON_LOADED" and E.Diagnostics then E.Diagnostics:Loaded(arg1) end
    if event=="ADDON_LOADED" and E.ready then E.layoutPending=true end
    if event=="PLAYER_LOGIN" then E:Initialize()
    elseif event=="PLAYER_ENTERING_WORLD" then E.world=true;E:Initialize()
        if E.PinnedChat then E.PinnedChat:OnFirstWorldEntry() end
    elseif event=="PLAYER_LEAVING_WORLD" then E.world=false;E:Publish()
    elseif event=="PLAYER_REGEN_ENABLED" then E:Initialize();if E.layoutPending then E:Layout() end
    elseif event=="UI_SCALE_CHANGED" or event=="DISPLAY_SIZE_CHANGED" then E.layoutPending=true
    elseif event=="UPDATE_BINDINGS" and E.ready and not E:Busy() then E:Bindings() end
    E.dirty=true
end)
local elapsed=0
events:SetScript("OnUpdate",function()
    if not E.ready then return end
    if E.UpdateCursor then E:UpdateCursor() end
    if E.Diagnostics then E.Diagnostics:Update(arg1 or 0) end
    if E.layoutPending and not E:Busy() then E:Layout() end
    elapsed=elapsed+(arg1 or 0);if elapsed<.2 then return end;elapsed=mod(elapsed,.2)
    E:UpdateStatus();E:Refresh();E:Publish()
    if E.UpdateChatAttention then E:UpdateChatAttention() end
end)
