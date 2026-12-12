package app.multitempo.multitempo;

import android.app.Activity;
import android.content.ComponentName;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import io.flutter.plugin.common.EventChannel;
import android.content.Intent;
import android.net.Uri;
import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.MethodChannel;
import java.util.*;
import java.util.concurrent.Callable;

public class MainActivity extends FlutterActivity {
    private static final int FILES = 7301, FOLDER = 7302, SINGLE_FILE = 7303;
    private MusicCatalog db;
    private ListenableFuture<MediaController> connection;
    private MediaController controller;
    private EventChannel.EventSink updates;
    private final Player.Listener miniListener = new Player.Listener() {
        @Override public void onEvents(Player player, Player.Events events) { publishPlayback(); }
    };

    private void publishPlayback() {
        if (updates == null) return;
        Map<String,Object> state = new HashMap<>();
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        if (item != null) {
            CharSequence title = controller.getMediaMetadata().title;
            state.put("title", title == null ? "Adsız parça" : title.toString());
            state.put("playing", controller.getPlayWhenReady() && controller.getPlaybackState() != Player.STATE_ENDED);
            state.put("next", controller.hasNextMediaItem());
        }
        updates.success(state);
    }

    @Override protected void onStart() {
        super.onStart();
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        ListenableFuture<MediaController> pending = new MediaController.Builder(this, token)
            .setListener(new MediaController.Listener() {
                @Override public void onDisconnected(MediaController disconnected) {
                    if (controller == disconnected) {
                        controller = null;
                        publishPlayback();
                    }
                }
            }).buildAsync();
        connection = pending;
        pending.addListener(() -> {
            if (connection != pending) return;
            try {
                controller = pending.get();
                controller.addListener(miniListener);
            } catch (java.util.concurrent.ExecutionException ignored) {
                controller = null;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            publishPlayback();
        }, getMainExecutor());
    }

    @Override protected void onStop() {
        if (controller != null) controller.removeListener(miniListener);
        controller = null;
        if (connection != null) MediaController.releaseFuture(connection);
        connection = null;
        publishPlayback();
        super.onStop();
    }
    private MethodChannel.Result pending;

    @Override public void configureFlutterEngine(FlutterEngine engine) {
        super.configureFlutterEngine(engine);
        new EventChannel(engine.getDartExecutor().getBinaryMessenger(), "multitempo/playback")
            .setStreamHandler(new EventChannel.StreamHandler() {
                public void onListen(Object args, EventChannel.EventSink sink) { updates = sink; publishPlayback(); }
                public void onCancel(Object args) { updates = null; }
            });
        db = new MusicCatalog(getApplicationContext());
        new MethodChannel(engine.getDartExecutor().getBinaryMessenger(),"multitempo/library").setMethodCallHandler((call,result) -> {
            switch (call.method) {
                case "list":
                    String search = call.argument("query");
                    Integer offset = call.argument("offset");
                    background(result, () -> db.list(search == null ? "" : search, offset == null ? 0 : offset,
                        call.argument("scope"), call.argument("sort"), false));
                    break;
                case "collections":
                    Number listId = call.argument("id");
                    background(result, () -> db.collections(call.argument("action"), call.argument("name"),
                        listId == null ? 0 : listId.longValue(), call.argument("track"), call.argument("sort")));
                    break;
                case "showCurrent":
                    if (controller != null && controller.getCurrentMediaItem() != null)
                        startActivity(new Intent(this, PlayerActivity.class));
                    result.success(null);
                    break;
                case "togglePlayback":
                    if (controller != null && controller.getCurrentMediaItem() != null) {
                        if (controller.getPlaybackState() == Player.STATE_ENDED) {
                            controller.seekTo(0);
                            controller.play();
                        } else if (controller.getPlayWhenReady()) controller.pause();
                        else { controller.prepare(); controller.play(); }
                    }
                    result.success(null);
                    break;
                case "nextTrack":
                    if (controller != null && controller.hasNextMediaItem()) controller.seekToNextMediaItem();
                    result.success(null);
                    break;
                case "openPlayer":
                    String uri = call.argument("uri");
                    if (uri == null || !"content".equals(Uri.parse(uri).getScheme())) {
                        result.error("source", "Parçanın kaynağına erişilemiyor.", null);
                        break;
                    }
                    Intent player = new Intent(this, PlayerActivity.class).setData(Uri.parse(uri));
                    player.putExtra("scope", (String) call.argument("scope"));
                    player.putExtra("sort", (String) call.argument("sort"));
                    player.putExtra("query", (String) call.argument("query"));
                    player.putExtra("title", (String) call.argument("title"));
                    player.putExtra("artist", (String) call.argument("artist"));
                    startActivity(player);
                    result.success(null);
                    break;
                case "refresh":
                    background(result, () -> db.refresh());
                    break;
                case "singleFile":
                case "files":
                case "folder":
                    if (pending != null) { result.error("busy","Dosya seçimi zaten açık.",null); return; }
                    boolean tree = call.method.equals("folder");
                    Intent intent = new Intent(tree ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
                    boolean multiple = call.method.equals("files");
                    if (!tree) {
                        intent.setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE)
                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
                    }
                    int requestCode = tree ? FOLDER : (multiple ? FILES : SINGLE_FILE);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    pending = result;
                    try { startActivityForResult(intent, requestCode); }
                    catch (RuntimeException e) { pending=null; result.error("picker","Dosya seçici açılamadı.",null); }
                    break;
                default: result.notImplemented();
            }
        });
    }

    private void background(MethodChannel.Result result, Callable<Object> task) {
        MusicCatalog.worker.execute(() -> {
            try {
                Object value = task.call();
                if (result != null) runOnUiThread(() -> result.success(value));
            } catch (android.database.sqlite.SQLiteConstraintException duplicate) {
                if (result != null) runOnUiThread(() -> result.error("duplicate","Bu liste adı zaten kullanılıyor.",null));
            } catch (android.database.sqlite.SQLiteFullException full) {
                if (result != null) runOnUiThread(() -> result.error("storage","Telefonun depolama alanı dolu.",null));
            } catch (android.database.sqlite.SQLiteException e) {
                if (result != null) runOnUiThread(() -> result.error("database","Müzik kütüphanesi okunamadı veya kaydedilemedi.",null));
            } catch (Exception e) {
                if (result != null) runOnUiThread(() -> result.error("library","Kaynağa erişilemedi. Dosyayı veya klasörü yeniden seç.",null));
            }
        });
    }

    @Override protected void onActivityResult(int request,int status,Intent data) {
        super.onActivityResult(request,status,data);
        if (request != FILES && request != FOLDER && request != SINGLE_FILE) return;
        MethodChannel.Result result = pending;
        pending = null;
        if (status != Activity.RESULT_OK || data == null) {
            if (result != null) result.success(null);
            return;
        }
        Set<Uri> selected = new LinkedHashSet<>();
        if (data.getData()!=null) selected.add(data.getData());
        if (data.getClipData()!=null) for (int i=0;i<data.getClipData().getItemCount();i++) {
            Uri uri=data.getClipData().getItemAt(i).getUri();
            if (uri!=null) selected.add(uri);
        }
        if (selected.isEmpty() || (request != FILES && selected.size() != 1)) {
            if (result != null) result.error("selection", request == FOLDER ?
                "Bir müzik klasörü seç." : "Ses dosyası seçilemedi.", null);
            return;
        }
        background(result, () -> {
            MusicCatalog.Report report = new MusicCatalog.Report();
            for (Uri uri : selected) {
                if (!"content".equals(uri.getScheme())) {
                    report.fail("Android dosya seçicisinden bir müzik kaynağı seç.");
                    continue;
                }
                boolean temporary = false;
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException | IllegalArgumentException e) {
                    // Some providers grant read access for this session only.
                    temporary = true;
                }
                int before = report.songs;
                db.scan(uri, request == FOLDER, report);
                if (temporary && report.songs > before)
                    report.temporary = true;
            }
            return report.result();
        });
    }
}
