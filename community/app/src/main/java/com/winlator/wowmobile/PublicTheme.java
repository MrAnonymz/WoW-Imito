package com.winlator.wowmobile;

import android.app.AlertDialog;
import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.TextView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.InsetDrawable;
import com.winlator.R;

/** The launcher uses the same Friz face as the supplied Wrath client. */
public final class PublicTheme {
    private PublicTheme() {}
    public static AlertDialog.Builder dialog(Context context) { return new Builder(context); }
    public static CharSequence highlight(CharSequence source) {
        if(source==null)return "";
        SpannableString text=new SpannableString(source);
        String plain=source.toString();
        for(String key:new String[]{"FROM A PC","FROM A LINK"}) {
            int at=plain.indexOf(key);if(at>=0){text.setSpan(new ForegroundColorSpan(0xffefcf82),at,at+key.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);text.setSpan(new StyleSpan(android.graphics.Typeface.BOLD),at,at+key.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
        }
        for(String key:new String[]{"3.3.5a (12340)","3.3.5a","Game files","Choose folder","Download ZIP","Set realm","PLAY","Internal storage/WoW-Imito/Client","Storage","SD card","Wow.exe","Data","2 GiB","20 GiB","640 x 360","800 x 450"}) {
            for(int start=plain.indexOf(key);start>=0;start=plain.indexOf(key,start+key.length())) {
                text.setSpan(new ForegroundColorSpan(0xffefcf82),start,start+key.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        for(String key:new String[]{"no second archive","not copied","background","complete, unpacked client"}) {
            int at=plain.indexOf(key);if(at>=0)text.setSpan(new ForegroundColorSpan(0xff70c9cb),at,at+key.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }
    public static void text(TextView view) {
        view.setTypeface(view.getResources().getFont(R.font.wow_friz));
        ImitoLanguage.font(view);
        view.setTextColor(0xffe3dbc7);
    }
    /** Preserve the actual AlertDialog buttons, listeners and later visibility
     * changes (for example Open report). Only replace the platform's stacking bar. */
    private static void arrangeButtons(AlertDialog dialog) {
        Button positive=dialog.getButton(AlertDialog.BUTTON_POSITIVE),negative=dialog.getButton(AlertDialog.BUTTON_NEGATIVE),neutral=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        java.util.List<Button> configured=new java.util.ArrayList<>();
        for(Button button:new Button[]{negative,neutral,positive})
            if(button!=null&&button.getText()!=null&&button.getText().length()>0)configured.add(button);
        if(configured.isEmpty())return;
        View parent=(View)configured.get(0).getParent();
        if(!(parent instanceof ViewGroup)||!(parent.getParent() instanceof ViewGroup))return;
        for(Button button:configured)if(button.getParent()!=parent)return;
        ViewGroup old=(ViewGroup)parent,holder=(ViewGroup)old.getParent();
        int index=holder.indexOfChild(old);ViewGroup.LayoutParams placement=old.getLayoutParams();
        Context context=dialog.getContext();float density=context.getResources().getDisplayMetrics().density;
        int padding=Math.round(16*density),gap=Math.round(12*density);
        DialogFooter footer=new DialogFooter(context,configured,negative,neutral,positive);footer.setId(old.getId());
        footer.setPadding(padding,gap,padding,padding);
        // AlertDialogLayout reserves this much before assigning the scrollable body.
        footer.setMinimumHeight(Math.round((configured.size()==3?140:78)*density));
        for(Button button:configured) {
            old.removeView(button);button.setAllCaps(false);button.setTextSize(15);button.setMaxLines(2);
            button.setMinHeight(Math.round(50*density));button.setMinimumWidth(0);button.setMinWidth(0);
            button.setPadding(gap,Math.round(10*density),gap,Math.round(10*density));
            if(button!=positive) {
                GradientDrawable background=new GradientDrawable();background.setColor(0x332b3440);
                background.setCornerRadius(Math.round(3*density));background.setStroke(Math.max(1,Math.round(density)),0xff756a4f);
                button.setBackground(new InsetDrawable(new RippleDrawable(ColorStateList.valueOf(0x33d5b56b),background,null),
                        Math.round(3*density),Math.round(4*density),Math.round(3*density),Math.round(4*density)));
                button.setTextColor(0xffd4c6a5);
            }
            ImitoLanguage.font(button);
        }
        holder.removeViewAt(index);holder.addView(footer,index,placement);
    }
    private static final class DialogFooter extends LinearLayout {
        private final java.util.List<Button> buttons;
        private final Button negative,neutral,positive;
        private Boolean separate;
        private final float density;
        DialogFooter(Context context,java.util.List<Button> buttons,Button negative,Button neutral,Button positive) {
            super(context);this.buttons=buttons;this.negative=negative;this.neutral=neutral;this.positive=positive;
            density=getResources().getDisplayMetrics().density;setOrientation(VERTICAL);
        }
        private int dp(int v){return Math.round(v*density);}
        private float desired(Button button){return Math.max(dp(88),button.getPaint().measureText(button.getText().toString())+button.getPaddingLeft()+button.getPaddingRight());}
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int available=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
            float needed=dp(12)*(buttons.size()-1);for(Button button:buttons)needed+=desired(button);
            boolean split=buttons.size()==3&&needed>available;
            if(separate==null||separate!=split) {
                separate=split;
                for(Button button:buttons)if(button.getParent() instanceof ViewGroup)((ViewGroup)button.getParent()).removeView(button);
                removeAllViews();
                if(split)addView(neutral,new LinearLayout.LayoutParams(-1,-2));
                LinearLayout row=new LinearLayout(getContext());row.setOrientation(HORIZONTAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                row.setGravity(buttons.size()==1&&buttons.get(0)==negative?Gravity.LEFT:Gravity.CENTER_HORIZONTAL);
                for(Button button:buttons) {
                    if(split&&button==neutral)continue;
                    float weight=buttons.size()==3&&!split?desired(button):1;
                    LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(buttons.size()==1?-2:0,-2,buttons.size()==1?0:weight);
                    if(buttons.size()==1)button.setMinWidth(dp(144));
                    if(row.getChildCount()>0)size.leftMargin=dp(12);
                    row.addView(button,size);
                }
                LinearLayout.LayoutParams rowSize=new LinearLayout.LayoutParams(-1,-2);if(split)rowSize.topMargin=dp(12);
                addView(row,rowSize);setMinimumHeight(dp(split?140:78));
            }
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    private static final class Builder extends AlertDialog.Builder {
        Builder(Context context){super(context,R.style.WowPublicDialog);}
        @Override public AlertDialog.Builder setTitle(CharSequence value){
            value=ImitoLanguage.text(getContext(),value);
            TextView title=new TextView(getContext());text(title);title.setText(value);
            title.setTextColor(0xffefcf82);title.setTextSize(23);title.setGravity(android.view.Gravity.CENTER);
            title.setAccessibilityHeading(true);
            int p=(int)(16*getContext().getResources().getDisplayMetrics().density);
            title.setPadding(p,p,p,p);title.setShadowLayer(2,0,1,0xff000000);
            super.setTitle(value);return super.setCustomTitle(title);
        }
        @Override public AlertDialog.Builder setTitle(int value){return setTitle(getContext().getText(value));}
        @Override public AlertDialog.Builder setMessage(CharSequence value){return super.setMessage(highlight(ImitoLanguage.text(getContext(),value)));}
        @Override public AlertDialog.Builder setMessage(int value){return setMessage(getContext().getText(value));}
        @Override public AlertDialog.Builder setView(android.view.View view){ImitoLanguage.fonts(view);return super.setView(view);}
        @Override public AlertDialog.Builder setPositiveButton(CharSequence value,android.content.DialogInterface.OnClickListener listener){return super.setPositiveButton(ImitoLanguage.text(getContext(),value),listener);}
        @Override public AlertDialog.Builder setNegativeButton(CharSequence value,android.content.DialogInterface.OnClickListener listener){return super.setNegativeButton(ImitoLanguage.text(getContext(),value),listener);}
        @Override public AlertDialog.Builder setNeutralButton(CharSequence value,android.content.DialogInterface.OnClickListener listener){return super.setNeutralButton(ImitoLanguage.text(getContext(),value),listener);}
        @Override public AlertDialog.Builder setItems(CharSequence[] values,android.content.DialogInterface.OnClickListener listener){return super.setItems(ImitoLanguage.items(getContext(),values),listener);}
        @Override public AlertDialog.Builder setSingleChoiceItems(CharSequence[] values,int selected,android.content.DialogInterface.OnClickListener listener){return super.setSingleChoiceItems(ImitoLanguage.items(getContext(),values),selected,listener);}
        @Override public AlertDialog create(){
            AlertDialog dialog=super.create();
            View decor=dialog.getWindow().getDecorView();
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                @Override public void onViewAttachedToWindow(View view){
                    ImitoLanguage.fonts(view);
                    // Do not replace callers' OnShowListener: folder validation,
                    // downloads and text fields install their actions there.
                    view.post(()->{if(dialog.isShowing())arrangeButtons(dialog);});
                    view.removeOnAttachStateChangeListener(this);
                }
                @Override public void onViewDetachedFromWindow(View view){}
            });
            return dialog;
        }
    }
}
