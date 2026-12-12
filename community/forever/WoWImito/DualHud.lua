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
-- Optional dual-display atlas; loading this file never changes the game layout.
-- Explicit opt-in only: fixed main world at guest left (origin 0), HUD at right.
-- Uses rendered game widgets and read-only event-driven summaries, never actions.
local E=WoWImito or ImitoLegacy
local D={active=false,ready=false,docked=false};E.DualHud=D
local marker={5,6,3,1,4,7,2,0,6,1,5,2,7,3,0,4}
local mod=math.fmod or math.mod
local function busy()
    return InCombatLockdown and InCombatLockdown() or
        UnitAffectingCombat and UnitAffectingCombat("player")
end
local function secret(value) return issecretvalue and issecretvalue(value) end
local function text(value,maximum)
    if secret(value) or type(value)~="string" or string.len(value)>(maximum or 2048) then return nil end
    return value
end
local function number(value)
    return not secret(value) and type(value)=="number" and value==value and value>0 and value<100000
end
local function world() return E.state and E.state.world or E.world end
local function available(frame)
    return frame and not (frame.IsForbidden and frame:IsForbidden()) and
        frame.GetNumPoints and frame.GetPoint and frame.ClearAllPoints and frame.SetPoint and
        frame.GetWidth and frame.GetHeight and frame.SetWidth and frame.SetHeight and
        frame.GetScale and frame.GetEffectiveScale and frame.SetScale and frame.GetParent and frame.SetParent and
        frame.GetLeft and frame.GetBottom
end
local function snapshot(frame)
    local state={frame=frame,parent=frame:GetParent(),width=frame:GetWidth(),height=frame:GetHeight(),
        scale=frame:GetScale(),points={},clamped=frame.IsClampedToScreen and frame:IsClampedToScreen(),
        strata=frame.GetFrameStrata and frame:GetFrameStrata(),level=frame.GetFrameLevel and frame:GetFrameLevel()}
    local count=frame:GetNumPoints()
    if not number(state.width) or not number(state.height) or not number(state.scale) or count<1 or count>8 then return nil end
    for i=1,count do
        local point,relative,relativePoint,x,y=frame:GetPoint(i)
        -- Original clients expose their anonymous screen region through
        -- GetPoint, but that opaque object is not a valid SetPoint argument.
        -- nil is the native screen anchor for these two parentless roots (and
        -- is already used successfully when preparing the viewport). Keep all
        -- named/real frame references and every point/offset unchanged.
        if (frame==UIParent or frame==WorldFrame) and relative~=nil and type(relative)~="string" then
            local ok,name=pcall(function() return relative.GetName and relative:GetName() end)
            if ok and (name==nil or name=="") then relative=nil end
        end
        state.points[i]={point,relative,relativePoint,x,y}
    end
    return state
end
local function restore(state)
    if not state then return end
    local f=state.frame
    state.restoreStep="parent"
    if f:GetParent()~=state.parent then f:SetParent(state.parent) end
    state.restoreStep="scale"
    if f:GetScale()~=state.scale then f:SetScale(state.scale) end
    state.restoreStep="size"
    f:ClearAllPoints()
    f:SetWidth(state.width);f:SetHeight(state.height)
    state.restoreStep="anchors"
    for _,p in ipairs(state.points) do f:SetPoint(p[1],p[2],p[3],p[4],p[5]) end
    state.restoreStep="clamping"
    if state.clamped~=nil and f.SetClampedToScreen and f:IsClampedToScreen()~=state.clamped then f:SetClampedToScreen(state.clamped) end
    state.restoreStep="strata"
    if state.strata and f:GetFrameStrata()~=state.strata then f:SetFrameStrata(state.strata) end
    state.restoreStep="level"
    if state.level and f:GetFrameLevel()~=state.level then f:SetFrameLevel(state.level) end
    state.restoreStep=nil
