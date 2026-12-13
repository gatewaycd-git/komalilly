// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package app.screendriver.sender;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Gives the file as apps do that keep theirs elsewhere; the first part of its address says in which way. */
public class Files extends ContentProvider {
    private static final File FILE = new File("/data/local/tmp/screen-driver-sent");

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        switch (uri.getPathSegments().get(0)) {
            case "whole": return ParcelFileDescriptor.open(FILE, ParcelFileDescriptor.MODE_READ_ONLY);
            case "gone": throw new FileNotFoundException("it was deleted");
            case "refused": throw new SecurityException("not for you");
            case "slow": return stream(6000);
            default: return stream(0);
        }
    }

    /** From beginning to end only. */
    private ParcelFileDescriptor stream(long wait) throws FileNotFoundException {
        try {
            ParcelFileDescriptor[] ends = ParcelFileDescriptor.createPipe();
            new Thread(() -> {
                try (InputStream in = new FileInputStream(FILE);
                     OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(ends[1])) {
                    Thread.sleep(wait);
                    byte[] part = new byte[8192];
                    for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
                } catch (IOException | InterruptedException e) {
                    // whoever read it has gone
                }
            }).start();
            return ends[0];
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] with, String order) {
        if (uri.getPathSegments().get(0).equals("unnamed")) throw new UnsupportedOperationException("it says nothing");
        MatrixCursor about = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        about.addRow(new Object[] {uri.getLastPathSegment(), FILE.length()});
        return about;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String where, String[] with) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String where, String[] with) { return 0; }
}
