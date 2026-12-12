package com.winlator.wowmobile;

import android.content.Context;
import android.content.Intent;
import android.os.*;
import java.io.File;
import java.util.function.Consumer;

/** One explicit ICD in a disposable process; never consults cached system facts. */
final class ClassicVulkanProbe {
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    // If Android cannot acknowledge termination, do not race a subsequent
    // import against that process. Restarting the application clears this gate.
    private static boolean unavailable;
    static void run(Context app,File stage,ClassicVulkanPackage.Descriptor descriptor,
            ClassicVulkanDrivers.Task task,Consumer<long[]> complete) {
        if(unavailable || task.cancelled()) { complete.accept(null);return; }
        final class Backend implements WrathRTProbeSequence.Backend<long[]> {
            final IBinder owner=new Binder();
            IBinder lifetime; boolean dead, stopping; Runnable stopped, deathTimeout;
            WrathRTProbeSequence.Result<long[]> result;
            void died() {
                if(dead)return;dead=true;
                if(deathTimeout!=null)MAIN.removeCallbacks(deathTimeout);
                if(result!=null)result.receive(true,null);
                if(stopped!=null){Runnable done=stopped;stopped=null;done.run();}
            }
            @Override public void start(WrathRTProbeSequence.Stage ignored,long[] previous,
                    WrathRTProbeSequence.Result<long[]> callback) {
                result=callback;
                ResultReceiver receiver=new ResultReceiver(MAIN) {
                    @Override protected void onReceiveResult(int code,Bundle data) {
                        if(data==null || !descriptor.librarySha256.equals(data.getString("identity")))return;
                        if(code==0) {
                            lifetime=data.getBinder("lifetime");
                            if(lifetime!=null)try { lifetime.linkToDeath(() -> MAIN.post(Backend.this::died),0); }
                            catch(RemoteException gone) { MAIN.post(Backend.this::died); }
                            if(stopping)stopService();
                        } else if(code==2 && !stopping)callback.receive(true,data.getLongArray("measured"));
                    }
                };
                Bundle ownerData=new Bundle();ownerData.putBinder("lifetime",owner);
                app.startService(new Intent(app,ClassicVulkanProbeService.class)
                        .putExtra("stage",stage.getName()).putExtra("identity",descriptor.librarySha256)
                        .putExtra("owner",ownerData)
                        .putExtra("result",receiver));
            }
            @Override public void stop(WrathRTProbeSequence.Stage ignored,Runnable callback) {
                stopping=true;stopped=callback;
                stopService();
                if(dead){stopped=null;callback.run();return;}
                deathTimeout=() -> {
                    if(stopped==null)return;
                    unavailable=true;
                    Runnable done=stopped;stopped=null;done.run();
                };
                MAIN.postDelayed(deathTimeout,4000);
            }
            private void stopService() {
                try { app.stopService(new Intent(app,ClassicVulkanProbeService.class)); }
                catch(RuntimeException unavailable) { /* Death acknowledgement remains mandatory. */ }
            }
            @Override public void deadline(Runnable callback) {
                MAIN.postDelayed(callback,20000);task.probeStop(callback);
            }
            @Override public void cancelDeadline(Runnable callback) {
                MAIN.removeCallbacks(callback);task.probeStop(null);
            }
        }
        new WrathRTProbeSequence<>(new Backend(),ignored -> false,
                measured -> complete.accept(unavailable || task.cancelled()?null:measured)).start();
    }
}