end
local function resizedRoot(state)
    local adjusted={}
    for key,value in pairs(state) do adjusted[key]=value end
    -- An external scale change belongs to the player. Retain it while restoring
    -- the root's native screen-relative anchors, not the old atlas dimensions.
    adjusted.scale=state.frame:GetScale()
    local left,right,top,bottom
    for _,p in ipairs(state.points) do
        left=left or string.find(p[1],"LEFT",1,true)
        right=right or string.find(p[1],"RIGHT",1,true)
        top=top or string.find(p[1],"TOP",1,true)
        bottom=bottom or string.find(p[1],"BOTTOM",1,true)
    end
    if not (left and right and top and bottom) then
        -- A single saved anchor + explicit old width would remain cropped on
        -- a new framebuffer. Native root corner anchors follow the new screen.
        adjusted.points={{"BOTTOMLEFT",nil,"BOTTOMLEFT",0,0},{"TOPRIGHT",nil,"TOPRIGHT",0,0}}
    end
    return adjusted
end
local function restoreAll(saved,followScreen)
    -- One rejected frame must not prevent restoring the other two.
    local map=pcall(restore,saved.map)
    local worldState=followScreen and resizedRoot(saved.world) or saved.world
    local uiState=followScreen and resizedRoot(saved.ui) or saved.ui
    local worldFrame=pcall(restore,worldState)
    local ui=pcall(restore,uiState)
    D.restoreStages={map=not map and saved.map.restoreStep or nil,
        world=not worldFrame and worldState.restoreStep or nil,ui=not ui and uiState.restoreStep or nil}
    return map and worldFrame and ui
end
local function color(texture,r,g,b,a)
    if texture.SetColorTexture then texture:SetColorTexture(r,g,b,a)
    else texture:SetTexture(r,g,b,a) end
end
local function label(parent,value,size)
    local f=parent:CreateFontString(nil,"OVERLAY")
    f:SetFont(STANDARD_TEXT_FONT or "Fonts\\FRIZQT__.TTF",size,"OUTLINE")
    f:SetJustifyH("LEFT")
    if E.Text then E:Text(f,value) else f:SetText(value) end
    return f
end
local function surface(frame,r,g,b,bordered)
    -- Static native art only: the restrained grain stays below the text and
    -- cannot intercept minimap clicks or add work to the capture/update loop.
    local bg=frame:CreateTexture(nil,"BACKGROUND");bg:SetAllPoints(frame);color(bg,r,g,b,1)
    local grain=frame:CreateTexture(nil,"BORDER");grain:SetAllPoints(frame)
    grain:SetTexture("Interface\\DialogFrame\\UI-DialogBox-Background")
    grain:SetVertexColor(.85,.78,.64,.10)
    frame.hudBackground=bg;frame.hudGrain=grain
    if bordered then
        frame.hudBorders={}
        for i,edge in ipairs({{"TOPLEFT","TOPRIGHT"},{"BOTTOMLEFT","BOTTOMRIGHT"},
                {"TOPLEFT","BOTTOMLEFT"},{"TOPRIGHT","BOTTOMRIGHT"}}) do
            local line=frame:CreateTexture(nil,"ARTWORK");frame.hudBorders[i]=line
            color(line,.48,.39,.25,.55)
            line:SetPoint(edge[1],frame,edge[1],0,0);line:SetPoint(edge[2],frame,edge[2],0,0)
            if i<=2 then line:SetHeight(2) else line:SetWidth(2) end
        end
    end
    return bg
end
local function box(parent,x,y,width,height)
    local f=CreateFrame("Frame",nil,parent)
    f:SetPoint("TOPLEFT",parent,"TOPLEFT",x,-y);f:SetWidth(width);f:SetHeight(height)
    surface(f,.095,.082,.063,true)
    return f
end
local function messages(parent,fontSize,insertMode)
    local f=CreateFrame("ScrollingMessageFrame",nil,parent)
    f:SetPoint("TOPLEFT",parent,"TOPLEFT",8,-26);f:SetPoint("BOTTOMRIGHT",parent,"BOTTOMRIGHT",-8,8)
    f:SetFont(STANDARD_TEXT_FONT or "Fonts\\FRIZQT__.TTF",fontSize,"")
    f:SetJustifyH("LEFT");f:SetMaxLines(80);f:SetFading(false)
    if f.SetInsertMode then f:SetInsertMode(insertMode or "BOTTOM") end
    if f.SetHyperlinksEnabled then f:SetHyperlinksEnabled(false) end
    f:EnableMouse(false)
    f:EnableMouseWheel(true)
    f:SetScript("OnMouseWheel",function(_,delta)
        delta=delta or arg1
        if delta and delta>0 then f:ScrollUp() elseif delta and delta<0 then f:ScrollDown() end
    end)
    return f
