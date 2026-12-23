package app.peel.stickers;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

/** Shows a spinner until a job is done, or says why it failed. */
final class Progress {
    private Progress() {
    }

    static AlertDialog spinner(Activity activity) {
        ProgressBar bar = new ProgressBar(activity);
        int space = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        bar.setPadding(space, space, space, space);
        return new AlertDialog.Builder(activity).setView(bar).setCancelable(false).show();
    }

    static void run(Activity activity, PackJob job, Runnable done) {
        activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED); // turning would restart the screen
        activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        wait(activity, job, null, android.os.SystemClock.uptimeMillis(), new Handler(Looper.getMainLooper()), done);
    }

    private static void wait(Activity activity, PackJob job, @androidx.annotation.Nullable AlertDialog spinner, long since, Handler handler, Runnable done) {
        if (activity.isDestroyed()) {
            return;
        }
        if (!job.finished) {
            // most changes are done before anyone would notice, so a spinner would only flicker
            AlertDialog shown = spinner == null && android.os.SystemClock.uptimeMillis() - since > 350 ? spinner(activity) : spinner;
            handler.postDelayed(() -> wait(activity, job, shown, since, handler, done), 30);
            return;
        }
        if (spinner != null) {
            spinner.dismiss();
        }
        activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        String say = job.error != null ? job.error : job.message;
        if (say != null && (job.error != null || Undo.fresh == null)) { // the undo bar says it otherwise
            Toast.makeText(activity.getApplicationContext(), say, Toast.LENGTH_LONG).show();
        }
        if (job.error == null) {
            done.run();
        }
    }
}
