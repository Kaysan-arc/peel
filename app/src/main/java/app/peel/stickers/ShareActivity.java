package app.peel.stickers;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Takes photos and videos shared from other apps, and asks which pack they are for. */
public class ShareActivity extends BaseActivity {
    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        ArrayList<Uri> files = files(getIntent());
        if (files.isEmpty()) {
            finish();
            return;
        }
        Dialogs.choosePack(this, null, Math.min(files.size(), PackStore.MAX), false, (pack, keep) -> {
            Intent make = new Intent(this, MakePackActivity.class).putParcelableArrayListExtra(MakePackActivity.EXTRA_FILES, files);
            if (pack != null) {
                make.putExtra(MakePackActivity.EXTRA_ADD_TO, pack);
            }
            ClipData clip = ClipData.newRawUri(null, files.get(0));
            for (int i = 1; i < files.size(); i++) {
                clip.addItem(new ClipData.Item(files.get(i)));
            }
            make.setClipData(clip); // hands on the permission to read them
            make.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(make);
            } catch (SecurityException e) { // the other app shared it without letting it be read
                android.widget.Toast.makeText(getApplicationContext(), R.string.clip_unreadable, android.widget.Toast.LENGTH_LONG).show();
            }
            finish();
        }, this::finish);
    }

    private static ArrayList<Uri> files(Intent intent) {
        List<Parcelable> shared = new ArrayList<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            List<Parcelable> several = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (several != null) {
                shared.addAll(several);
            }
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            shared.add(intent.getParcelableExtra(Intent.EXTRA_STREAM));
        }
        ArrayList<Uri> files = new ArrayList<>();
        for (Parcelable one : shared) {
            if (one instanceof Uri && "content".equals(((Uri) one).getScheme()) && !files.contains(one) && files.size() < 100) {
                files.add((Uri) one);
            }
        }
        return files;
    }
}
