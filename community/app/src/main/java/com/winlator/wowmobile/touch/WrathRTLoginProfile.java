package com.winlator.wowmobile.touch;

/** Artwork signatures and editor geometry for the supported client login screens.
 * Coordinates use the original 1280x720 Glue viewport; no field text is read.
 * Screen and field IDs retain the existing callback contract.
 */
public final class WrathRTLoginProfile {
    public static final int NO_FIELD = 0, USERNAME = 1, PASSWORD = 2,
            CHARACTER_NAME = 3, SECOND_CHARACTER_NAME = 4, AUTHENTICATOR = 5, SCRIPT_MEMORY = 6;
    public static final float EDGE_LEFT = 580f, EDGE_RIGHT = 700f, HALF_HEIGHT = 1.5f;
    public static final float[] LOGIN_EDGES = {366f, 388.67f, 431.33f, 454f};
    public static final float[] TBC_LOGIN_EDGES = {366f, 388.67f, 436.31f, 458.98f};
    public static final float[] COA_LOGIN_EDGES = {366f, 388.67f, 446f, 468.67f};
    public static final float[] REBUFFED_LOGIN_EDGES = {348f, 371f, 395f, 417f};
    public static final float[] REBUFFED_ACCOUNT_EDGES = {348f, 371f, 413.75f, 435.75f};
    public static final float[] NAME_EDGES = {635.06f, 660.55f};
    public static final float[] TBC_NAME_EDGES = {639.75f, 665.24f};
    public static final float[] COA_NAME_EDGES = {665.33f, 691.33f};
    public static final float[] GRIMFALL_NAME_EDGES = {656.62f, 682.11f};
    public static final float[] TOKEN_EDGES = {291f, 366f, 389f, 467f};
    public static final float[] MEMORY_EDGES = {137.25f, 160.31f};

    /** Hit and focus bounds deliberately differ: zoom/pan includes the border. */
    private static final class Field {
        final int id;
        final float[] hit, editor;
        final boolean centered;
        Field(int id, float[] hit, float[] editor) { this(id, hit, editor, false); }
        Field(int id, float[] hit, float[] editor, boolean centered) {
            this.id=id; this.hit=hit; this.editor=editor; this.centered=centered;
        }
        boolean contains(float x, float y, float aspect) {
            if (centered) x=(x/1280f-.5f)*720f*aspect+640f;
            return x>=hit[0] && y>=hit[1] && x<=hit[2] && y<=hit[3];
        }
        float[] bounds(float aspect) {
            return new float[]{centered ? memoryX(editor[0],aspect) : editor[0]/1280f,
                    editor[1]/720f, centered ? memoryX(editor[2],aspect) : editor[2]/1280f,
                    editor[3]/720f};
        }
    }
    private static Field field(int id, float l, float t, float r, float b,
            float el, float et, float er, float eb) {
        return new Field(id,new float[]{l,t,r,b},new float[]{el,et,er,eb});
    }

    public enum Screen {
        UNKNOWN(0),
        LOGIN(1,
                field(USERNAME,555,365,730,390,550,365,735,405),
                field(PASSWORD,555,430,730,456,550,430,735,470)),
        CREATE_CHARACTER(2, field(CHARACTER_NAME,566,631,714,669,550,630,735,670)),
        COA_LOGIN(3,
                field(USERNAME,555,365,730,390,550,365,735,405),
                field(PASSWORD,555,445,730,472,550,444,735,478)),
        COA_CREATE_CHARACTER(4,
                field(CHARACTER_NAME,458,664,630,693,453,660,635,698),
                field(SECOND_CHARACTER_NAME,655,664,828,693,650,660,833,698)),
        REBUFFED_LOGIN(5,
                field(USERNAME,550,344,735,375,550,341,735,381),
                field(PASSWORD,550,390,735,423,550,389,735,429)),
        REBUFFED_ACCOUNT_LOGIN(6,
                field(USERNAME,550,344,735,375,550,341,735,381),
                field(PASSWORD,550,409,735,442,550,408,735,448)),
        REBUFFED_CREATE_CHARACTER(7, field(CHARACTER_NAME,550,660,735,699,550,658,735,702)),
        TOKEN(8, field(AUTHENTICATOR,574,365,711,390,574,363,711,392)),
        TBC_LOGIN(9,
                field(USERNAME,555,365,730,392,550,365,735,405),
                field(PASSWORD,555,433,730,465,550,433,735,468)),
        TBC_CREATE_CHARACTER(10, field(CHARACTER_NAME,573,636,722,675,566,634,730,679)),
        GRIMFALL_CREATE_CHARACTER(11, field(CHARACTER_NAME,566,652,714,690,550,650,735,694)),
        ADDON_MEMORY(12, new Field(SCRIPT_MEMORY,new float[]{847,131,898,171},
                new float[]{847,131,898,171},true));