end
function D:IsActive() return self.active and self.ready end
function D:IsDocked() return self:IsActive() and self.docked end
function D:Geometry()
    if not self:IsActive() then return nil end
    return {main={0,0,self.fraction,1},hud={self.fraction,0,1-self.fraction,1},
        markerFraction=.02,docked=self.docked}
end
function D:Invalidate()
    self.ready=false
    if self.beacon then self.beacon:Hide() end
end
local function displayFacts()
    local result={}
    for _,entry in ipairs({{"width",GetScreenWidth},{"height",GetScreenHeight}}) do
        if type(entry[2])=="function" then
            local ok,value=pcall(entry[2]);if ok and number(value) then result[entry[1]]=value end
        end
    end
    if GetPhysicalScreenSize then
        local ok,w,h=pcall(GetPhysicalScreenSize)
        if ok and number(w) and number(h) then result.physicalWidth=w;result.physicalHeight=h end
    end
    if GetCVar then
        for _,key in ipairs({"gxResolution","gxWindowedResolution"}) do
            local ok,value=pcall(GetCVar,key)
            if ok and type(value)=="string" then result[key]=value end
        end
    end
    return result
end
function D:DisplayChanged()
    if not self:MatchesGeometry() then return true end
    local current=displayFacts()
    for key,value in pairs(self.displayFacts or {}) do
        if current[key]~=nil and current[key]~=value then return true end
    end
    return false
end
local function displayFeedback(combat)
    local value=combat and "Change UI size after combat." or
        (ERR_GENERIC_ERROR or "Unable to change display settings. Please try again.")
    if E.Message then E:Message(value)
    elseif E.Locale and E.Locale.Message then E.Locale:Message(value)
    elseif UIErrorsFrame then UIErrorsFrame:AddMessage(value,1,.82,.35) end
end
function D:BeforeDisplayChange()
    if not self.active then return true end
    if busy() then displayFeedback(true);return false,"combat" end
    self.suspended=true
    -- Stretch native roots before the upcoming resize as well: a saved single
    -- anchor must follow the next framebuffer instead of retaining old pixels.
    local ok,reason=self:Cleanup(true)
    if not ok then displayFeedback(false) end
    return ok,reason
end
function D:RecoverDisplayChange()
    if not self.active then return true end
    self.suspended=true;self.pendingCleanup=true;self:Invalidate()
    if busy() then return false,"combat_deferred" end
    return self:Cleanup(true)
end
function D:MatchesGeometry()
    if not self.active or not self.saved then return false end
    local scale=UIParent:GetEffectiveScale()
    local bottom,left=UIParent:GetBottom(),UIParent:GetLeft()
    local wb,wl=WorldFrame:GetBottom(),WorldFrame:GetLeft()
    return bottom and left and wb and wl and math.abs(bottom)<.1 and math.abs(left)<.1 and
        math.abs(wb)<.1 and math.abs(wl)<.1 and math.abs(scale-self.uiScale)<.0001 and
        math.abs(UIParent:GetWidth()-self.mainWidth)<.1 and math.abs(UIParent:GetHeight()-self.height)<.1 and
        math.abs(WorldFrame:GetHeight()*WorldFrame:GetEffectiveScale()-self.height*self.uiScale)<.5 and
        math.abs(WorldFrame:GetWidth()*WorldFrame:GetEffectiveScale()-self.mainWidth*self.uiScale)<.5
end
function D:ShowReady()
    if not self.active or self.suspended or not self.layoutValid or self.applying or self.leaving or not self:MatchesGeometry() or
            UIParent.IsShown and not UIParent:IsShown() then self:Invalidate();return false,"layout_unavailable" end
    -- The first 15 cells identify this geometry protocol. The final cell is
    -- an acknowledgement of the actual layout: 4=main HUD, 5=secondary HUD.
    local value=self.docked and 5 or 4
    color(self.cells[16],mod(value,2),mod(math.floor(value/2),2),mod(math.floor(value/4),2),1)
    self.ready=true;self.beacon:Show()
    if self.docked then self.root:Show() else self.root:Hide() end
    return true
