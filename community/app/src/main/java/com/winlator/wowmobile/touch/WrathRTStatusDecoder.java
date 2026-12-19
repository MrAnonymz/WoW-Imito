package com.winlator.wowmobile.touch;

import static com.winlator.wowmobile.touch.WrathRTTouchContract.*;

/** Pure Java decoder. Nine cells encode RGB bits rather than fragile exact colour bytes. */
public final class WrathRTStatusDecoder {
    static final int BAD_SIGNATURE = 3;
    private int lastHeartbeat = -1, observations;
    private long heartbeatAt;
    private int touchScalePercent=100, actionBank=1;
    private boolean touchPreview, fourWayMovement, walkControl, cachedWalkControl;
    private boolean layoutEditing, layoutHeaderSeen, expandedSpells, cachedExpandedSpells;
    private boolean xpControl, cachedXpControl;
    private boolean sheathControl, cachedSheathControl;
    private boolean mapControl, cachedMapControl;
    private int layoutRevision, receivedControls;
    private float[][] pendingControls, controlPositions;
    private float[][] cachedControls;
    private boolean tutorialActive;
    private float[] tutorialRect;
    private int cachedRevision, cachedScale;
    private long cachedAt;
    private WrathRTGameState state = WrathRTGameState.UNKNOWN;
    private int diagnosticReason;
    private final int[] baseCells=new int[BASE_CELLS], legacyCells=new int[STRIP_CELLS], batchCells=new int[BATCH_STRIP_CELLS];
    private boolean batchMode;
    private int batchEpoch=-1, batchGeneration=-1, retiredEpochIndex;
    private final int[] retiredEpochs={-1,-1,-1,-1};
    private long lastBatchAt=-1;
    private final int[] verifiedHeader=new int[64];
    private final NativeBarPages nativeBar = new NativeBarPages();
    private boolean worldCarrier;
    boolean hasWorldCarrier() { return worldCarrier; }
    public int diagnosticReason() { return diagnosticReason; }
    public WrathRTGameState observe(int[] rgb, long now) {
        return observe(rgb, null, now);
    }
    private boolean repeatsWorldLayout(int[] c,long now) {
        // Keep the existing state through a short damaged tail only. Neither
        // its input coordinates nor its watchdog timestamp may come from it.
        // Native HUD zones require a valid CRC because the underlying HUD can move.
        if (c.length!=BATCH_STRIP_CELLS || !batchMode || !state.world() || state.nativeMovementMode ||
                now<lastBatchAt || now-lastBatchAt>600 || !state.fresh(now)) return false;
        boolean base=checkedBase(c,0);
        boolean duplicate=hasDuplicateBase(c);
        if (!base && !duplicate) return false;
        // A genuine window, controller or world transition on either checked
        // copy revokes play input, even if another part of the row tore.
        for(int i=2;i<=5;i++) {
            if ((base && c[i]!=verifiedHeader[i]) || (duplicate && c[52+i]!=verifiedHeader[i])) return false;
        }
        // A menu, text editor or loot panel can move independently of the HUD.
        if (state.interfaceOpen() || state.editorRect!=null || state.menuRect!=null || state.lootRect!=null) {
            for(int i=9;i<=22;i++) if(c[i]!=verifiedHeader[i]) return false;
        }
        // The last three rectangle digits encode height. A real rectangle
        // becoming visible or changing bounds must revoke the old hitbox.
        if(value(c,61,3)!=0 || value(verifiedHeader,61,3)!=0) {
            for(int i=52;i<64;i++) if(c[i]!=verifiedHeader[i]) return false;
        }
        // These are the previously CRC-verified protocol, epoch, layout
        // revision/generation, scale, preview flags and action bank.
        for(int i=23;i<50;i++) {
            if(i!=35 && i!=36 && c[i]!=verifiedHeader[i]) return false;
        }
        return true;
    }
    private static boolean checkedBase(int[] c,int offset) {
        if(c[offset]!=MAGIC_FIRST || c[offset+1]!=MAGIC_SECOND ||
                c[offset+2]<MODE_NATIVE_MOVEMENT || c[offset+2]>MODE_LEGACY_BINDING) return false;
        int sum=BASE_CHECKSUM;
        for(int i=2;i<=7;i++){int symbol=c[offset+i];if(symbol<0)return false;sum^=symbol;}
        return c[offset+8]==sum;
    }
    private static boolean hasDuplicateBase(int[] c) {
        return c.length==BATCH_STRIP_CELLS && c[61]==0 && c[62]==0 && c[63]==0 && checkedBase(c,52);
    }
    // Both candidates, when present, come from the same captured row.
    WrathRTGameState observe(int[] rgb, int[] spatial, long now) {
        return decode(rgb,spatial,now,false);
    }
    WrathRTGameState observeRendered(int[] rgb,int[] spatial,long now) {
        return decode(rgb,spatial,now,true);
    }
    private WrathRTGameState decode(int[] rgb,int[] spatial,long now,boolean rendered) {
        diagnosticReason=0;
        worldCarrier=false;
        if (rgb == null || (rgb.length != BASE_CELLS && rgb.length != STRIP_CELLS && rgb.length != BATCH_STRIP_CELLS)) return reset(1);
        int[] cells = rgb.length==BASE_CELLS?baseCells:rgb.length==STRIP_CELLS?legacyCells:batchCells;
        decodeColors(rgb, cells);
        boolean intact=intactBatch(cells);
        if (spatial != null && !intact) {
            decodeColors(spatial, cells);
            // Legacy packets and unrecoverable rows retain their original decode.
            intact=intactBatch(cells);
            if (!intact) decodeColors(rgb, cells);
        }
        // A checked addon signature exists only after the game has loaded.
        // A torn layout on that surface cannot be an account or password dialog.
        worldCarrier=(checkedBase(cells,0) && (cells[3]&WORLD)!=0) ||
                (hasDuplicateBase(cells) && (cells[55]&WORLD)!=0);
        if (rendered && !intact) {
            // Recover the complete packet only when its original full CRC
            // agrees. A conflicting valid base can represent an opening UI.
            if (!checkedBase(cells,0) && hasDuplicateBase(cells)) {
                System.arraycopy(cells,52,cells,0,BASE_CELLS);
                intact=intactBatch(cells);
            }
            if(!intact && repeatsWorldLayout(cells,now)) {
                diagnosticReason=9;
                return state;
            }
        }
        for (int i=0; i<BASE_CELLS; i++) if (cells[i]<0) return reset(2);
        if (cells[0] != MAGIC_FIRST || cells[1] != MAGIC_SECOND || cells[2] < MODE_NATIVE_MOVEMENT || cells[2] > MODE_LEGACY_BINDING) return reset(BAD_SIGNATURE);
        int checksum = BASE_CHECKSUM;
        for (int i = 2; i <= 7; i++) checksum ^= cells[i];
        if (checksum != cells[8]) return reset(4);
        int flags = cells[3] | (cells[4] << 3) | (cells[5] << 6);
        boolean nativeMovementMode = cells[2] == MODE_NATIVE_MOVEMENT;
        if (nativeMovementMode && (!intact || cells[26] != BATCH_VERSION)) return reset(8);
        // These bits carry zone visibility only in the native movement mode.
        boolean nativeStick = nativeMovementMode && (flags & NATIVE_STICK_FLAG) != 0;
        boolean nativeCamera = nativeMovementMode && (flags & NATIVE_CAMERA_FLAG) != 0;
        if (nativeMovementMode) flags &= ~(NATIVE_STICK_FLAG | NATIVE_CAMERA_FLAG);
        if((flags & WrathRTGameState.WORLD)==0)cachedControls=null;
        if (cells[2] == MODE_CONTROLLER || cells[2] == MODE_CONTROLLER_RING) flags |= WrathRTGameState.CONSOLE_PORT;
        if (cells[2] == MODE_LEGACY_CONTROLLER || cells[2] == MODE_LEGACY_BINDING)
            flags |= WrathRTGameState.CONSOLE_PORT | WrathRTGameState.LEGACY_CONTROLLER;
        if (cells[2] == MODE_LEGACY_BINDING) {
            if ((flags & (WORLD | UI | MENU | CHAT | TEXT_FOCUS | MAP)) != (WORLD | UI)) return reset(5);
            flags |= BINDING_CAPTURE;
        }
        if (cells[2] == MODE_CONTROLLER_RING) flags |= WrathRTGameState.CONTROLLER_RING;
        if (cells[2] == MODE_INVENTORY || cells[2] == MODE_LOOT) {
            if ((flags & (WrathRTGameState.WORLD | WrathRTGameState.UI)) !=
                    (WrathRTGameState.WORLD | WrathRTGameState.UI) ||
                    (flags & (WrathRTGameState.MENU | WrathRTGameState.CHAT |
                    WrathRTGameState.TEXT_FOCUS | WrathRTGameState.MAP)) != 0) return reset(5);
            flags |= WrathRTGameState.INVENTORY;
        }
        if ((flags & WrathRTGameState.MAP) != 0 &&
                (flags & (WrathRTGameState.WORLD | WrathRTGameState.UI)) !=
                        (WrathRTGameState.WORLD | WrathRTGameState.UI)) return reset(5);
        int heartbeat = cells[6] | (cells[7] << 3);
        if (heartbeat != lastHeartbeat) {
            if (lastHeartbeat >= 0 && now - heartbeatAt > WrathRTGameState.MAX_HEARTBEAT_AGE_MS)
                observations = 0;
            observations++;
            heartbeatAt = now;
            lastHeartbeat = heartbeat;
        }
        if (now < heartbeatAt || now - heartbeatAt > WrathRTGameState.MAX_HEARTBEAT_AGE_MS) return reset(6);
        boolean batchMarker=cells.length==BATCH_STRIP_CELLS && cells[23]==2 && cells[24]==5 && cells[25]==3;
        boolean batch=batchMode || batchMarker;
        if(batch) {
            // Once a tail was confirmed, corruption cannot silently fall back
            // to legacy geometry from an unrelated extension/cached revision.
            if(!intact || !validBatch(cells,heartbeat,now))return reset(8);
            batchMode=true;
            if(value(cells,27,8)!=batchEpoch)observations=1;
        }
        float[] rect = extensionRect(cells);
        int kind = cells.length >= STRIP_CELLS ? cells[9] : 0;
        boolean editor = (kind == EXT_EDITOR || kind == EXT_MULTILINE) && (flags & WrathRTGameState.TEXT_FOCUS) != 0;
        boolean menuBoundsSupported=batch && cells[26]>=2;
        boolean menuBounds=menuBoundsSupported && (flags & WrathRTGameState.MENU)!=0 && kind==EXT_BATTERY;
        boolean loot = cells[2] == MODE_LOOT;
        state = new WrathRTGameState(observations >= 2, flags, heartbeat, heartbeatAt,
                kind == EXT_BATTERY && !menuBounds && !loot ? rect : null, editor ? rect : null,
                editor && kind == EXT_MULTILINE, nativeMovementMode, nativeStick, nativeCamera);
        state.lootWindow=loot;
        state.lootRect=loot && batch && kind == EXT_BATTERY ? rect : null;
        state.menuRectSupported=menuBoundsSupported;
        state.menuRect=menuBounds?rect:null;
        if (!state.valid) diagnosticReason=7;
        if (cells.length >= STRIP_CELLS && ((!batch && (kind == EXT_LAYOUT || kind == EXT_CONTROL)) || kind == EXT_DIAGNOSTIC_FIRST || kind == EXT_DIAGNOSTIC_SECOND)) {
            int sum=EXTENSION_CHECKSUM; boolean valid=true;
            for(int i=9;i<22;i++) {if(cells[i]<0)valid=false;sum^=cells[i];}
            if(valid && sum==cells[22]) {
                int[] values=new int[4];
                for(int i=0;i<4;i++)values[i]=cells[10+i*3]|(cells[11+i*3]<<3)|(cells[12+i*3]<<6);
                if(kind==EXT_LAYOUT) {
                    int preview=values[2]&PREVIEW_MASK;
                    boolean expanded=(values[2]&HEADER_EXPANDED)!=0, walk=(values[2]&HEADER_WALK)!=0, xp=(values[2]&HEADER_XP)!=0,
                            sheath=(values[2]&HEADER_SHEATH)!=0, map=(values[2]&HEADER_MAP)!=0;
                    if(values[0]>=50&&values[0]<=125&&values[1]>=1&&values[1]<=3&&(values[2]<=VALUE_MAX && preview<=PREVIEW_LAYOUT)) {
                        tutorialActive=(values[2]&HEADER_TUTORIAL)!=0;
                        if(!tutorialActive)tutorialRect=null;
                        touchScalePercent=values[0];actionBank=values[1];state.layoutPacket=true;
                        layoutHeaderSeen=true;
                        fourWayMovement=(values[2]&HEADER_FOUR_WAY)!=0;
                        touchPreview=preview!=PREVIEW_NONE;layoutEditing=preview==PREVIEW_LAYOUT;
                        boolean changed=expandedSpells!=expanded || walkControl!=walk || xpControl!=xp || sheathControl!=sheath || mapControl!=map;
                        expandedSpells=expanded;walkControl=walk;xpControl=xp;sheathControl=sheath;mapControl=map;
                        if(layoutRevision!=values[3] || changed) {
                            layoutRevision=values[3];receivedControls=0;
                            // A lost strip sample must release input immediately,
                            // but need not discard an entire confirmed layout.
                            // Reuse requires a fresh, matching header; never bridge
                            // a changed revision/scale, logout, or long loading gap.
                            boolean reuse=layoutRevision!=0 && cachedControls!=null &&
                                    cachedRevision==layoutRevision && cachedScale==values[0] && cachedExpandedSpells==expanded && cachedWalkControl==walk && cachedXpControl==xp && cachedSheathControl==sheath && cachedMapControl==map &&
                                    now>=cachedAt && now-cachedAt<=1000;
                            controlPositions=reuse?cachedControls:null;
                            pendingControls=layoutRevision==0||reuse?null:new float[WrathRTTouchLayout.CONTROL_SLOTS][];
                            if(!reuse)cachedControls=null;
                        }
                    }
                } else if(kind==EXT_CONTROL) {
                    int id=(values[0]&(CONTROL_ID_RADIX-1))-1, size=values[0]>>6;
                    if(pendingControls!=null && values[1]==layoutRevision && id>=0 &&
                            size<WrathRTTouchContract.scaleCount() && activeControl(id+1,expandedSpells,walkControl,xpControl,sheathControl,mapControl)) {
                        float x=values[2]/(float)VALUE_MAX,y=values[3]/(float)VALUE_MAX,scale=WrathRTTouchContract.controlScale(size);
                        float[] confirmed=pendingControls[id];
                        if(confirmed==null)receivedControls++;
                        // A repeated record in this pending revision is still the
                        // same confirmed control, not a new geometry transition.
                        if(confirmed==null || confirmed[0]!=x || confirmed[1]!=y || confirmed[2]!=scale)
                            pendingControls[id]=new float[]{x,y,scale};
                        if(receivedControls==((expandedSpells?WrathRTTouchLayout.EXPANDED_CONTROL_COUNT:BASE_CONTROL_COUNT)+(walkControl?1:0)+(xpControl?1:0)+(sheathControl?1:0)+(mapControl?1:0))) {controlPositions=pendingControls;pendingControls=null;}
                        else publishPartialControls();
                    }
                    state.layoutPacket=true;
                } else {state.diagnosticKind=kind;state.diagnosticValues=values;}
            }
        }
        if(batch) {
            applyBatch(cells,now);
            boolean eligible = cells[26] >= 2 && cells[2] == MODE_TOUCH && !tutorialActive && !layoutEditing &&
                    (flags & (WORLD | UI | MENU | CHAT | TEXT_FOCUS | MAP)) == WORLD;
            WrathRTGameState.NativeActionBar geometry = nativeBar.observe(cells, batchEpoch, heartbeat, now, eligible);
            if (state.valid) state.nativeActionBar = geometry;
        }
        state.touchScalePercent=touchScalePercent;state.actionBank=actionBank;
        if((flags & WrathRTGameState.WORLD)==0 || (flags & WrathRTGameState.CONSOLE_PORT)!=0) {tutorialActive=false;tutorialRect=null;}
        if(!batch && tutorialActive && kind==EXT_TUTORIAL && rect!=null)tutorialRect=rect;
        state.tutorialActive=tutorialActive;state.tutorialRect=tutorialActive?tutorialRect:null;
        state.touchPreview=touchPreview&&state.has(WrathRTGameState.UI)&&!state.has(WrathRTGameState.CONSOLE_PORT);
        state.layoutEditing=layoutEditing;
        state.expandedSpells=expandedSpells;
        state.fourWayMovement=fourWayMovement;state.walkControl=walkControl;state.sheathControl=sheathControl;state.mapControl=mapControl;
        boolean guideReady=!batch || !tutorialActive || tutorialRect!=null;
        state.controlsReady=guideReady && (layoutHeaderSeen || cells.length==BASE_CELLS) && ((!batch && layoutRevision==0) || (controlPositions!=null && pendingControls==null));
        state.controlPositions=guideReady?controlPositions:null;
        state.movementReady=state.controlsReady || (state.controlPositions!=null &&
                (state.hasControlPosition(ID_STICK) || state.hasControlPosition(ID_AUTORUN) ||
                        (walkControl && state.hasControlPosition(ID_WALK))));
        if(batch)state.stripCells=BATCH_STRIP_CELLS;
        if(layoutEditing) cachedControls=null;
        if(controlPositions!=null && pendingControls==null && state.world() && !layoutEditing) {
            cachedControls=controlPositions;cachedRevision=layoutRevision;
            cachedScale=touchScalePercent;cachedAt=now;cachedExpandedSpells=expandedSpells;cachedWalkControl=walkControl;cachedXpControl=xpControl;cachedSheathControl=sheathControl;cachedMapControl=mapControl;
        }
        return state;
    }
    private static int value(int[] c,int start,int digits) {
        int result=0;
        for(int i=0;i<digits;i++)result|=c[start+i]<<(i*3);
        return result;
    }
    private static boolean activeControl(int id,boolean expanded,boolean walk,boolean xp,boolean sheath,boolean map) {
        return id>=1 && (id<=BASE_CONTROL_COUNT || (xp && id==ID_XP) ||
                (expanded && id>=ID_EXTRA_FIRST && id<=ID_EXTRA_LAST) || (walk && id==ID_WALK) || (sheath && id==ID_SHEATH) || (map && id==ID_MAP));
    }
    private static void decodeColors(int[] rgb, int[] cells) {
        for (int i=0; i<cells.length; i++) cells[i]=colorSymbol(rgb[i]);
    }
    static int colorSymbol(int rgb) {
        int r=bit((rgb>>16)&255), g=bit((rgb>>8)&255), b=bit(rgb&255);
        return (r<0 || g<0 || b<0) ? -1 : r | (g<<1) | (b<<2);
    }
    private static boolean intactBatch(int[] c) {
        if(c.length!=BATCH_STRIP_CELLS || c[23]!=2 || c[24]!=5 || c[25]!=3 ||
                (c[26]!=1 && c[26]!=BATCH_VERSION) || c[BATCH_STRIP_CELLS-2]!=6 || c[BATCH_STRIP_CELLS-1]!=1)return false;
        for(int cell:c)if(cell<0 || cell>=CELL_RADIX)return false;
        int crc=65535;
        for(int i=0;i<BATCH_CRC_START;i++) {
            crc^=c[i]<<8;
            for(int bit=0;bit<8;bit++)crc=((crc&32768)!=0?(crc<<1)^0x1021:crc<<1)&65535;
        }
        return value(c,BATCH_CRC_START,6)==crc;
    }
    private boolean validBatch(int[] c,int heartbeat,long now) {
        if(now<lastBatchAt || value(c,35,2)!=heartbeat)return false;
        int epoch=value(c,27,8);
        if(epoch!=batchEpoch)for(int retired:retiredEpochs)if(epoch==retired)return false;
        int scale=value(c,43,3),header=value(c,46,3),count=value(c,50,2),generation=value(c,40,3);
        if(scale<50 || scale>125 || header>VALUE_MAX || (header&PREVIEW_MASK)>PREVIEW_LAYOUT ||
                c[49]<1 || c[49]>3 || generation==0 || count>BATCH_CONTROLS)return false;
        boolean expanded=(header&HEADER_EXPANDED)!=0,walk=(header&HEADER_WALK)!=0,xp=(header&HEADER_XP)!=0,sheath=(header&HEADER_SHEATH)!=0,map=(header&HEADER_MAP)!=0;
        // At most one generation can be published per rendered update. While
        // the previous observation is fresh, modular backwards generations are
        // stale frames, including at the 511 -> 1 wrap. After a long gap the
        // existing two-heartbeat gate and a new staging snapshot apply instead.
        if(epoch==batchEpoch && batchGeneration>0 && now-lastBatchAt<=WrathRTGameState.MAX_HEARTBEAT_AGE_MS &&
                (generation-batchGeneration+511)%511>255)return false;
        long seen=0;
        for(int i=0;i<BATCH_CONTROLS;i++) {
            int offset=BATCH_RECORD_START+i*BATCH_RECORD_CELLS,packed=value(c,offset,3),id=packed&(CONTROL_ID_RADIX-1);
            if(i>=count) {for(int j=0;j<BATCH_RECORD_CELLS;j++)if(c[offset+j]!=0)return false;continue;}
            if(!activeControl(id,expanded,walk,xp,sheath,map) || packed/CONTROL_ID_RADIX>=WrathRTTouchContract.scaleCount() || (seen&(1L<<(id-1)))!=0)return false;
            seen|=1L<<(id-1);
            // Within an unchanged generation a repeated ID must be identical.
            // Reject the whole packet before publishing even its first record.
            if(epoch==batchEpoch && value(c,40,3)==batchGeneration && layoutRevision==value(c,37,3) &&
                    touchScalePercent==scale && expandedSpells==expanded && walkControl==walk && xpControl==xp && sheathControl==sheath && mapControl==map) {
                float[] old=pendingControls!=null?pendingControls[id-1]:controlPositions!=null?controlPositions[id-1]:null;
                if(old!=null && (old[0]!=value(c,offset+3,3)/(float)VALUE_MAX || old[1]!=value(c,offset+6,3)/(float)VALUE_MAX ||
                        old[2]!=WrathRTTouchContract.controlScale(packed/CONTROL_ID_RADIX)))return false;
            }
        }
        return true;
    }
    private void applyBatch(int[] c,long now) {
        System.arraycopy(c,0,verifiedHeader,0,verifiedHeader.length);
        int epoch=value(c,27,8),revision=value(c,37,3),generation=value(c,40,3);
        int scale=value(c,43,3),header=value(c,46,3),count=value(c,50,2);
        boolean expanded=(header&HEADER_EXPANDED)!=0,walk=(header&HEADER_WALK)!=0,xp=(header&HEADER_XP)!=0,sheath=(header&HEADER_SHEATH)!=0,map=(header&HEADER_MAP)!=0;
        boolean changed=epoch!=batchEpoch || generation!=batchGeneration || revision!=layoutRevision ||
                scale!=touchScalePercent || expanded!=expandedSpells || walk!=walkControl || xp!=xpControl || sheath!=sheathControl || map!=mapControl || !layoutHeaderSeen ||
                now-lastBatchAt>WrathRTGameState.MAX_HEARTBEAT_AGE_MS;
        boolean reuse=changed && count>0 && cachedControls!=null && epoch==batchEpoch && generation==batchGeneration &&
                revision==cachedRevision && scale==cachedScale && expanded==cachedExpandedSpells &&
                walk==cachedWalkControl && xp==cachedXpControl && sheath==cachedSheathControl && map==cachedMapControl &&
                (state.flags & WORLD)!=0 && (header&PREVIEW_MASK)!=PREVIEW_LAYOUT &&
                now>=cachedAt && now-cachedAt<=WrathRTGameState.MAX_HEARTBEAT_AGE_MS &&
                matchesCachedBatchRecords(c,count);
        if(epoch!=batchEpoch) {
            if(batchEpoch>=0) {retiredEpochs[retiredEpochIndex]=batchEpoch;retiredEpochIndex=(retiredEpochIndex+1)%retiredEpochs.length;}
            batchEpoch=epoch;
        }
        if(changed || (count==0 && (pendingControls==null || receivedControls!=0 || controlPositions!=null))) {
            pendingControls=reuse?null:new float[CONTROL_SLOTS][];
            controlPositions=reuse?cachedControls:null;
            receivedControls=0;
            if(!reuse)cachedControls=null;
        }
        batchGeneration=generation;layoutRevision=revision;touchScalePercent=scale;
        expandedSpells=expanded;walkControl=walk;xpControl=xp;sheathControl=sheath;mapControl=map;layoutHeaderSeen=true;
        actionBank=c[49];fourWayMovement=(header&HEADER_FOUR_WAY)!=0;
        int preview=header&PREVIEW_MASK;touchPreview=preview!=PREVIEW_NONE;layoutEditing=preview==PREVIEW_LAYOUT;
        tutorialActive=(header&HEADER_TUTORIAL)!=0;tutorialRect=null;
        // The same four checked cells describe the guide while it is open.
        // Vanilla uses the otherwise empty rectangle for its native crafting row.
        boolean crafting = !tutorialActive && !layoutEditing && state.world() && state.has(UI) &&
                !state.has(MENU | CHAT | MAP | WrathRTGameState.CONSOLE_PORT | BINDING_CAPTURE);
        if (tutorialActive || crafting) {
            float x=value(c,52,3)/(float)RECT_DENOMINATOR,y=value(c,55,3)/(float)RECT_DENOMINATOR;
            float w=value(c,58,3)/(float)RECT_DENOMINATOR,h=value(c,61,3)/(float)RECT_DENOMINATOR;
            if (w>0 && h>0 && x+w<=1.01f && y+h<=1.01f) {
                if (tutorialActive) tutorialRect=new float[]{x,y,w,h};
                else state.craftingRect=new float[]{x,y,w,h};
            }
        }
        if(pendingControls!=null) {
            for(int i=0;i<count;i++) {
                int offset=BATCH_RECORD_START+i*BATCH_RECORD_CELLS,packed=value(c,offset,3),id=(packed&(CONTROL_ID_RADIX-1))-1;
                if(pendingControls[id]==null) {
                    pendingControls[id]=new float[]{value(c,offset+3,3)/(float)VALUE_MAX,value(c,offset+6,3)/(float)VALUE_MAX,
                            WrathRTTouchContract.controlScale(packed/CONTROL_ID_RADIX)};
                    receivedControls++;
                }
            }
            int required=(expanded?EXPANDED_CONTROL_COUNT:BASE_CONTROL_COUNT)+(walk?1:0)+(xp?1:0)+(sheath?1:0)+(map?1:0);
            if(receivedControls==required) {controlPositions=pendingControls;pendingControls=null;}
            else publishPartialControls();
        }
        state.layoutPacket=true;lastBatchAt=now;
    }

