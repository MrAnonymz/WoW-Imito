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
-- Optional second-display bindings. All actions require a player's key press.
local E=WoWImito or ImitoLegacy
local commands={"TARGETSELF","TARGETPARTYMEMBER1","TARGETPARTYMEMBER2","TARGETPARTYMEMBER3","TARGETPARTYMEMBER4","TARGETNEARESTENEMY","TARGETPREVIOUSENEMY","IMITODUALCLEARTARGET","IMITODUALHUD","IMITODUALMAIN"}
local owner=CreateFrame("Frame","ImitoDualDisplayBindings",UIParent)
local installed=false
local A={};E.DualDisplay=A
local function busy()
    return InCombatLockdown and InCombatLockdown() or
        UnitAffectingCombat and UnitAffectingCombat("player")
end
local function inWorld() return E.state and E.state.world or E.world end
local function integer(value)
    return type(value)=="number" and value==value and value>=1 and value<=4096 and value==math.floor(value)
end
local function plan()
    if E.DualHud and E.DualHud.suspended then return nil end
    local d=E.Display
    if not d or d.secondScreen~=true then return nil end
    local mw,mh,cw,ch=d.dualMainWidth,d.dualMainHeight,d.dualCanvasWidth,d.dualCanvasHeight
    if not integer(mw) or not integer(mh) or not integer(cw) or not integer(ch) or
            mw<640 or mh<360 or mh~=ch or cw-mw<300 then return nil end
    local fraction=mw/cw
    if fraction<.35 or fraction>.85 then return nil end
    return fraction,cw,ch,mw,mh
end
local function ratio(width,height,cw,ch)
    -- Legacy UI dimensions use a 768-unit reference height. Compare shape,
    -- never physical pixels with those logical UI units.
    return type(width)=="number" and type(height)=="number" and width==width and height==height and
        width>0 and height>0 and width<100000 and height<100000 and
        math.abs(width/height-cw/ch)<=math.max(.002,2/ch)
end
local function measuredCanvas(cw,ch)
    if not UIParent or not WorldFrame then return false end
    if not ratio(UIParent:GetWidth(),UIParent:GetHeight(),cw,ch) or
            not ratio(WorldFrame:GetWidth(),WorldFrame:GetHeight(),cw,ch) then return false end
    if GetPhysicalScreenSize then
        local ok,w,h=pcall(GetPhysicalScreenSize)
        return ok and ratio(w,h,cw,ch)
    elseif GetScreenWidth and GetScreenHeight then
        local okW,w=pcall(GetScreenWidth);local okH,h=pcall(GetScreenHeight)
        return okW and okH and ratio(w,h,cw,ch)
    end
    return false
end
local function launchToken()
    local value=E.Display and E.Display.dualLaunchToken
    if type(value)~="string" or string.len(value)<8 or string.len(value)>80 or
            string.find(value,"[^A-Za-z0-9_%-]") then return nil end
    return value
end
function A:RestoreDockRequest()
    if self.requestedDock~=nil then return end
    local token=launchToken()
    -- RestartGx may rebuild Lua itself. Restore only the current game's
    -- explicit host choice after SavedVariables have loaded, never a previous
    -- launch/device's selection or an unattempted atlas request.
    if not token or (ImitoDualAtlasAttempt~=token and ImitoDualAtlasAttempt~=token..":main") then return end
    if ImitoDualAtlasDockRequest==token..":1" then self.requestedDock=true
    elseif ImitoDualAtlasDockRequest==token..":0" then self.requestedDock=false end
end
local function cvar(name)
    if type(GetCVar)~="function" then return nil end
    local ok,value=pcall(GetCVar,name);return ok and value or nil
end
local function resolution(mode)
    if mode and mode.modern then
        if tonumber(cvar("gxMonitor"))~=mode.monitor or cvar("gxMaximize")~="0" then return nil end
        local ok,size=pcall(C_VideoOptions.GetCurrentGameWindowSize,mode.monitor,false)
        if ok and type(size)=="table" and integer(size.x) and integer(size.y) then return size.x.."x"..size.y end
        return nil
    end
    return cvar("gxResolution")