end
function D:LayoutMinimap()
    if not self.active or self.suspended or not self.docked or busy() or not self.mapTile or not self.mainMap then return false end
    local f=MinimapCluster;local original=self.mainMap
    if not available(f) then self:Invalidate();return false end
    local width,height=self.mapTile:GetWidth()-12,self.mapTile:GetHeight()-12
    f:ClearAllPoints();f:SetParent(self.mapTile)
    f:SetScale(math.min(width/original.width,height/original.height))
    f:SetPoint("CENTER",self.mapTile,"CENTER",0,0)
    if f.SetClampedToScreen then f:SetClampedToScreen(false) end
    return true
end
function D:RefreshUnits()
    if not self.active or not self.docked or not self.unitText or not UnitName then return end
    local result={}
    for i,unit in ipairs({"player","target"}) do
        local name=text(UnitName(unit),128)
        local value=name or (i==1 and "Player" or "Target")
        if not name and E.Label then value=E:Label(value) end
        if name and UnitHealth and UnitHealthMax then
            local health,maximum=UnitHealth(unit),UnitHealthMax(unit)
            if not secret(health) and not secret(maximum) and type(health)=="number" and number(maximum) then
                value=value.."  "..math.floor(health).." / "..math.floor(maximum)
            end
        end
        result[i]=value
    end
    self.unitText[1]:SetText(result[1]);self.unitText[2]:SetText(result[2])
end
function D:RefreshQuests()
    if not self.active or not self.docked or not self.quests then return end
    self.quests:Clear()
    local rows={}
    local function add(value,title)
        value=text(value,1024)
        if value then table.insert(rows,{value,title and 1 or .82,title and .83 or .86,title and .38 or .9}) end
    end
    local q=C_QuestLog
    if q and q.GetNumQuestWatches and q.GetQuestIDForQuestWatchIndex and q.GetTitleForQuestID and q.GetQuestObjectives then
        local count=q.GetNumQuestWatches()
        if not secret(count) and type(count)=="number" then
            for i=1,math.min(12,math.max(0,count)) do
                local id=q.GetQuestIDForQuestWatchIndex(i)
                if not secret(id) and type(id)=="number" then
                    add(q.GetTitleForQuestID(id),true)
                    local objectives=q.GetQuestObjectives(id)
                    if not secret(objectives) and type(objectives)=="table" then
                        for j=1,math.min(4,table.getn(objectives)) do
                            local objective=objectives[j]
                            if not secret(objective) and type(objective)=="table" then add(objective.text,false) end
                        end
                    end
                end
            end
        end
    elseif GetNumQuestWatches and GetQuestIndexForWatch and GetQuestLogTitle then
        local count=GetNumQuestWatches()
        if not secret(count) and type(count)=="number" then
            for i=1,math.min(12,math.max(0,count)) do
                local index=GetQuestIndexForWatch(i)
                if not secret(index) and type(index)=="number" then
                    add(GetQuestLogTitle(index),true)
                    if GetNumQuestLeaderBoards and GetQuestLogLeaderBoard then
                        local rows=GetNumQuestLeaderBoards(index)
                        if not secret(rows) and type(rows)=="number" then
                            for j=1,math.min(4,math.max(0,rows)) do add(GetQuestLogLeaderBoard(j,index),false) end
                        end
                    end
                end
            end
        end
    end
    -- TOP insertion prepends each new line. Insert the bounded snapshot in
    -- reverse so the displayed order remains title, its objectives, next quest.
    if self.questTop then
        for i=table.getn(rows),1,-1 do self.quests:AddMessage(rows[i][1],rows[i][2],rows[i][3],rows[i][4]) end
    else
        for _,row in ipairs(rows) do self.quests:AddMessage(row[1],row[2],row[3],row[4]) end
    end
    -- The native scroll cursor remains chronological even with TOP insertion:
    -- Bottom is the newest message (our first title); Top would hide that title
    -- behind the oldest objective. This also resets a previous manual scroll.
    if self.questTop and self.quests.ScrollToBottom then self.quests:ScrollToBottom()
    elseif self.quests.ScrollToTop then self.quests:ScrollToTop() end