    /** A freshly checked V11 packet can reuse geometry but never the old input state. */
    private boolean matchesCachedBatchRecords(int[] cells, int count) {
        for(int i=0;i<count;i++) {
            int offset=BATCH_RECORD_START+i*BATCH_RECORD_CELLS;
            int packed=value(cells,offset,3);
            float[] position=cachedControls[(packed&(CONTROL_ID_RADIX-1))-1];
            if(position==null || position[0]!=value(cells,offset+3,3)/(float)VALUE_MAX ||
                    position[1]!=value(cells,offset+6,3)/(float)VALUE_MAX ||
                    position[2]!=WrathRTTouchContract.controlScale(packed/CONTROL_ID_RADIX)) return false;
        }
        return true;
    }
    // These controls can be used independently while spell and item slots are still arriving.
    private static final int[] PARTIAL_IDS = {10, 11, ID_STICK, ID_AUTORUN, ID_WALK, ID_SHEATH, ID_MAP};

    private void publishPartialControls() {
        for (int id : PARTIAL_IDS) {
            int index = id - 1;
            if (pendingControls[index] == (controlPositions == null ? null : controlPositions[index])) continue;
            float[][] positions = new float[CONTROL_SLOTS][];
            for (int known : PARTIAL_IDS) positions[known - 1] = pendingControls[known - 1];
            controlPositions = positions;
            return;
        }
    }
    public WrathRTGameState current(long now) {
        return state.fresh(now) ? state : WrathRTGameState.UNKNOWN;
    }
    private WrathRTGameState reset(int reason) {
        diagnosticReason=reason;
        touchPreview=false;fourWayMovement=false;walkControl=false;xpControl=false;sheathControl=false;mapControl=false;
        tutorialActive=false;tutorialRect=null;
        layoutEditing=false;layoutHeaderSeen=false;expandedSpells=false;layoutRevision=0;receivedControls=0;
        pendingControls=null;controlPositions=null;
        lastHeartbeat = -1;
        observations = 0;
        nativeBar.reset();
        state = WrathRTGameState.UNKNOWN;
        return state;
    }