end
local function nativeMode(cw,ch)
    if cvar("gxWindow")~="1" or cvar("gxMaximize")~="0" then return nil,"window_mode_changed" end
    if WoWImitoForever then
        local video=C_VideoOptions
        if type(video)~="table" or type(video.GetGameWindowSizes)~="function" or type(video.GetCurrentGameWindowSize)~="function" or
                type(video.SetGameWindowSize)~="function" or type(UpdateWindow)~="function" then return nil,"native_mode_unavailable" end
        local monitor=tonumber(cvar("gxMonitor"))
        if not monitor or monitor<0 or monitor>32 or monitor~=math.floor(monitor) then return nil,"native_mode_unavailable" end
        local ok,sizes=pcall(video.GetGameWindowSizes,monitor,false)
        if not ok or type(sizes)~="table" or table.getn(sizes)>256 then return nil,"native_mode_unavailable" end
        for _,size in ipairs(sizes) do
            if type(size)=="table" and size.x==cw and size.y==ch then
                -- This is native Graphics PROXY_RESOLUTION's setter and its
                -- UpdateWindow commit, not a classic graphics-engine restart.
                return {modern=true,monitor=monitor,set=function() video.SetGameWindowSize(cw,ch) end,commit=UpdateWindow}
            end
        end
    else
        if type(GetScreenResolutions)~="function" or type(SetScreenResolution)~="function" or
                type(RestartGx)~="function" then return nil,"native_mode_unavailable" end
        local ok,values=pcall(function() return {GetScreenResolutions()} end)
        if not ok or type(values)~="table" or table.getn(values)>256 then return nil,"native_mode_unavailable" end
        local target=cw.."x"..ch
        for i,value in ipairs(values) do
            if value==target then
                local index=i
                return {set=function() SetScreenResolution(index) end,commit=RestartGx}
            end
        end
    end
    return nil,"native_mode_unavailable"
end
function A:InstallReloadGuard()
    if WoWImitoForever or self.reloadHookInstalled or not plan() then return end
    -- Classic queues the UI unload after its public reload API returns. Native
    -- secure post-hooks preserve those APIs; original 1.12 uses its existing
    -- presentation-hook adapter instead of the later secure API.
    local attach=hooksecurefunc or E.HookGlobal
    if type(attach)~="function" then return end
    local function markReload()
        if E.DualHud and E.DualHud.active then A.uiReload=true end
    end
    local function consoleReload(command)
        if type(command)=="string" and string.len(command)<=256 and
                string.find(string.lower(command),"^%s*reloadui%s*$") then markReload() end
    end
    local any=false
    for _,entry in ipairs({{"ReloadUI",ReloadUI,markReload},
            {"ConsoleExec",ConsoleExec,consoleReload},{"RunConsoleCommand",RunConsoleCommand,consoleReload}}) do
        if type(entry[2])=="function" and pcall(attach,entry[1],entry[3]) then any=true end
    end
    self.reloadHookInstalled=any
end
function A:RestoreMainForLogout()
    -- Classic GlueParent constrains its frontend to 16:9. Leaving an owned
    -- wide atlas active shrinks login/character selection inside that canvas.
    -- Set only the native resolution choice: no RestartGx during Lua teardown.
    if WoWImitoForever then return false,"modern_client" end
    -- PLAYER_LOGOUT also fires for /reload and /console reloadui. Their
    -- framebuffer must stay unchanged: resizing it while Lua reloads can leave
    -- the pending atlas CVar and the real 16:9 framebuffer out of sync.
    if self.uiReload then return false,"ui_reload" end
    local fraction,cw,ch,mw,mh=plan()
    if not fraction or E.Display.dualDelayedStart~=true then return false,"unsupported_canvas" end
    local token=launchToken()
    if not token or ImitoDualAtlasAttempt~=token then return false,"unowned_canvas" end
    -- RestartGx itself can unload Lua during the initial atlas transition.
    -- Never reset its attempt guard or request another restart in that path.
    if self.transition or not E.DualHud or not E.DualHud.active then return false,"canvas_not_ready" end
    if busy() then return false,"combat" end
    local mode,reason=nativeMode(mw,mh)
    if not mode or mode.modern then return false,reason or "native_mode_unavailable" end
    if resolution(mode)~=cw.."x"..ch then return false,"resolution_changed" end
    local ok=pcall(mode.set)
    if not ok or resolution(mode)~=mw.."x"..mh then return false,"native_mode_failed" end
    -- Reuse the scalar SV, but distinguish a confirmed return from a failed
    -- attempt. A later world entry may extend once; a failed attempt still
    -- retains the bare token and cannot retry on its own.
    ImitoDualAtlasAttempt=token..":main"
    return true
end
function A:EndTransition(reason)
    self.transition=nil;self.pendingPrepare=false;self.transitionReason=reason
    owner:SetScript("OnUpdate",nil)
    return false,reason
