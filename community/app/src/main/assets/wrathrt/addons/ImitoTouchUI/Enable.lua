-- Only this optional addon requests the touch presentation. The shared input
-- addon keeps controller/keyboard transport alive when this addon is disabled.
if not WoWImito.Presentation:IsEnabled('ConsolePort') then
    WoWImito.TouchUIRequested = true
end