        public final int id;
        private final Field[] fields;
        Screen(int id, Field... fields) { this.id=id; this.fields=fields; }
        public static Screen fromId(int id) {
            for (Screen screen:values()) if (screen.id==id) return screen;
            return UNKNOWN;
        }
        public int fieldAt(float designX, float designY, float aspect) {
            float x=designX*1280f/WrathRTTouchLayout.WIDTH, y=designY*720f/WrathRTTouchLayout.HEIGHT;
            for (Field field:fields) if (field.contains(x,y,aspect)) return field.id;
            return NO_FIELD;
        }
        public float[] editorBounds(int fieldId, float aspect) {
            for (Field field:fields) if (field.id==fieldId) return field.bounds(aspect);
            // Preserve the default editor used when an IME NEXT arrives without
            // a fresh screen sample. A token/memory editor has fixed ownership.
            Screen fallback=fieldId==AUTHENTICATOR ? TOKEN : fieldId==SCRIPT_MEMORY ? ADDON_MEMORY :
                    fieldId==CHARACTER_NAME || fieldId==SECOND_CHARACTER_NAME ? CREATE_CHARACTER : LOGIN;
            if (fallback==this) return null;
            return fallback.editorBounds(fieldId==SECOND_CHARACTER_NAME ? CHARACTER_NAME : fieldId,aspect);
        }
    }

    static final class Borders {
        final float[] edges;
        final float left, right;
        final boolean passwordSides, centered;
        Borders(float[] edges, boolean passwordSides) { this(edges,EDGE_LEFT,EDGE_RIGHT,passwordSides,false); }
        Borders(float[] edges,float left,float right,boolean passwordSides,boolean centered) {
            this.edges=edges;this.left=left;this.right=right;
            this.passwordSides=passwordSides;this.centered=centered;
        }
    }
    public static final WrathRTLoginProfile WRATH=fromFlags(false,false,false,false);
    public static final WrathRTLoginProfile COA=fromFlags(true,false,false,false);
    public static final WrathRTLoginProfile REBUFFED=fromFlags(false,true,false,false);
    public static final WrathRTLoginProfile TBC=fromFlags(false,false,true,false);
    public static final WrathRTLoginProfile GRIMFALL=fromFlags(false,false,false,true);
    static final Borders TOKEN_BORDERS=new Borders(TOKEN_EDGES,false);
    static final Borders MEMORY_BORDERS=new Borders(MEMORY_EDGES,858,886,false,true);
    final Borders login, name, secondName, accountList;
    final Screen loginScreen, nameScreen;
    final boolean memoryDialog;
    private WrathRTLoginProfile(Borders login,Borders name,Borders secondName,Borders accountList,
            Screen loginScreen,Screen nameScreen,boolean memoryDialog) {
        this.login=login;this.name=name;this.secondName=secondName;this.accountList=accountList;
        this.loginScreen=loginScreen;this.nameScreen=nameScreen;this.memoryDialog=memoryDialog;
    }
    /** Convert the persisted launch flags once. Precedence preserves older mixed flags too. */
    public static WrathRTLoginProfile fromFlags(boolean modified,boolean rebuffed,boolean tbc,boolean grimfall) {
        float[] login=tbc?TBC_LOGIN_EDGES:rebuffed?REBUFFED_LOGIN_EDGES:modified?COA_LOGIN_EDGES:LOGIN_EDGES;
        float[] name=grimfall?GRIMFALL_NAME_EDGES:tbc?TBC_NAME_EDGES:modified||rebuffed?COA_NAME_EDGES:NAME_EDGES;
        Screen loginScreen=tbc?Screen.TBC_LOGIN:rebuffed?Screen.REBUFFED_LOGIN:modified?Screen.COA_LOGIN:Screen.LOGIN;
        Screen nameScreen=grimfall?Screen.GRIMFALL_CREATE_CHARACTER:tbc?Screen.TBC_CREATE_CHARACTER:
                rebuffed?Screen.REBUFFED_CREATE_CHARACTER:modified?Screen.COA_CREATE_CHARACTER:Screen.CREATE_CHARACTER;
        return new WrathRTLoginProfile(new Borders(login,tbc||!rebuffed),
                new Borders(name,modified?480:EDGE_LEFT,modified?610:EDGE_RIGHT,false,false),
                modified?new Borders(COA_NAME_EDGES,680,800,false,false):null,
                rebuffed?new Borders(REBUFFED_ACCOUNT_EDGES,false):null,loginScreen,nameScreen,tbc);
    }
    Screen confirmedScreen(boolean memory,boolean token,boolean loginReady,boolean accountReady,boolean nameReady) {
        return memory?Screen.ADDON_MEMORY:token?Screen.TOKEN:loginReady?
                (loginScreen==Screen.REBUFFED_LOGIN&&accountReady?Screen.REBUFFED_ACCOUNT_LOGIN:loginScreen):
                nameReady?nameScreen:Screen.UNKNOWN;
    }
    /** Glue's centred addon dialog scales uniformly with height, also in 4:3. */
    public static float memoryX(float referenceX,float aspect) { return .5f+(referenceX-640f)/(720f*aspect); }
}
