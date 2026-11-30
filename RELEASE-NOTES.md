# WoW Imito 1.5.15

- New Forever installations open a prepared Battle.net launcher without running its installer. Battle.net continues to handle its own updates.
- Reload can recover an unfinished Battle.net installation. Existing launchers, saved accounts and installed games are preserved.
- Restored the 1.5.13 memory-mapping settings for classic clients using Mali + VirGL.
- Problem reports now distinguish failures to start or connect to the graphics check, helping diagnose failed driver checks.
- Forever now recognizes sustained low memory from the previous session even when Android does not report a low-memory kill, and reduces runtime memory use on the next launch.
- Forever ECO now uses the game's frame limiter to reduce unnecessary CPU waiting while keeping the selected FPS limit. Previous game settings are restored when ECO is turned off.
- Forever reports now retain the final recognized startup error even if the process closes its output immediately.
- Touch controls now recover through a verified alternative readback when Android repeatedly returns damaged UI state, addressing disappearing joystick, autorun and walk/run buttons.
- Improved VirGL handling of failed graphics allocations and transfers, and automatic graphics selection for affected Mali-G52 drivers.
- If a problem persists, send a fresh report from 1.5.15 immediately after it happens. Low FPS and freezes on some Mali-G52 devices remain under investigation.
