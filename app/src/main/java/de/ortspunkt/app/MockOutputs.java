package de.ortspunkt.app;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailabilityLight;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

final class MockOutputs {
    static final class PlayFailure extends IllegalStateException {
        PlayFailure(Throwable cause){super("Play location did not confirm the update",cause);}
    }
    private Boolean installed;
    static String[] platformNames() {
        return Build.VERSION.SDK_INT>=31 ? new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER,LocationManager.FUSED_PROVIDER}
                : new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER};
    }
    private final Context context;
    private FusedLocationProviderClient client;
    private boolean ready;
    private boolean attempted;
    MockOutputs(Context context){this.context=context;}
    static boolean hasPlay(Context context){
        try {context.getPackageManager().getApplicationInfo("com.google.android.gms",0);return true;}
        catch(android.content.pm.PackageManager.NameNotFoundException e){return false;}
    }
    private static void waitFor(Task<Void> task) {
        try { Tasks.await(task,4,TimeUnit.SECONDS); }
        catch(InterruptedException e){Thread.currentThread().interrupt(); throw new IllegalStateException(e);}
        catch(ExecutionException | TimeoutException e){throw new IllegalStateException("Play location did not acknowledge the update",e);}
    }
    // Called on the service worker. Never advance the session clock until the task has succeeded.
    boolean publish(Location fix) {
        try {
            if(client==null) {
                if(installed==null)installed=hasPlay(context);
                if(!installed)return false;
                int availability=GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context);
                if(availability!=ConnectionResult.SUCCESS)throw new IllegalStateException("Play services unavailable: "+availability);
                client=LocationServices.getFusedLocationProviderClient(context);
            }
            if(!ready){attempted=true; waitFor(client.setMockMode(true)); ready=true;}
            Location copy=new Location(fix); copy.setProvider("fused");
            waitFor(client.setMockLocation(copy)); return true;
        }catch(SecurityException | IllegalStateException e){ready=false;throw new PlayFailure(e);}
    }
    void release(boolean previouslyUsed){
        if(!attempted && !previouslyUsed)return;
        if(client==null)client=LocationServices.getFusedLocationProviderClient(context);
        try{waitFor(client.setMockMode(false));ready=false;attempted=false;}
        catch(SecurityException denied){throw new PlayFailure(denied);}
    }
}
