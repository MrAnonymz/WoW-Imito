package com.winlator.wowmobile.touch;

import static com.winlator.wowmobile.touch.WrathRTTouchContract.*;

/** Corner-anchored control groups. Size, spacing and edge margins scale together. */
public final class WrathRTControlGeometry {
    public final float x, y;
    public final float uiScale;
    public final float[][] positions;
    private final int actionCount;
    public WrathRTControlGeometry(float width, float height) {
        this(width,height,1);
    }
    public WrathRTControlGeometry(float width, float height,float uiScale) {
        this(width,height,uiScale,null);
    }
    public WrathRTControlGeometry(float width,float height,float uiScale,float[][] positions) {
        this(width,height,uiScale,positions,true);
    }
    public WrathRTControlGeometry(float width,float height,float uiScale,float[][] positions,boolean expandedSpells) {
        float sx = width / WrathRTTouchLayout.WIDTH, sy = height / WrathRTTouchLayout.HEIGHT;
        if (!(sx > 0 && sy > 0) || !Float.isFinite(sx) || !Float.isFinite(sy))
            throw new IllegalArgumentException("Invalid viewport");
        float scale = Math.min(sx, sy);
        this.uiScale=Float.isFinite(uiScale)?Math.max(.5f,Math.min(1.25f,uiScale)):1;
        x = scale / sx * this.uiScale; y = scale / sy * this.uiScale;
        this.positions=positions;
        actionCount=expandedSpells?WrathRTTouchLayout.ACTION_COUNT:WrathRTTouchLayout.BASE_ACTION_COUNT;
    }
    private int control(float cx,float cy) {
        for(int i=0;i<actionCount;i++) if(Math.abs(cx-WrathRTTouchLayout.actionX(i))<.02f && Math.abs(cy-WrathRTTouchLayout.actionY(i))<.02f)return WrathRTTouchLayout.actionControlIndex(i);
        if(cx==1614 && cy==510)return 9;
        if(cx==1614 && cy==620)return 10;
        if(cx==CONTROL_12_X && cy==CONTROL_12_Y)return 11;
        if(cx==CONTROL_13_X && cy==CONTROL_13_Y)return 12;
        if(cx==CONTROL_14_X && cy==CONTROL_14_Y)return 13;
        if(cx==CONTROL_15_X && cy==CONTROL_15_Y)return 14;
        if(cx==CONTROL_16_X && cy==CONTROL_16_Y)return 15;
        if(cx==CONTROL_17_X && cy==CONTROL_17_Y)return 16;
        if(cx==CONTROL_18_X && cy==CONTROL_18_Y)return 17;
        if(cx==WrathRTTouchLayout.WALK_X && cy==WrathRTTouchLayout.WALK_Y)return 30;
        if(cx==WrathRTTouchLayout.SHEATH_X && cy==WrathRTTouchLayout.SHEATH_Y)return WrathRTTouchContract.ID_SHEATH-1;
        if(cx==WrathRTTouchLayout.MAP_X && cy==WrathRTTouchLayout.MAP_Y)return WrathRTTouchContract.ID_MAP-1;
        return -1;
    }
    public float centerX(float cx,float cy) {
        int id=positions==null?-1:control(cx,cy);
        return id<0||id>=positions.length||positions[id]==null?
                centerX(cx):positions[id][0]*WrathRTTouchLayout.WIDTH;
    }
    public float centerY(float cx,float cy) {
        int id=positions==null?-1:control(cx,cy);
        return id<0||id>=positions.length||positions[id]==null?
                centerY(cy):positions[id][1]*WrathRTTouchLayout.HEIGHT;
    }
    public float stickCenterX(){return positions==null||positions[16]==null?WrathRTTouchLayout.STICK_X*x/uiScale:positions[16][0]*WrathRTTouchLayout.WIDTH;}
    public float stickCenterY(){return positions==null||positions[16]==null?WrathRTTouchLayout.HEIGHT+(WrathRTTouchLayout.STICK_Y-WrathRTTouchLayout.HEIGHT)*y/uiScale:positions[16][1]*WrathRTTouchLayout.HEIGHT;}
    public float centerX(float cx){float edge=cx>WrathRTTouchLayout.WIDTH/2?WrathRTTouchLayout.WIDTH:0;return edge+(cx-edge)*x;}
    public float centerY(float cy){return WrathRTTouchLayout.HEIGHT+(cy-WrathRTTouchLayout.HEIGHT)*y;}
    public boolean circle(float px, float py, float cx, float cy, float radius) {
        radius*=controlScale(cx,cy);
        float dx = (px - centerX(cx,cy)) / x, dy = (py - centerY(cx,cy)) / y;
        return dx * dx + dy * dy <= radius * radius;
    }
    public float size(int id) {
        if(positions==null || id<0 || id>=positions.length || positions[id]==null || positions[id].length<3)return 1f;
        float s=positions[id][2];return Float.isFinite(s)?Math.max(.5f,Math.min(2f,s)):1f;
    }
    public float controlScale(float cx,float cy){return size(control(cx,cy));}
    public float stickScaleX(){return x/uiScale*size(16);}
    public float stickScaleY(){return y/uiScale*size(16);}
    public boolean stick(float px,float py){
        float dx=(px-stickCenterX())/stickScaleX(),dy=(py-stickCenterY())/stickScaleY();
        return dx*dx+dy*dy<=WrathRTTouchLayout.STICK_RADIUS*WrathRTTouchLayout.STICK_RADIUS;
    }
    public int actionAt(float px, float py) {
        for (int i = 0; i < actionCount; i++)
            if (circle(px, py, WrathRTTouchLayout.actionX(i), WrathRTTouchLayout.actionY(i),
                    WrathRTTouchLayout.actionRadius(i))) return i;
        return -1;
    }
    public boolean bank(float px, float py) {
        return Math.abs(px - centerX(CONTROL_12_X,CONTROL_12_Y)) <= bankHalfWidth() &&
                Math.abs(py - centerY(CONTROL_12_X,CONTROL_12_Y)) <= bankHalfHeight();
    }
    public boolean experience(float px,float py) {
        return Math.abs(px - experienceX()) <= experienceHalfWidth() &&
                Math.abs(py - experienceY()) <= experienceHalfHeight();
    }
    private float bankHalfWidth() { return 80f * x * size(11); }
    private float bankHalfHeight() { return 36f * y * size(11); }
    private float experienceX() {
        return positions != null && positions[ID_XP - 1] != null ?
                positions[ID_XP - 1][0] * WrathRTTouchLayout.WIDTH : 170f * (x / uiScale);
    }
    private float experienceY() {
        return positions != null && positions[ID_XP - 1] != null ?
                positions[ID_XP - 1][1] * WrathRTTouchLayout.HEIGHT : WrathRTTouchLayout.HEIGHT - 28f * (y / uiScale);
    }
    private float experienceHalfWidth() { return 170f * (x / uiScale) * size(ID_XP - 1); }
    private float experienceHalfHeight() { return 18f * (y / uiScale) * size(ID_XP - 1); }
    boolean virtualCameraOverlapsCircle(float cx, float cy, float radius) {
        return WrathRTTouchLayout.virtualCameraOverlapsCircle(this, centerX(cx, cy), centerY(cx, cy),
                radius * controlScale(cx, cy) * uiScale);
    }
    boolean sameActionCount(WrathRTControlGeometry other) { return actionCount == other.actionCount; }
    boolean virtualCameraOverlapsCoreControls() {
        if (WrathRTTouchLayout.virtualCameraOverlapsCircle(this, stickCenterX(), stickCenterY(),
                WrathRTTouchLayout.STICK_RADIUS * size(ID_STICK - 1)) ||
                virtualCameraOverlapsBox(centerX(CONTROL_12_X, CONTROL_12_Y), centerY(CONTROL_12_X, CONTROL_12_Y),
                        bankHalfWidth(), bankHalfHeight()) ||
                virtualCameraOverlapsBox(experienceX(), experienceY(), experienceHalfWidth(), experienceHalfHeight())) return true;
        for (int action = 0; action < actionCount; action++) {
            if (virtualCameraOverlapsCircle(WrathRTTouchLayout.actionX(action), WrathRTTouchLayout.actionY(action),
                    WrathRTTouchLayout.actionRadius(action))) return true;
        }
        return false;
    }
    private boolean virtualCameraOverlapsBox(float cx, float cy, float rx, float ry) {
        return WrathRTTouchLayout.virtualCameraOverlaps(this, cx - rx, cy - ry, cx + rx, cy + ry);
    }
    public boolean popup(float px,float py){
        float left=centerX(112),top=centerY(260);
        // Same screen-relative geometry as the Wrath/TBC/Vanilla menus.
        // Keep touch targets large when action buttons use a smaller scale.
        float menuScale=Math.max(1f,uiScale)/uiScale;
        float width=360*x*menuScale,height=540*y*menuScale;
        float paddingX=12*x/uiScale,paddingY=12*y/uiScale;
        left=Math.max(paddingX,Math.min(WrathRTTouchLayout.WIDTH-width-paddingX,left));
        top=Math.max(paddingY,Math.min(WrathRTTouchLayout.HEIGHT-height-paddingY,top));
        if(positions!=null && positions[13]!=null) {
            left+=centerX(CONTROL_14_X,CONTROL_14_Y)-centerX(CONTROL_14_X);top+=centerY(CONTROL_14_X,CONTROL_14_Y)-centerY(CONTROL_14_Y);
            left=Math.max(0,Math.min(WrathRTTouchLayout.WIDTH-width,left));
            top=Math.max(0,Math.min(WrathRTTouchLayout.HEIGHT-height,top));
        }
        return WrathRTTouchLayout.rect(px,py,left,top,left+width,top+height);
    }
}
