// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package app.screendriver.sender;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;

/** The other app: asks the app under test to open a file, the way it is told to, and stays under it. */
public class Send extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        TextView words = new TextView(this);
        words.setText("This is the app that sent it");
        words.setPadding(60, 400, 60, 60);
        setContentView(words);
        if (saved != null) return;
        Intent told = getIntent();
        Uri file = new Uri.Builder().scheme("content").authority("app.screendriver.sender.files")
            .appendPath(told.getStringExtra("way")).appendPath(told.getStringExtra("name")).build();
        Intent view = new Intent(Intent.ACTION_VIEW).setPackage(told.getStringExtra("app"));
        view.setDataAndType(file, told.getStringExtra("type"));
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(view); } catch (RuntimeException e) { words.setText("Nothing opens it: " + e.getMessage()); }
    }
}