end
function A:PollCanvas(elapsed)
    local pending=self.transition
    if not pending then return end
    if not plan() then return self:EndTransition("display_changed") end
    if not inWorld() or busy() then
        self.pendingPrepare=true;owner:SetScript("OnUpdate",nil);return
    end
    -- A different live choice belongs to the player, including one made while
    -- the engine was changing modes. Never force the old target back.
    local current=resolution(pending.mode)
    if current==pending.target then pending.seenTarget=true
    elseif current~=pending.main or pending.seenTarget then return self:EndTransition("resolution_changed") end
    -- A native window update can publish its new size asynchronously. The
    -- original main size is valid only until target has first been observed.
    if current==pending.target and measuredCanvas(pending.width,pending.height) then
        pending.stable=pending.stable+1
        if pending.stable>=2 then
            self.transition=nil;owner:SetScript("OnUpdate",nil)
            self.transitionReason="canvas_ready"
            return self:Prepare()
        end
    else pending.stable=0 end
    pending.frames=pending.frames+1
    pending.elapsed=pending.elapsed+math.min(.25,math.max(0,tonumber(elapsed) or .05))
    if pending.frames>=600 or pending.elapsed>=10 then return self:EndTransition("canvas_timeout") end
end
function A:WatchCanvas()
    owner:SetScript("OnUpdate",function(_,elapsed) A:PollCanvas(elapsed or arg1) end)
end
function A:BeginCanvas(cw,ch,mw,mh)
    local display=E.Display
    if not display or display.dualDelayedStart~=true then return false,"canvas_mismatch" end
    if self.requestedDock~=true then return false,"waiting_for_display_choice" end
    local token=launchToken()
    if not token then return false,"missing_launch_token" end
    if ImitoDualAtlasAttempt==token then return false,"canvas_already_attempted" end
    local main=mw.."x"..mh;local target=cw.."x"..ch
    local mode,reason=nativeMode(cw,ch)
    if not mode then return false,reason end
    if resolution(mode)~=main or not measuredCanvas(mw,mh) then return false,"launch_resolution_changed" end
    -- One scalar, written before the APIs: /reload or reconnect cannot repeat
    -- a failed graphics restart. The host journal restores Config.wtf after
    -- exit/crash, while an intervening user resolution remains authoritative.
    ImitoDualAtlasAttempt=token
    self.transition={width=cw,height=ch,main=main,target=target,mode=mode,frames=0,elapsed=0,stable=0}
    self.pendingPrepare=true;self.transitionReason="changing_canvas"
    if not pcall(mode.set) then return self:EndTransition("native_mode_failed") end
    if busy() then return self:EndTransition("combat_interrupted") end
    if not pcall(mode.commit) then return self:EndTransition("graphics_restart_failed") end
    self:WatchCanvas()
    return false,"changing_canvas"
end
function A:Prepare()
    local fraction,cw,ch,mw,mh=plan()
    if not fraction or not E.DualHud then self.pendingPrepare=false;return false,"unsupported_canvas" end
    if busy() then self.pendingPrepare=true;return false,"combat_deferred" end
    if not inWorld() or not (E.initialized or E.ready) then self.pendingPrepare=true;return false,"not_in_world" end
    self:RestoreDockRequest()
    if self.transition then self:WatchCanvas();return false,"changing_canvas" end
    local hud=E.DualHud
    -- A prepared UIParent already has main-only width. Its original snapshot,
    -- not a second multiplication of that width, owns this session's canvas.
    if not hud.active and not measuredCanvas(cw,ch) then
        self.pendingPrepare=false
        local ok,reason=self:BeginCanvas(cw,ch,mw,mh)
        self.transitionReason=reason
        return ok,reason
    end
    local ok,reason=hud:Prepare(fraction)
    self.pendingPrepare=not ok and reason=="combat"
    if ok and self.requestedDock~=nil then return hud:Dock(self.requestedDock) end
    return ok,reason
end
function A:SchedulePrepare()
    if not plan() or not E.DualHud then return end
    self.pendingPrepare=true
    if self.transition then self:WatchCanvas();return end
    -- One callback after all world/login handlers and their initial layouts.
    -- No permanent polling, and no callback at all for an ordinary launch.
    owner:SetScript("OnUpdate",function()
        owner:SetScript("OnUpdate",nil)
        A:Prepare()
    end)
end
function A:RequestDock(toHud)
    if type(toHud)~="boolean" then return false,"unsupported_canvas" end
    -- Record Cancel/disconnect even if a user display change has suspended the
    -- layout. Otherwise a subsequent reload could revive the previous choice.
    if E.Display and E.Display.secondScreen==true then
        self.requestedDock=toHud
        local token=launchToken()
        if token then ImitoDualAtlasDockRequest=token..(toHud and ":1" or ":0") end
    end
    if not plan() or not E.DualHud then return false,"unsupported_canvas" end
    self.requestedDock=toHud
    if E.DualHud.active then return E.DualHud:Dock(toHud) end
    self:SchedulePrepare()
    return false,"preparing"