end
function D:InstallHooks()
    if self.hooksInstalled then return end
    self.hooksInstalled=true
    if ChatFrame1 and ChatFrame1.AddMessage then
        local function delivered(_,message,r,g,b)
            -- Changing the companion tab temporarily undocks the HUD. Keep its
            -- bounded session history, including messages received on that tab.
            if not D.active or not text(message) then return end
            if secret(r) or secret(g) or secret(b) then return end
            D.chat:AddMessage(message,r or 1,g or 1,b or 1)
        end
        if hooksecurefunc then hooksecurefunc(ChatFrame1,"AddMessage",delivered)
        else
            -- Vanilla: preserve the original dispatch exactly as PinnedChat does.
            local original=ChatFrame1.AddMessage
            ChatFrame1.AddMessage=function(frame,message,r,g,b,id,addToStart)
                original(frame,message,r,g,b,id,addToStart)
                delivered(frame,message,r,g,b)
            end
        end
    end
    local function reanchor()
        if D.active and not D.applying then
            if not D:MatchesGeometry() then D:Invalidate()
            elseif not busy() then
                if D.docked then
                    local ok,result=pcall(D.LayoutMinimap,D)
                    if not ok or not result then D.layoutValid=false;D:Invalidate() end
                else
                    -- Keep the normal, current main-viewport placement, not
                    -- the full-canvas placement saved before Prepare.
                    D.mainMap=snapshot(MinimapCluster)
                    if not D.mainMap then D.layoutValid=false;D:Invalidate() end
                end
            end
        end
    end
    local ui=E.UI or E
    if ui.LayoutNativeHUD then
        if hooksecurefunc then hooksecurefunc(ui,"LayoutNativeHUD",reanchor)
        else
            -- This is our own 1.12 layout method, not a protected game function.
            local original=ui.LayoutNativeHUD
            ui.LayoutNativeHUD=function(owner)
                local result=original(owner);reanchor();return result
            end
        end
    end
    if hooksecurefunc then
        if type(UpdateUIParentPosition)=="function" then hooksecurefunc("UpdateUIParentPosition",reanchor) end
    end
    if UIParent.HookScript then UIParent:HookScript("OnSizeChanged",reanchor)
    elseif E.Hook then E:Hook(UIParent,"OnSizeChanged",reanchor) end
    local function visibility()
        if D.active and not D.applying then D:ShowReady() end
    end
    if UIParent.HookScript then
        UIParent:HookScript("OnHide",visibility);UIParent:HookScript("OnShow",visibility)
    elseif E.Hook then
        E:Hook(UIParent,"OnHide",visibility);E:Hook(UIParent,"OnShow",visibility)
    end
    local events=CreateFrame("Frame",nil)
    self.events=events
    for _,eventName in ipairs({"PLAYER_ENTERING_WORLD","PLAYER_LEAVING_WORLD","PLAYER_TARGET_CHANGED",
            "UNIT_HEALTH","UNIT_MAXHEALTH","QUEST_LOG_UPDATE","QUEST_WATCH_UPDATE","QUEST_WATCH_LIST_CHANGED",
            "UI_SCALE_CHANGED","DISPLAY_SIZE_CHANGED","PLAYER_REGEN_ENABLED"}) do pcall(events.RegisterEvent,events,eventName) end
    events:SetScript("OnEvent",function(_,name,unit)
        name=name or event;unit=unit or arg1
        if not D.active then return end
        if name=="PLAYER_LEAVING_WORLD" then D.leaving=true;D:Invalidate();D.root:Hide();return end
        if name=="PLAYER_ENTERING_WORLD" then
            D.leaving=false
            if D.pendingCleanup then D:RecoverDisplayChange();return end
            if not busy() and D:MatchesGeometry() then
                if D.pendingDock~=nil then D:Dock(D.pendingDock)
                else
                    if D.docked then
                        local ok,result=pcall(D.LayoutMinimap,D)
                        if not ok or not result then D.layoutValid=false;D:Invalidate();return end
                        D:RefreshQuests();D:RefreshUnits()
                    end
                    D:ShowReady()
                end
            end
        elseif name=="PLAYER_REGEN_ENABLED" then
            if D.pendingCleanup then D:RecoverDisplayChange()
            elseif D.pendingDock~=nil then D:Dock(D.pendingDock) else D:ShowReady() end
        elseif name=="UI_SCALE_CHANGED" or name=="DISPLAY_SIZE_CHANGED" then
            if D:DisplayChanged() then D:RecoverDisplayChange() end
        elseif name=="PLAYER_TARGET_CHANGED" or unit=="player" or unit=="target" then D:RefreshUnits()
        elseif name=="QUEST_LOG_UPDATE" or name=="QUEST_WATCH_UPDATE" or name=="QUEST_WATCH_LIST_CHANGED" then D:RefreshQuests() end
    end)
