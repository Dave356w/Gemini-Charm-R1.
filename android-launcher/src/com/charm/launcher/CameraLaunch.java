package com.charm.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.os.Process;
import android.provider.MediaStore;
import android.widget.Toast;

/** Let Aperture own the capture and the MediaStore row its last-photo button observes. */
final class CameraLaunch {
    private CameraLaunch() {}

    static void open(Activity activity, boolean selfie) {
        LockService.markCameraLaunching();
        if (selfie) {
            LauncherApps launcher = activity.getSystemService(LauncherApps.class);
            try {
                if (launcher != null && launcher.hasShortcutHostPermission()) {
                    launcher.startShortcut(MainActivity.CAMERA, "shortcut_selfie", null, null,
                            Process.myUserHandle());
                    return;
                }
            } catch (RuntimeException unavailable) {
                // Older builds may not publish the selfie shortcut until the first launch.
            }
            Toast.makeText(activity, "Use the camera flip button for selfie mode", Toast.LENGTH_SHORT).show();
        }
        Intent camera = activity.getPackageManager().getLaunchIntentForPackage(MainActivity.CAMERA);
        if (camera == null) camera = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        try { activity.startActivity(camera.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(activity, "Camera unavailable", Toast.LENGTH_SHORT).show();
        }
    }
}
