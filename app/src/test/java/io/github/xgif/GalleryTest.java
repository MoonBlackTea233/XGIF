package io.github.xgif;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.app.AlertDialog;
import android.os.Looper;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.*;
import java.nio.file.Files;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class GalleryTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    public static class Gallery extends ContentProvider {
        ContentValues inserted;
        boolean published, removed;
        @Override public boolean onCreate() { return true; }
        @Override public Uri insert(Uri uri, ContentValues values) {
            inserted = new ContentValues(values);
            return Uri.withAppendedPath(uri, "23");
        }
        @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
            published = values.getAsInteger(MediaStore.MediaColumns.IS_PENDING) == 0;
            return 1;
        }
        @Override public int delete(Uri uri, String where, String[] args) {
            removed = true;
            return 1;
        }
        @Override public String getType(Uri uri) { return null; }
        @Override public Cursor query(Uri uri, String[] cols, String where, String[] args, String order) {
            return null;
        }
    }

    @Test public void gifIsWrittenBeforeBecomingVisible() throws Exception {
        Gallery gallery = Robolectric.buildContentProvider(Gallery.class).create("media").get();
        ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
        Uri row = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "23");
        ByteArrayOutputStream out = new ByteArrayOutputStream() {
            @Override public void close() throws IOException {
                assertFalse(gallery.published);
                super.close();
            }
        };
        shadowOf(resolver).registerOutputStream(row, out);
        File file = folder.newFile();
        try (OutputStream stream = new FileOutputStream(file)) {
            GifEncoder gif = new GifEncoder(stream, 1, 1);
            gif.addFrame(new int[]{0xff123456}, 10);
            gif.finish();
        }
        VideoExporter.Saved saved = VideoExporter.publish(resolver, file, false);
        assertEquals(1, (int)gallery.inserted.getAsInteger(MediaStore.MediaColumns.IS_PENDING));
        assertEquals("Pictures/XGIF/", gallery.inserted.getAsString(MediaStore.MediaColumns.RELATIVE_PATH));
        assertEquals(row, saved.uri);
        assertEquals("image/gif", saved.mime);
        assertArrayEquals(Files.readAllBytes(file.toPath()), out.toByteArray());
        assertTrue(gallery.published);
        assertFalse(gallery.removed);
    }

    @Test public void failedWriteRemovesPendingRow() throws Exception {
        Gallery gallery = Robolectric.buildContentProvider(Gallery.class).create("media").get();
        ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
        Uri row = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "23");
        shadowOf(resolver).registerOutputStream(row, new OutputStream() {
            @Override public void write(int value) throws IOException { throw new IOException("full"); }
        });
        File file = folder.newFile();
        Files.write(file.toPath(), new byte[20]);
        assertThrows(IOException.class, () -> VideoExporter.publish(resolver, file, true));
        assertEquals("Movies/XGIF/", gallery.inserted.getAsString(MediaStore.MediaColumns.RELATIVE_PATH));
        assertTrue(gallery.removed);
        assertFalse(gallery.published);
    }

    @Test public void cancelAfterConversionFailureReleasesOriginal() throws Exception {
        try (var c = Robolectric.buildActivity(MainActivity.class).setup()) {
            File file = folder.newFile("source.mp4");
            c.get().offerOriginal(file, R.string.decode);
            assertTrue(file.exists());
            ShadowAlertDialog.getLatestAlertDialog().cancel();
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(file.exists());
        }
    }

    @Test public void originalVideoRequiresConsentAndCopiesBytesExactlyOnce() throws Exception {
        Gallery gallery = Robolectric.buildContentProvider(Gallery.class).create("media").get();
        ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
        Uri row = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "23");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        shadowOf(resolver).registerOutputStream(row, out);
        File file = folder.newFile("original.mp4");
        byte[] expected = {0,0,0,20,102,116,121,112,105,115,111,109};
        Files.write(file.toPath(), expected);
        try (var c = Robolectric.buildActivity(MainActivity.class).setup()) {
            c.get().offerOriginal(file, R.string.decode);
            assertNull(gallery.inserted);
            ShadowAlertDialog.getLatestAlertDialog()
                    .getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            for (int i = 0; i < 200 && file.exists(); i++) {
                shadowOf(Looper.getMainLooper()).idle();
                Thread.sleep(10);
            }
            assertTrue(gallery.published);
            assertEquals("video/mp4", gallery.inserted.getAsString(MediaStore.MediaColumns.MIME_TYPE));
            assertArrayEquals(expected, out.toByteArray());
            assertFalse(file.exists());
        }
    }
}
