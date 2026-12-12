-- Fit visible native window decorations too, after Blizzard positions the panel.
-- No change to native buttons, scrolling, authentication or forbidden UI.
local E,F=WoWImito,WoWImitoForever
local tracked=setmetatable({}, {__mode="k"})
local desiredScales=setmetatable({}, {__mode="k"})
local displayConfirmation="GAME_SETTINGS_TIMED_CONFIRMATION"
local function allowed(frame)
    return frame and not (frame.IsForbidden and frame:IsForbidden())
end
local function canFit(frame)
    if not allowed(frame) then return false end
    -- Blizzard manages these panels during the banker interaction.
    local name=frame.GetName and frame:GetName()
    return name~="BankFrame" and name~="GossipFrame"
end
local function userMoved(frame)
    if E.UserMoved and E:UserMoved(frame) then return true end
    local name=frame.GetName and frame:GetName()
    local saved=name and MoveAnything_FrameOptions and MoveAnything_FrameOptions[name]
    return saved and (saved.movable or saved.hidden or saved.scale)
end
function F.WindowBounds(frame)
    local scale=frame:GetEffectiveScale()
    local x,y=frame:GetLeft(),frame:GetTop()
    if not scale or scale<=0 or not x or not y then return end
    local l,r,t,b=0,frame:GetWidth(),0,-frame:GetHeight()
    local count=0
    -- The native modal cover spans the screen, independently of the dialog body.
    local isDisplayConfirmation=frame.which==displayConfirmation
    local function visit(region,depth)
        if isDisplayConfirmation and (region==frame.Cover or region==frame.CoverFrame) or
                not allowed(region) or depth>3 or count>=128 or
                region.IsShown and not region:IsShown() or
                region.GetAlpha and region:GetAlpha()==0 then return end
        -- A MaskTexture is an input to another texture, not visible window
        -- artwork. The talent activation mask is 2048x1024 and its animated
        -- off-window position must never shrink the entire talent panel.
        local kind=region.GetObjectType and region:GetObjectType()
        if kind=="MaskTexture" then return end
        -- Masked layers (for example the talent clouds) deliberately overscan
        -- their canvas. Their source texture rectangle is not visible artwork
        -- bounds; the owning frame still supplies the complete window extent.
        if kind=="Texture" and region.GetNumMaskTextures and region:GetNumMaskTextures()>0 then return end
        count=count+1
        if region.GetLeft and region.GetRight and region.GetTop and region.GetBottom then
            local rl,rr,rt,rb=region:GetLeft(),region:GetRight(),region:GetTop(),region:GetBottom()
            local parent=region.GetParent and region:GetParent()
            local rs=region.GetEffectiveScale and region:GetEffectiveScale() or
                parent and parent:GetEffectiveScale() or scale
            if rl and rr and rt and rb and rs and rs>0 then
                local k=rs/scale
                l=math.min(l,rl*k-x);r=math.max(r,rr*k-x)
                t=math.max(t,rt*k-y);b=math.min(b,rb*k-y)
            end
        end
        -- Fit the viewport, never its deliberately clipped list/text content.
        if region.GetScrollChild or region.GetScrollTarget or
                region.DoesClipChildren and region:DoesClipChildren() then return end
        if region.GetRegions then for _,child in ipairs({region:GetRegions()}) do visit(child,depth+1) end end
        if region.GetChildren then for _,child in ipairs({region:GetChildren()}) do visit(child,depth+1) end end
    end
    visit(frame,0)
    return l,r,t,b
end
function F.FitWindow(frame)
    if not E.touchUI or not canFit(frame) or not frame:IsShown() or
            frame:GetParent()~=UIParent or not frame.GetLeft then return end
    if InCombatLockdown() then E.layoutPending=true;return end
    local l,r,t,b=F.WindowBounds(frame)
    if not l or r<=l or t<=b then return end
    local parentScale=UIParent:GetEffectiveScale()
    local scale=frame:GetEffectiveScale()/parentScale
    local width,height=UIParent:GetWidth(),UIParent:GetHeight()
    local inset=E.Titan and E.Titan:TopInset() or 0
    local pad=16
    -- Blizzard's PlayerSpells/checkFit manager may reset scale after our
    -- OnShow layout. Recover that layout's intended size, not the already
    -- reduced native value, then fit its complete decorations again.
    local moved=userMoved(frame)
    local desired=not moved and desiredScales[frame] or scale
    local fit=math.min(desired or scale,(width-2*pad)/(r-l),(height-inset-2*pad)/(t-b))
    if fit<=0 then return end
    if math.abs(fit-scale)>.0001 then frame:SetScale(fit) end
    -- Keep the native Apply confirmation over the settings panel as the new
    -- game window size takes effect. Clamp it below if space is limited.
    if not moved and frame.which==displayConfirmation and
            allowed(SettingsPanel) and SettingsPanel:IsShown() then
        frame:ClearAllPoints()
        frame:SetPoint("CENTER",SettingsPanel,"CENTER")
    end
    local left,top=frame:GetLeft()*fit,frame:GetTop()*fit
    local x=math.max(pad-l*fit,math.min(width-pad-r*fit,left))
    local y=math.max(pad-b*fit,math.min(height-inset-pad-t*fit,top))
    if math.abs(x-left)>.01 or math.abs(y-top)>.01 then
        frame:ClearAllPoints()
        frame:SetPoint("TOPLEFT",UIParent,"TOPLEFT",x/fit,(y-height)/fit)
    end
end
if type(StaticPopup_Show)=="function" and type(StaticPopup_FindVisible)=="function" then
    hooksecurefunc("StaticPopup_Show",function(which)
        if which==displayConfirmation then F.FitWindow(StaticPopup_FindVisible(which)) end
    end)
end
local queued
local function queueFit()
    if queued then return end
    queued=true
    C_Timer.After(0,function()
        queued=nil
        for frame in pairs(tracked) do F.FitWindow(frame) end
    end)
end
local track=E.NPC.Track
function E.NPC:Track(frame)
    if not canFit(frame) then return end
    track(self,frame)
    if frame.GetParent and frame:GetParent()==UIParent and not tracked[frame] then
        tracked[frame]=true
        frame:HookScript("OnShow",queueFit)
    end
    queueFit()
end
local layout=E.NPC.LayoutPanel
function E.NPC:LayoutPanel(frame)
    if not canFit(frame) then return end
    layout(self,frame)
    if E.touchUI and frame:GetParent()==UIParent and
            not InCombatLockdown() and not userMoved(frame) then
        desiredScales[frame]=frame:GetEffectiveScale()/UIParent:GetEffectiveScale()
    end
    F.FitWindow(frame)
end
if type(UpdateUIPanelPositions)=="function" then hooksecurefunc("UpdateUIPanelPositions",queueFit) end
local events=CreateFrame("Frame")
events:RegisterEvent("PLAYER_REGEN_ENABLED")
events:SetScript("OnEvent",queueFit)