end
function D:CreatePanels()
    if not self.root then
        self.root=CreateFrame("Frame","ImitoDualHudPrototype",nil)
        self.root:SetParent(nil);self.root:Hide();self.root:SetFrameStrata("LOW")
        self.background=surface(self.root,.13,.105,.075,false)
        -- This stays visible when Dock(false) hides the secondary content.
        -- It acknowledges the fixed base viewport independently of HUD state.
        self.beacon=CreateFrame("Frame",nil);self.beacon:SetParent(nil);self.beacon:SetFrameStrata("TOOLTIP")
        self.beacon:Hide();self.cells={}
        for i,value in ipairs(marker) do
            local cell=self.beacon:CreateTexture(nil,"OVERLAY");self.cells[i]=cell
            color(cell,mod(value,2),mod(math.floor(value/2),2),mod(math.floor(value/4),2),1)
        end
    end
    local root=self.root
    root:SetScale(self.uiScale);root:ClearAllPoints()
    root:SetPoint("BOTTOMLEFT",nil,"BOTTOMLEFT",self.mainWidth,0)
    root:SetWidth(self.hudWidth);root:SetHeight(self.height)
    -- Scale only the secondary HUD's typography. The main screen keeps its
    -- existing font sizes; the captured HUD remains legible after host fitting.
    local body=math.max(12,math.min(34,self.height/28))
    local title=math.max(14,math.min(40,self.height/24))
    local gap=math.max(6,math.min(16,self.height/64))
    local padding=math.max(6,math.min(14,self.height/80))
    local header=math.min(self.height*.18,math.max(40,self.height*.095))
    -- Reuse the same panel tree on reactivation. No growing history or frame list.
    if not self.chatTile then
        self.chatTile=box(root,0,0,1,1);self.mapTile=box(root,0,0,1,1);self.questTile=box(root,0,0,1,1)
        self.chatTitle=label(self.chatTile,"Chat",14);self.chatTitle:SetPoint("TOPLEFT",8,-6)
        self.questTitle=label(self.questTile,"Quest Log",14);self.questTitle:SetPoint("TOPLEFT",8,-6)
        self.chat=messages(self.chatTile,body,"BOTTOM");self.quests=messages(self.questTile,body,"TOP")
        self.questTop=type(self.quests.SetInsertMode)=="function"
        self.unitText={label(root,"Player",13),label(root,"Target",13)}
    end
    local content=self.height-header-gap
    local original=self.mainMap or self.saved and self.saved.map
    local mapAspect=original and original.width/original.height or 1
    local fullMapWidth=(content-12)*mapAspect+12
    local textWidth=(self.hudWidth-4*gap-fullMapWidth)/2
    local wide=self.hudWidth/self.height>=1.75 and textWidth>=math.max(180,body*8+2*padding)
    local function position(f,x,y,w,h)
        f:ClearAllPoints();f:SetPoint("TOPLEFT",root,"TOPLEFT",x,-y);f:SetWidth(w);f:SetHeight(h)
    end
    if wide then
        -- A wide companion window can use full-height chat, native minimap and
        -- quests side by side. The map's cell follows its native proportions.
        position(self.chatTile,gap,header,textWidth,content)
        position(self.mapTile,textWidth+2*gap,header,fullMapWidth,content)
        position(self.questTile,textWidth+fullMapWidth+3*gap,header,textWidth,content)
    else
        -- Compact/portrait panels keep two columns. Give spare width to chat,
        -- rather than surrounding a small minimap with an oversized empty cell.
        local right=math.min((self.hudWidth-3*gap)*.45,(content*.64-12)*mapAspect+12)
        local left=self.hudWidth-3*gap-right
        local mapHeight=(right-12)/mapAspect+12
        position(self.chatTile,gap,header,left,content)
        position(self.mapTile,left+2*gap,header,right,mapHeight)
        position(self.questTile,left+2*gap,header+mapHeight+gap,right,content-mapHeight-gap)
    end
    -- Keep the normal HD size, reducing it only when a genuinely narrow cell
    -- cannot fit useful words. This never changes fonts on the primary screen.
    local cellWidth=math.min(self.chatTile:GetWidth(),self.questTile:GetWidth())-2*padding
    body=math.max(12,math.min(body,cellWidth/10))
    title=math.max(14,math.min(title,cellWidth/9))
    local font=STANDARD_TEXT_FONT or "Fonts\\FRIZQT__.TTF"
    for _,entry in ipairs({{self.chat,self.chatTitle,self.chatTile},{self.quests,self.questTitle,self.questTile}}) do
        local textFrame,heading,tile=entry[1],entry[2],entry[3]
        textFrame:SetFont(font,body,"");textFrame:ClearAllPoints()
        textFrame:SetPoint("TOPLEFT",tile,"TOPLEFT",padding,-(title*1.35+padding))
        textFrame:SetPoint("BOTTOMRIGHT",tile,"BOTTOMRIGHT",-padding,padding)
        heading:SetFont(font,title,"OUTLINE");heading:ClearAllPoints()
        heading:SetPoint("TOPLEFT",tile,"TOPLEFT",padding,-padding)
        heading:SetWidth(tile:GetWidth()-2*padding);heading:SetHeight(title*1.3)
        if E.Locale and E.Locale.Font then E.Locale:Font(textFrame);E.Locale:Font(heading) end
    end
    for i,f in ipairs(self.unitText) do
        f:SetFont(font,body,"OUTLINE")
        if E.Locale and E.Locale.Font then E.Locale:Font(f) end
        f:ClearAllPoints();f:SetPoint("TOPLEFT",root,"TOPLEFT",gap+(i-1)*self.hudWidth/2,-header*.35)
        f:SetWidth(self.hudWidth/2-2*gap);f:SetHeight(header*.55)
    end
    local beacon=self.beacon
    beacon:SetScale(self.uiScale);beacon:ClearAllPoints()
    beacon:SetPoint("BOTTOMLEFT",nil,"BOTTOMLEFT",self.mainWidth,self.height*.98)
    beacon:SetWidth(self.hudWidth);beacon:SetHeight(self.height*.02)
    for i,cell in ipairs(self.cells) do
        cell:ClearAllPoints();cell:SetPoint("TOPLEFT",beacon,"TOPLEFT",(i-1)*self.hudWidth/16,0)
        cell:SetWidth(self.hudWidth/16);cell:SetHeight(self.height*.02)
    end
