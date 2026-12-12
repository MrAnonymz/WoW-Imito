package com.winlator.wowmobile;

import android.app.AlertDialog;
import android.app.Activity;
import android.content.SharedPreferences;
import android.widget.EditText;
import java.io.File;
import java.util.concurrent.Executor;

public final class PublicRealmDialog {
    public static void show(Activity activity,Executor worker,GameFolder folder) {
        String existing=WrathRTRealmSettings.hasSelection(activity)?WrathRTRealmSettings.selected(activity):"";
        if(existing.isEmpty() && folder!=null)existing=new Provisioner(activity,folder).getActiveRealmlist();
        if(existing.equals("localhost"))existing="";
        AlertDialog.Builder builder=PublicTheme.dialog(activity);
        EditText input=new EditText(builder.getContext());input.setSingleLine(true);input.setHint("login.example.org");input.setText(existing);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        int padding=(int)(20*activity.getResources().getDisplayMetrics().density);input.setPadding(padding,padding,padding,padding);
        AlertDialog box=builder
                .setTitle("Set realm").setMessage("Enter the realmlist address provided by your server. Sign in inside the game.")
                .setView(input).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
        box.setOnShowListener(d->box.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String host;
            try{host=WrathRTRealm.normalize(input.getText().toString());}catch(IllegalArgumentException e){input.setError(ImitoLanguage.text(activity,e.getMessage()));return;}
            box.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            worker.execute(()->{
                String failure=null;
                if(folder!=null && folder.isValid()){
                    Provisioner provisioner=new Provisioner(activity.getApplicationContext(),folder);
                    if(!provisioner.ensureRealmlist(host))failure=provisioner.getLastError();
                }
                if(failure==null && !WrathRTRealmSettings.save(activity,host))failure="Cannot save the server address.";
                String result=failure;
                activity.runOnUiThread(()->{if(activity.isFinishing()||activity.isDestroyed())return;
                    if(result==null){box.dismiss();android.widget.Toast.makeText(activity,ImitoLanguage.label(activity,"Realm saved."),android.widget.Toast.LENGTH_SHORT).show();}
                    else{box.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);input.setError(ImitoLanguage.text(activity,result));}
                });
            });
        }));
        box.show();
    }
}
