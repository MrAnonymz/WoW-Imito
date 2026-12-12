-- Ordinary Graphics options, applied once. Aspect-fitted output with 85%
-- scene render scale; keep the interface at full output resolution.
local F = WoWImitoForever
local defaults = {
    textureFilteringMode = 0,
    gxMaxFrameLatency = 2,
    RenderScale = .85,
    ResampleQuality = 0,
}

-- Names and zero-based quality values come from Blizzard's native Graphics
-- settings. Use each option's minimum: preset 1 still selects Fair particles.
local qualityOptions = {
    "ShadowQuality", "LiquidDetail", "PBRLiquidDetail", "ParticleDensity", "SSAO",
    "DepthEffects", "ComputeEffects", "OutlineMode", "TextureResolution", "SpellDensity",
    "ProjectedTextures", "LightMode", "ViewDistance", "EnvironmentDetail", "GroundClutter",
}
local function setSupported(name, value)
    local ok, current = pcall(GetCVar, name)
    if ok and tonumber(current) and tonumber(current) ~= value then pcall(SetCVar, name, value) end
end

local function applyLowShadow(applied)
    -- The native Low index can retain shadowMode=2. Use the supported
    -- inexpensive renderer mode once, only while the player still selects Low.
    -- Existing higher shadow choices and subsequent player changes win.
    if not applied.shadowLowV1 then
        local ok, quality = pcall(GetCVar, "graphicsShadowQuality")
        if not applied.lowestV2 or (ok and tonumber(quality) == 0) then
            setSupported("shadowMode", 0)
        end
        applied.shadowLowV1 = true
    end
end

function F.ApplyLowDefaults(applied)
    if applied.lowestV2 then applyLowShadow(applied); return end
    for _, raid in ipairs({false, true}) do
        local prefix = raid and "raidGraphics" or "graphics"
        setSupported(prefix .. "Quality", 0)
        for _, suffix in ipairs(qualityOptions) do
            local name = prefix .. suffix
            -- Native option indices start at zero. Quality preset 1 can still
            -- choose Fair particles: use each option's minimum directly.
            setSupported(name, 0)
        end
    end
    for name, value in pairs({textureFilteringMode=0, ffxAntiAliasingMode=0, MSAAQuality=0,
            shadowrt=0, ResampleQuality=0, vsync=0, gxMaxFrameLatency=2,
            useHighResTextures=0, vrsValar=0, bloomUserMult=0, physicsLevel=0}) do setSupported(name, value) end
    applyLowShadow(applied)
    -- Keep the window/display resolution and Classic/Enhanced choice intact.
    -- This global migration runs once, including on pre-release installations.
    applied.lowHD = true
    applied.lowestV2 = true
end

function F.GraphicsDefaults(db)
    if type(ImitoForeverDefaults) ~= "table" then ImitoForeverDefaults = {} end
    -- Graphics are global. Do not reapply defaults when another character logs
    -- in. Migrate existing per-character markers without touching player CVars.
    if db.foreverPerformanceDefaults then ImitoForeverDefaults.performance = 1 end
    if db.foreverSDDefault then ImitoForeverDefaults.sd = true end
    if F.LowestDefaultsPrepared then
        ImitoForeverDefaults.performance = 1
        ImitoForeverDefaults.lowHD = true
        ImitoForeverDefaults.lowestV2 = true
    end
    return ImitoForeverDefaults
end

-- Use the same account option as Blizzard's Character Models dropdown. A
-- delayed/unavailable API must not stop touch UI initialization or mark an
-- unapplied default as saved. Never replace a later player-selected HD mode.
function F.ApplySDDefault(db)
    local applied = F.GraphicsDefaults(db)
    if applied.sd then return end
    local rules = C_GameRules
    local location = Enum and Enum.SdToggleUsageLocationUI
    if not rules or not location or type(rules.IsSDHDToggleEnabled) ~= "function"
        or type(rules.SetSDHDToggleValue) ~= "function"
        or type(rules.AccountHasSDEnabled) ~= "function" then return end
    local ok, enabled = pcall(rules.IsSDHDToggleEnabled)
    if not ok or not enabled then return end
    local read, selected = pcall(rules.AccountHasSDEnabled)
    if not read then return end
    if not selected then
        if not pcall(rules.SetSDHDToggleValue, true, location.OptionsMenu) then return end
        read, selected = pcall(rules.AccountHasSDEnabled)
    end
    if read and selected then
        db.foreverSDDefault = true
        applied.sd = true
    end
end

function F.ApplyPerformanceDefaults(db)
    local applied = F.GraphicsDefaults(db)
    local applyEcoDefaults = F.EcoEnabled and (not applied.performance or not applied.lowestV2)
    F.ApplyLowDefaults(applied)
    if not applied.performance then
        for name, value in pairs(defaults) do
            local ok, current = pcall(GetCVar, name)
            -- An updated client may remove or restrict an option. It must not
            -- prevent the touch interface from initializing.
            if ok and tonumber(current) and tonumber(current) ~= value then
                pcall(SetCVar, name, value)
            end
        end
        -- Native Options remains authoritative after this first application.
        -- No per-frame enforcement, FPS cap, SD/HD change or renderer restart.
        db.foreverPerformanceDefaults = 1
        applied.performance = 1
    end
    -- The app journals these ordinary CVars before launch and restores them
    -- after exit (also after a crash on the next launch). First-run Low defaults
    -- must not replace the temporary Eco scale. Never increase a player's lower
    -- scene scale; interface/display resolution and Classic/Enhanced stay intact.
    if applyEcoDefaults then
        local ok, current = pcall(GetCVar, "RenderScale")
        if ok and tonumber(current) then setSupported("RenderScale", math.min(tonumber(current), F.EcoSceneScale or .65)) end
        setSupported("useMaxFPSBk", 1)
        local good, background = pcall(GetCVar, "maxFPSBk")
        if good and tonumber(background) then
            setSupported("maxFPSBk", tonumber(background) > 0 and math.min(tonumber(background), 8) or 8)
        end
    end
end