end
function D:Prepare(mainFraction)
    if self.suspended then return false,"display_changed" end
    if busy() then return false,"combat" end
    if not world() then return false,"not_in_world" end
    if type(mainFraction)~="number" or mainFraction~=mainFraction or mainFraction<.35 or mainFraction>.85 then return false,"invalid_fraction" end
    if not available(UIParent) or not available(WorldFrame) or not available(MinimapCluster) then return false,"unsupported_frame" end
    if E.UserMoved and E:UserMoved(MinimapCluster) then return false,"custom_minimap" end
    if self.active then
        if self.fraction==mainFraction and self:MatchesGeometry() then
            return self:ShowReady()
        end
        -- The canvas is chosen before this session. Reconnect must not resize
        -- the world or multiply the fraction into an already narrowed root.
        return false,"base_already_prepared"
    end
    local ui,worldState,map=snapshot(UIParent),snapshot(WorldFrame),snapshot(MinimapCluster)
    if not ui or not worldState or not map then return false,"unsupported_geometry" end
    local uiScale=UIParent:GetEffectiveScale();local worldScale=WorldFrame:GetEffectiveScale()
    if not number(uiScale) or not number(worldScale) then return false,"unsupported_scale" end
    local mainWidth,hudWidth=ui.width*mainFraction,ui.width*(1-mainFraction)
    if mainWidth*uiScale<480 or ui.height*uiScale<240 or hudWidth*uiScale<300 or hudWidth<240 or ui.height<180 then return false,"viewport_too_small" end
    self.saved={ui=ui,world=worldState,map=map};self.fraction=mainFraction
    self.displayFacts=displayFacts()
    self.width,self.mainWidth,self.hudWidth,self.height,self.uiScale=ui.width,mainWidth,hudWidth,ui.height,uiScale
    self.docked=false;self.desiredDock=false;self.pendingDock=nil;self.leaving=false;self.layoutValid=false
    self.applying=true
    local ok=pcall(function()
        self:CreatePanels()
        self:Invalidate();self.root:Hide()
        UIParent:ClearAllPoints();UIParent:SetPoint("BOTTOMLEFT",nil,"BOTTOMLEFT",0,0)
        UIParent:SetWidth(mainWidth);UIParent:SetHeight(ui.height)
        WorldFrame:ClearAllPoints();WorldFrame:SetPoint("BOTTOMLEFT",nil,"BOTTOMLEFT",0,0)
        WorldFrame:SetWidth(mainWidth*uiScale/worldScale);WorldFrame:SetHeight(ui.height*uiScale/worldScale)
        self.active=true
        if E.RequestLayout then E:RequestLayout() elseif E.Layout then E:Layout() end
        self.mainMap=snapshot(MinimapCluster)
        if not self.mainMap then error("minimap_unavailable") end
        self:InstallHooks()
        if not self:MatchesGeometry() then error("geometry_rejected") end
        self.layoutValid=true
    end)
    self.applying=false
    if not ok then
        self:Invalidate()
        local restored=restoreAll(self.saved)
        self.active=not restored
        if self.root then self.root:Hide() end
        if restored then self.saved=nil;self.mainMap=nil end
        return false,restored and "layout_failed" or "restore_failed"
    end
    return self:ShowReady()
