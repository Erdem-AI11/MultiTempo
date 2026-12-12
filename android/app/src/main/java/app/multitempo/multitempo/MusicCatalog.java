package app.multitempo.multitempo;

import androidx.media3.common.MediaMetadata;

import androidx.media3.common.MediaItem;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

final class MusicCatalog extends SQLiteOpenHelper {
    static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Context context;
    private final ContentResolver resolver;
    private final String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE};

    MusicCatalog(Context context) {
        super(context, "library.db", null, 3);
        this.context = context;
        resolver = context.getContentResolver();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks (id TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT, album TEXT, duration INTEGER, cover TEXT, search_text TEXT)");
        db.execSQL("CREATE TABLE sources (uri TEXT PRIMARY KEY, tree INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE locations (source TEXT, track TEXT, uri TEXT, available INTEGER, PRIMARY KEY(source,track))");
        db.execSQL("CREATE INDEX by_track ON locations(track,available)");
        createCollections(db);
        db.execSQL("CREATE INDEX by_title ON tracks(title COLLATE NOCASE,id)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from == 1) {
            db.execSQL("ALTER TABLE tracks ADD COLUMN search_text TEXT");
            try (Cursor c = db.rawQuery("SELECT id,title,artist,album FROM tracks ORDER BY id", null)) {
                while (c.moveToNext()) {
                    db.execSQL("UPDATE tracks SET search_text=? WHERE id=?",
                        new Object[]{searchText(c.getString(1), c.getString(2), c.getString(3)), c.getString(0)});
                }
            }
        }
        if (from < 3) createCollections(db);
    }

    private static void createCollections(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT UNIQUE COLLATE NOCASE NOT NULL)");
        db.execSQL("CREATE TABLE entries (playlist INTEGER,track TEXT,PRIMARY KEY(playlist,track))");
        db.execSQL("CREATE TABLE history (track TEXT PRIMARY KEY,played INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX location_uri ON locations(uri)");
    }

    void recordPlay(String uri) {
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO history SELECT track,? FROM locations WHERE uri=? LIMIT 1",
            new Object[]{System.currentTimeMillis(), uri});
    }

    Map<String,Object> collections(String action, String name, long id, String track, String sort) {
        SQLiteDatabase db = getWritableDatabase();
        SharedPreferences settings = context.getSharedPreferences("library", Context.MODE_PRIVATE);
        switch (action) {
            case "create":
                if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException();
                db.execSQL("INSERT INTO playlists(name) VALUES(?)", new Object[]{name.trim()});
                break;
            case "rename":
                if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException();
                db.execSQL("UPDATE playlists SET name=? WHERE id=?", new Object[]{name.trim(),id});
                break;
            case "delete":
                db.beginTransaction();
                try {
                    db.execSQL("DELETE FROM entries WHERE playlist=?", new Object[]{id});
                    db.execSQL("DELETE FROM playlists WHERE id=?", new Object[]{id});
                    db.setTransactionSuccessful();
                } finally { db.endTransaction(); }
                break;
            case "add":
                db.execSQL("INSERT OR IGNORE INTO entries SELECT id,? FROM playlists WHERE id=?", new Object[]{track,id});
                break;
            case "remove":
                db.execSQL("DELETE FROM entries WHERE playlist=? AND track=?", new Object[]{id,track});
                break;
            case "favorite":
                SharedPreferences prefs = context.getSharedPreferences("favorites", Context.MODE_PRIVATE);
                prefs.edit().putBoolean(track, !isFavorite(prefs,track)).apply();
                break;
            case "sort": settings.edit().putString("sort",sort).apply(); break;
            case "clear": db.delete("history",null,null); break;
            case "read": break;
            default: throw new IllegalArgumentException();
        }
        Map<String,Object> result = new HashMap<>();
        Map<String,String> lists = new LinkedHashMap<>();
        try (Cursor c = db.rawQuery("SELECT id,name FROM playlists ORDER BY name COLLATE NOCASE",null)) {
            while (c.moveToNext()) lists.put(c.getString(0),c.getString(1));
        }
        result.put("lists", lists);
        result.put("sort", settings.getString("sort","title"));
        return result;
    }

    static String favoriteKey(String uri) {
        Uri parsed = Uri.parse(uri);
        try {
            return new Uri.Builder().scheme("content").authority(parsed.getAuthority())
                .appendPath(DocumentsContract.getDocumentId(parsed)).build().toString();
        } catch (IllegalArgumentException e) { return uri; }
    }

    private boolean isFavorite(SharedPreferences prefs, String id) {
        if (prefs.contains(id)) return prefs.getBoolean(id,false);
        try (Cursor c = getReadableDatabase().rawQuery("SELECT uri FROM locations WHERE track=?",new String[]{id})) {
            while (c.moveToNext()) if (prefs.getBoolean(c.getString(0),false)) return true;
        }
        return false;
    }
    private static String normalize(String value) {
        if (value == null) return "";
        String decomposed = java.text.Normalizer.normalize(value.toLowerCase(Locale.ROOT),
            java.text.Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('ı', 'i');
    }

    private static String searchText(String title, String artist, String album) {
        return normalize(title) + "\n" + normalize(artist) + "\n" + normalize(album);
    }

    void remember(Uri uri, boolean tree) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO sources VALUES (?,?)", new Object[]{uri.toString(), tree ? 1 : 0});
    }

    static final class Report {
        int songs, failures;
        boolean temporary;
        String firstTitle, warning;

        void fail(String reason) {
            failures++;
            if (warning == null) warning = reason;
        }

        void add(String title) {
            if (firstTitle == null) firstTitle = title;
            songs++;
        }

        Map<String,Object> result() {
            Map<String,Object> result = new HashMap<>();
            result.put("temporary", temporary);
            result.put("songs", songs);
            result.put("failures", failures);
            result.put("warning", warning);
            result.put("title", firstTitle);
            return result;
        }
    }

    Map<String,Object> refresh() {
        Report report = new Report();
        Map<String,Boolean> roots = new LinkedHashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT uri,tree FROM sources", null)) {
            while (c.moveToNext()) roots.put(c.getString(0), c.getInt(1) != 0);
        }
        for (Map.Entry<String,Boolean> root : roots.entrySet())
            scan(Uri.parse(root.getKey()), root.getValue(), report);
        return report.result();
    }

    private Cursor query(Uri uri) {
        Cursor c;
        try {
            c = resolver.query(uri, columns, null, null, null);
        } catch (IllegalArgumentException unsupportedProjection) {
            c = resolver.query(uri, null, null, null, null);
        }
        if (c == null) throw new IllegalStateException("Dosya sağlayıcısı yanıt vermedi.");
        return c;
    }

    private static String column(Cursor row, String name) {
        int i = row.getColumnIndex(name);
        return i < 0 || row.isNull(i) ? null : row.getString(i);
    }

    private static void scanError(Report report, RuntimeException failure) {
        if (failure instanceof SQLiteException) throw failure;
        if (failure instanceof SecurityException)
            report.fail("Okuma izni yok. Dosyayı veya klasörü yeniden seç.");
        else
            report.fail("Bazı öğeler okunamadı. Kaynağın erişilebilir olduğunu kontrol et.");
    }

    void scan(Uri source, boolean tree, Report report) {
        SQLiteDatabase db = getWritableDatabase();
        int previousFailures = report.failures;
        int previousSongs = report.songs;
        Set<String> found = new HashSet<>();
        if (tree) {
            ArrayDeque<String> folders = new ArrayDeque<>();
            Set<String> seen = new HashSet<>();
            try {
                folders.add(DocumentsContract.getTreeDocumentId(source));
            } catch (RuntimeException e) {
                scanError(report, e);
                return;
            }
            while (!folders.isEmpty()) {
                String parent = folders.removeFirst();
                if (!seen.add(parent)) continue;
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(source, parent);
                try (Cursor c = query(children)) {
                    while (c.moveToNext()) {
                        try {
                            String id = column(c, Document.COLUMN_DOCUMENT_ID);
                            if (id == null || id.isEmpty()) {
                                report.fail("Dosya sağlayıcısı bir öğenin kimliğini vermedi.");
                                continue;
                            }
                            if (Document.MIME_TYPE_DIR.equals(column(c, Document.COLUMN_MIME_TYPE))) {
                                folders.add(id);
                            } else {
                                index(db, source, DocumentsContract.buildDocumentUriUsingTree(source,id),
                                    c, found, report);
                            }
                        } catch (RuntimeException e) { scanError(report, e); }
                    }
                    android.os.Bundle extras = c.getExtras();
                    if (extras != null && extras.getBoolean(DocumentsContract.EXTRA_LOADING))
                        report.fail("Klasör hâlâ yükleniyor. Yükleme bitince yeniden tara.");
                    if (extras != null && extras.getString(DocumentsContract.EXTRA_ERROR) != null)
                        report.fail("Dosya sağlayıcısı klasörü tam olarak listeleyemedi.");
                } catch (RuntimeException e) { scanError(report, e); }
            }
        } else {
            try (Cursor c = query(source)) {
                if (!c.moveToFirst()) report.fail("Dosya bulunamadı. Yeniden seç.");
                else if (!index(db, source, source, c, found, report))
                    report.fail("Desteklenen bir ses dosyası seç.");
            } catch (RuntimeException e) { scanError(report, e); }
        }

        // An incomplete listing cannot prove that a previously indexed track was removed.
        boolean complete = previousFailures == report.failures;
        if (!complete && report.songs == previousSongs) return;
        db.beginTransaction();
        try {
            remember(source, tree);
            if (complete) {
                List<String> missing = new ArrayList<>();
                String[] args = {source.toString()};
                try (Cursor c = db.rawQuery("SELECT track FROM locations WHERE source=? AND available=1", args)) {
                    while (c.moveToNext()) if (!found.contains(c.getString(0))) missing.add(c.getString(0));
                }
                for (String id : missing) db.execSQL(
                    "UPDATE locations SET available=0 WHERE source=? AND track=?", new Object[]{source.toString(), id});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private boolean index(SQLiteDatabase db, Uri source, Uri uri, Cursor row,
                          Set<String> found, Report report) {
        String name = column(row, Document.COLUMN_DISPLAY_NAME);
        if (name == null || name.trim().isEmpty()) name = "Adsız parça";
        String mime = column(row, Document.COLUMN_MIME_TYPE);
        if (mime == null && source.equals(uri)) {
            try { mime = resolver.getType(uri); } catch (IllegalArgumentException ignored) {}
        }
        if (!(mime != null && mime.toLowerCase(Locale.ROOT).startsWith("audio/")) &&
            !name.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|m4a|aac|flac|wav|ogg|opus|oga|amr|mka|aiff|mid|midi)")) return false;
        String id = favoriteKey(uri.toString());
        if (found.contains(id)) return true;
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("title", name);
        MediaMetadataRetriever media = new MediaMetadataRetriever();
        try {
            media.setDataSource(context, uri);
            String title = media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            if (title != null && !title.trim().isEmpty()) values.put("title", title);
            values.put("artist", media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST));
            values.put("album", media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM));
            values.put("duration", media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            byte[] cover = media.getEmbeddedPicture();
            if (cover != null && cover.length <= 8*1024*1024) values.put("cover", thumbnail(id, cover));
        } catch (SecurityException denied) { throw denied; }
          catch (RuntimeException | IOException ignored) { /* Keep display name for untagged files. */ }
        finally { try { media.release(); } catch (IOException ignored) {} }
        values.put("search_text", searchText(values.getAsString("title"), values.getAsString("artist"), values.getAsString("album")));
        db.beginTransaction();
        try {
            if (db.insertWithOnConflict("tracks", null, values, SQLiteDatabase.CONFLICT_REPLACE) == -1)
                throw new SQLiteException("Şarkı kaydedilemedi.");
            db.execSQL("INSERT OR REPLACE INTO locations VALUES (?,?,?,1)", new Object[]{source.toString(),id,uri.toString()});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        found.add(id);
        report.add(values.getAsString("title"));
        return true;
    }

    private String thumbnail(String id, byte[] data) throws IOException {
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data,0,data.length,opt);
        if (opt.outWidth <= 0 || opt.outHeight <= 0) return null;
        opt.inJustDecodeBounds = false;
        opt.inSampleSize = 1;
        while (Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize > 256) opt.inSampleSize *= 2;
        Bitmap bitmap = BitmapFactory.decodeByteArray(data,0,data.length,opt);
        if (bitmap == null) return null;
        File file = new File(context.getCacheDir(), UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8))+".jpg");
        try (OutputStream out = new FileOutputStream(file)) {
            return bitmap.compress(Bitmap.CompressFormat.JPEG,85,out) ? file.getAbsolutePath() : null;
        } finally { bitmap.recycle(); }
    }

    List<MediaItem> playbackQueue(String search, String scope, String order) {
        List<MediaItem> items = new ArrayList<>();
        for (Map<String,Object> row : list(search, 0, scope, order, true)) {
            String uri = (String)row.get("uri");
            MediaMetadata.Builder tags = new MediaMetadata.Builder()
                .setTitle((String)row.get("title")).setArtist((String)row.get("artist")).setAlbumTitle((String)row.get("album"));
            if (row.get("cover") != null) tags.setArtworkUri(Uri.fromFile(new File((String)row.get("cover"))));
            items.add(new MediaItem.Builder().setUri(uri).setMediaId(uri).setMediaMetadata(tags.build()).build());
        }
        return items;
    }

    List<Map<String,Object>> list(String search, int offset, String scope, String order, boolean queue) {
        String needle = "%" + normalize(search).replace("!", "!!").replace("%","!%").replace("_","!_") + "%";
        String sql = "SELECT title,artist,album,duration,cover,t.id,"
            + "(SELECT uri FROM locations WHERE track=t.id AND available=1 ORDER BY source LIMIT 1) AS uri FROM tracks t ";
        String sort = "title COLLATE NOCASE";
        if ("artist".equals(order)) sort = "artist COLLATE NOCASE,title COLLATE NOCASE";
        if ("duration".equals(order)) sort = "duration DESC";
        if ("history".equals(scope)) {
            sql += "JOIN history h ON h.track=t.id ";
            sort = "h.played DESC";
        } else if (scope != null && scope.matches("[0-9]+")) {
            sql += "JOIN entries e ON e.track=t.id AND e.playlist=" + Long.parseLong(scope) + " ";

        }
        sql += "WHERE search_text LIKE ? ESCAPE '!' ORDER BY " + sort + ",t.id";
        SharedPreferences prefs = context.getSharedPreferences("favorites",Context.MODE_PRIVATE);
        List<Map<String,Object>> result = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(sql,new String[]{needle})) {
            while (c.moveToNext()) {
                if (queue && c.isNull(6)) continue;
                boolean favorite = prefs.getBoolean(c.getString(5),false);
                if (!prefs.contains(c.getString(5)) && c.getString(6) != null)
                    favorite = prefs.getBoolean(c.getString(6),false);
                if ("favorites".equals(scope) && !favorite) continue;
                if (offset-- > 0) continue;
                Map<String,Object> row = new HashMap<>();
                for (int i=0;i<7;i++) row.put(c.getColumnName(i),c.getString(i));
                row.put("available",!c.isNull(6));
                row.put("favorite",favorite);
                result.add(row);
                if (!queue && result.size() == 100) break;
            }
        }
        return result;
    }
}
