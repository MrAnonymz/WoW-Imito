package com.winlator.wowmobile;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import com.winlator.core.NativeRuntime;
import java.io.File;

/** Crash containment for a user-selected native ICD, not a security sandbox. */
public final class ClassicVulkanProbeService extends Service {
    private final IBinder lifetime=new Binder();
    private boolean started;
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(started)return START_NOT_STICKY;
        started=true;
        ResultReceiver receiver=intent==null?null:intent.getParcelableExtra("result");
        String identity=intent==null?null:intent.getStringExtra("identity");
        String stageName=intent==null?null:intent.getStringExtra("stage");
        Bundle ownerData=intent==null?null:intent.getBundleExtra("owner");
        IBinder owner=ownerData==null?null:ownerData.getBinder("lifetime");
        if(receiver==null || identity==null || !identity.matches("[a-f0-9]{64}") ||
                owner==null || stageName==null || !stageName.matches("stage-[a-f0-9]{32}")) { stopSelf(id);return START_NOT_STICKY; }
        Runnable terminate=() -> android.os.Process.killProcess(android.os.Process.myPid());
        try { owner.linkToDeath(terminate::run,0); }
        catch(RemoteException gone) { stopSelf(id);return START_NOT_STICKY; }
        // Also bound a lost owner callback, even if the native worker wedges.
        new Handler(Looper.getMainLooper()).postDelayed(terminate,25000);
        Bundle ready=new Bundle();ready.putBinder("lifetime",lifetime);ready.putString("identity",identity);receiver.send(0,ready);
        new Thread(() -> {
            long[] measured=null;
            try {
                File stage=ClassicVulkanDrivers.child(ClassicVulkanDrivers.root(this),stageName);
                ClassicVulkanPackage.Descriptor descriptor=ClassicVulkanPackage.verify(stage,Build.VERSION.SDK_INT,NativeRuntime.pageSize());
                if(identity.equals(descriptor.librarySha256) && android.os.Process.is64Bit()) {
                    File library=ClassicVulkanDrivers.child(stage,descriptor.libraryName);
                    System.loadLibrary("winlator");
                    // Native loader requires positive requested-ICD load evidence;
                    // it fails closed even when the system Vulkan driver works.
                    measured=WrathRTHardwareProbeService.probeVulkan(getApplicationInfo().nativeLibraryDir,library.getAbsolutePath());
                    if(!identity.equals(ClassicVulkanPackage.verify(stage,Build.VERSION.SDK_INT,NativeRuntime.pageSize()).librarySha256))measured=null;
                }
            } catch(Exception | LinkageError failure) { measured=null; }
            Bundle result=new Bundle();result.putString("identity",identity);
            if(measured!=null)result.putLongArray("measured",measured);
            receiver.send(2,result);
        },"ImitoCustomVulkanProbe").start();
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() { super.onDestroy();android.os.Process.killProcess(android.os.Process.myPid()); }
}