end
local function dockButton(name,toHud)
    local button=_G[name]
    if not button then
        button=CreateFrame("Button",name,UIParent)
        button:RegisterForClicks("AnyUp");button:EnableMouse(false)
        -- Presentation only. Combat deferral is inside Dock; this button
        -- neither creates secure macros nor performs a protected game action.
        button:SetScript("OnClick",function() A:RequestDock(toHud) end)
    end
    return button
end
function ImitoDualDockInput(toHud)
    -- Vanilla's binding parser has no override-click API. Use the same normal
    -- button callback as newer clients; only an explicit bound key calls this.
    if SetOverrideBinding then return end
    local button=_G[toHud and "ImitoDualHudButton" or "ImitoDualMainButton"]
    local click=button and button:GetScript("OnClick")
    if click then click(button,"LeftButton") end
end
function ImitoDualClearTarget()
    -- Only the original 1.12 binding uses this path; newer clients use a secure button.
    if not SetOverrideBinding and ClearTarget then ClearTarget() end
end
local function configure()
    if busy() then installed=false;return end
    installed=true
    local enabled=E.Display and E.Display.secondScreen
    A:InstallReloadGuard()
    if SetOverrideBinding then
        ClearOverrideBindings(owner)
        if not enabled then return end
        for i=1,7 do SetOverrideBinding(owner,true,"ALT-CTRL-SHIFT-"..i,commands[i]) end
        local clear=_G.ImitoDualClearButton
        if not clear then
            clear=CreateFrame("Button","ImitoDualClearButton",UIParent,"SecureActionButtonTemplate")
            clear:SetAttribute("type","macro");clear:SetAttribute("macrotext","/cleartarget")
            clear:SetAttribute("useOnKeyDown",false);clear:RegisterForClicks("AnyUp");clear:EnableMouse(false)
        end
        SetOverrideBindingClick(owner,true,"ALT-CTRL-SHIFT-8","ImitoDualClearButton","LeftButton")
        if plan() then
            dockButton("ImitoDualHudButton",true);dockButton("ImitoDualMainButton",false)
            SetOverrideBindingClick(owner,true,"ALT-CTRL-SHIFT-9","ImitoDualHudButton","LeftButton")
            SetOverrideBindingClick(owner,true,"ALT-CTRL-SHIFT-0","ImitoDualMainButton","LeftButton")
        end
    else
        -- Vanilla has no override bindings. Retain and restore only our own
        -- chords; never save the global binding set or replace a user's later edit.
        local db=E.db or ImitoLegacyDB
        if not db then installed=false;return end
        local previous=db.secondScreenBindings
        if previous then
            for i=1,10 do
                local key="ALT-CTRL-SHIFT-"..(i==10 and 0 or i)
                if previous[key]~=nil and GetBindingAction(key)==commands[i] then
                    SetBinding(key,previous[key]~="" and previous[key] or nil)
                end
            end
            db.secondScreenBindings=nil
        end
        if not enabled then return end
        local limit=plan() and 10 or 8
        if limit==10 then dockButton("ImitoDualHudButton",true);dockButton("ImitoDualMainButton",false) end
        previous={};db.secondScreenBindings=previous
        for i=1,limit do
            local key="ALT-CTRL-SHIFT-"..(i==10 and 0 or i)
            previous[key]=GetBindingAction(key) or ""
            SetBinding(key,commands[i])
        end
    end
end
owner:RegisterEvent("PLAYER_LOGIN")
owner:RegisterEvent("PLAYER_REGEN_ENABLED")
owner:RegisterEvent("PLAYER_ENTERING_WORLD")
owner:RegisterEvent("PLAYER_LEAVING_WORLD")
owner:RegisterEvent("PLAYER_LOGOUT")
owner:RegisterEvent("DISPLAY_SIZE_CHANGED")
owner:SetScript("OnEvent",function(_,name)
    name=name or event
    if name=="PLAYER_ENTERING_WORLD" then A.uiReload=nil end
    if name=="PLAYER_LOGOUT" then
        A:RestoreMainForLogout();owner:SetScript("OnUpdate",nil);return
    end
    if name=="PLAYER_LOGIN" or not installed then configure() end
    if name=="PLAYER_LEAVING_WORLD" then owner:SetScript("OnUpdate",nil)
    elseif name=="PLAYER_ENTERING_WORLD" or name=="DISPLAY_SIZE_CHANGED" or
            name=="PLAYER_REGEN_ENABLED" and A.pendingPrepare then A:SchedulePrepare() end
end)