end
function D:Dock(toHud)
    if type(toHud)~="boolean" then return false,"invalid_dock" end
    if not self.active or not self.saved then return false,"not_prepared" end
    if self.suspended then return false,"display_changed" end
    self.desiredDock=toHud
    if busy() then self.pendingDock=toHud;return false,"combat_deferred" end
    if self.leaving or not world() then self.pendingDock=toHud;return false,"not_in_world" end
    if not self:MatchesGeometry() then self:Invalidate();return false,"layout_changed" end
    if self.docked==toHud and self.layoutValid then
        self.pendingDock=nil;return self:ShowReady()
    end
    local previous=snapshot(MinimapCluster)
    if not previous then self:Invalidate();return false,"unsupported_geometry" end
    local previousDock=self.docked
    self.applying=true;self:Invalidate();self.layoutValid=false
    local ok=pcall(function()
        if toHud then
            -- A normal HUD layout or user adjustment may have occurred since
            -- Prepare; restore this current main placement on the next undock.
            if not previousDock then self.mainMap=previous end
            self.docked=true
            if not self:LayoutMinimap() then error("minimap_unavailable") end
            self:RefreshQuests();self:RefreshUnits()
        else
            self.docked=false
            restore(self.mainMap)
            if E.RequestLayout then E:RequestLayout() elseif E.Layout then E:Layout() end
            self.mainMap=snapshot(MinimapCluster)
            if not self.mainMap then error("minimap_unavailable") end
        end
        if not self:MatchesGeometry() then error("geometry_rejected") end
    end)
    self.applying=false;self.pendingDock=nil
    if not ok then
        self.docked=previousDock
        local restored=pcall(restore,previous)
        self.layoutValid=restored
        if restored then self:ShowReady() end
        return false,restored and "dock_failed" or "restore_failed"
    end
    self.layoutValid=true
    if not toHud then self.quests:Clear() end
    return self:ShowReady()
end
-- Convenience for the isolated manual probe. Production uses Prepare then
-- Dock only after the host has an available secondary screen.
function D:Enable(mainFraction)
    local ok,reason=self:Prepare(mainFraction)
    if not ok then return false,reason end
    return self:Dock(true)
end
function D:Cleanup(followScreen)
    if not self.active then return true end
    if busy() then return false,"combat" end
    self.applying=true;self:Invalidate()
    local saved=self.saved
    local ok=restoreAll(saved,followScreen or self.pendingCleanup)
    self.applying=false
    if not ok then return false,"restore_failed" end
    self.active=false;self.saved=nil;self.mainMap=nil;self.root:Hide()
    self.docked=false;self.desiredDock=false;self.pendingDock=nil;self.layoutValid=false;self.pendingCleanup=nil
    self.chat:Clear();self.quests:Clear()
    local layout=E.RequestLayout or E.Layout
    if layout and not pcall(layout,E) then return false,"restore_layout_failed" end
    return true
end
function D:Disable() return self:Cleanup() end