    /** Optional pages in the batch extension when the tutorial is inactive. */
    private static final class NativeBarPages {
        private int epoch = -1, heartbeat = -1, revision = -1;
        private long frameAt, revisionAt, centersAt, buttonsAt;
        private int firstX, centerY, lastX, width, height, visible;
        private WrathRTGameState.NativeActionBar geometry;

        WrathRTGameState.NativeActionBar observe(int[] cells, int nextEpoch, int nextHeartbeat, long now, boolean eligible) {
            if (epoch != nextEpoch) {
                reset();
                epoch = nextEpoch;
            }
            int step = (nextHeartbeat - heartbeat + HEARTBEAT_MODULUS) % HEARTBEAT_MODULUS;
            boolean forward = heartbeat < 0 || step > 0 && step <= HEARTBEAT_MODULUS / 2;
            if (!forward && step != 0 && now - frameAt <= WrathRTGameState.MAX_HEARTBEAT_AGE_MS)
                return eligible ? geometry : null;
            if (!forward && step != 0) {
                reset();
                epoch = nextEpoch;
                forward = true;
            }
            if (forward) {
                heartbeat = nextHeartbeat;
                frameAt = now;
            }
            if (!eligible) {
                clear();
                revision = -1;
                return null;
            }
            if (cells[9] != EXT_TUTORIAL) return geometry;
            int checksum = EXTENSION_CHECKSUM;
            for (int i = 9; i < 22; i++) checksum ^= cells[i];
            if (checksum != cells[22]) return geometry;
            int marker = value(cells, 10, 3);
            if (marker == 511 && value(cells, 13, 9) == 0) {
                clear();
                revision = -1;
                return null;
            }
            boolean centers = marker >= 128 && marker < 255;
            if (!centers && (marker < 256 || marker >= 383)) return geometry;
            int nextRevision = marker - (centers ? 128 : 256);
            if (nextRevision != revision) {
                if (revision >= 0 && now - revisionAt <= WrathRTGameState.MAX_HEARTBEAT_AGE_MS &&
                        (nextRevision - revision + 127) % 127 > 63) return geometry;
                clear();
                revision = nextRevision;
                revisionAt = now;
            }
            // A repaint may revoke the old row, but cannot supply another page.
            if (!forward) return geometry;
            revisionAt = now;
            if (centers) {
                firstX = value(cells, 13, 3);
                centerY = value(cells, 16, 3);
                lastX = value(cells, 19, 3);
                centersAt = now;
            } else {
                int packed = value(cells, 13, 9);
                width = packed & 255;
                height = (packed >> 8) & 127;
                visible = packed >> 15;
                buttonsAt = now;
            }
            long oldest = Math.min(centersAt, buttonsAt);
            if (oldest >= 0 && now - oldest <= WrathRTGameState.MAX_HEARTBEAT_AGE_MS &&
                    width > 4 && height > 4 && visible != 0 && lastX - firstX > 11 * width &&
                    firstX * 2 >= width && lastX * 2 + width <= 2 * RECT_DENOMINATOR &&
                    centerY * 2 >= height && centerY * 2 + height <= 2 * RECT_DENOMINATOR) {
                geometry = new WrathRTGameState.NativeActionBar(firstX, centerY, lastX, width, height, visible,
                        oldest + WrathRTGameState.MAX_HEARTBEAT_AGE_MS);
            } else geometry = null;
            return geometry;
        }

        void reset() {
            epoch = heartbeat = revision = -1;
            clear();
        }

        private void clear() {
            centersAt = buttonsAt = -1;
            geometry = null;
        }
    }
    private static int bit(int channel) {
        return channel <= 63 ? 0 : channel >= 192 ? 1 : -1;
    }
    private static float[] extensionRect(int[] cells) {
        if (cells.length < STRIP_CELLS || (cells[9] != EXT_TUTORIAL && (cells[9] < EXT_BATTERY || cells[9] > EXT_MULTILINE))) return null;
        int checksum = EXTENSION_CHECKSUM;
        for (int i = 9; i < 22; i++) {
            if (cells[i] < 0) return null;
            checksum ^= cells[i];
        }
        if (checksum != cells[22]) return null;
        float[] rect = new float[4];
        int index = 10;
        for (int i = 0; i < 4; i++) {
            int value = 0, digits = 3;
            for (int digit = 0; digit < digits; digit++) value |= cells[index++] << (3 * digit);
            rect[i] = value / (float)RECT_DENOMINATOR;
        }
        if (rect[2] <= 0 || rect[3] <= 0 || rect[0] + rect[2] > 1.01f || rect[1] + rect[3] > 1.01f)
            return null;
        return rect;
    }
}
