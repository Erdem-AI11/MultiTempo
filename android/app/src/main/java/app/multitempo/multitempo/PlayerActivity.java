package app.multitempo.multitempo;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.media3.ui.PlayerView;
import androidx.media3.common.util.RepeatModeUtil;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.concurrent.ExecutionException;

public final class PlayerActivity extends Activity {
    private PlayerView view;
    private TextView status;
    private ListenableFuture<MediaController> connection;
    private boolean requested;
    private android.app.AlertDialog queueDialog;
    private android.app.AlertDialog queueActions;
    private Button retry;
    private Button skip;
    private Button favorite;
    private android.widget.ImageView artwork;
    private android.widget.SeekBar volume;

    private void updateTrack(Player player) {
        MediaItem item = player.getCurrentMediaItem();
        if (item == null) status.setText("Oynatma kuyruğu boş.");
        favorite.setEnabled(item != null);
        boolean saved = item != null && getSharedPreferences("favorites", MODE_PRIVATE)
            .getBoolean(MusicCatalog.favoriteKey(item.mediaId),
                getSharedPreferences("favorites", MODE_PRIVATE).getBoolean(item.mediaId, false));
        favorite.setText(saved ? "Favorilerden çıkar" : "Favorilere ekle");
        android.net.Uri cover = player.getMediaMetadata().artworkUri;
        artwork.setImageDrawable(null);
        if (cover != null) artwork.setImageURI(cover);
        artwork.setVisibility(artwork.getDrawable() == null ? android.view.View.GONE : android.view.View.VISIBLE);
    }
    private final Player.Listener listener = new Player.Listener() {
        @Override public void onEvents(Player player, Player.Events events) {
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) || events.contains(Player.EVENT_MEDIA_METADATA_CHANGED))
                updateTrack(player);
            retry.setVisibility(player.getPlayerError() == null ? android.view.View.GONE : android.view.View.VISIBLE);
            skip.setVisibility(player.getPlayerError() != null && player.hasNextMediaItem()
                ? android.view.View.VISIBLE : android.view.View.GONE);
            if (events.contains(Player.EVENT_VOLUME_CHANGED)) volume.setProgress(Math.round(player.getVolume() * 100));
        }

        @Override public void onMediaMetadataChanged(MediaMetadata metadata) {
            if (metadata.title != null) status.setText(metadata.title);
        }

        @Override public void onPlayerError(PlaybackException error) {
            status.setText("Parça açılamadı. Dosyanın erişilebilir olduğunu kontrol et.");
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        requested = state != null && state.getBoolean("requested");
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        Button back = new Button(this);
        back.setText("Kütüphaneye dön");
        back.setOnClickListener(v -> {
            if (isTaskRoot()) startActivity(new Intent(this, MainActivity.class));
            finish();
        });
        LinearLayout navigation = new LinearLayout(this);
        navigation.addView(back, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button queue = new Button(this);
        queue.setText("Kuyruk");
        queue.setOnClickListener(v -> showQueue());
        navigation.addView(queue);
        Button sound = new Button(this);
        sound.setText("EQ");
        sound.setContentDescription("Ekolayzır ve spektrum");
        sound.setOnClickListener(v -> {
            EqualizerProcessor processor = PlaybackService.sound;
            if (processor != null) new SoundPanel(this, processor).show();
            else android.widget.Toast.makeText(this, "Oynatıcı bağlantısı bekleniyor.", android.widget.Toast.LENGTH_SHORT).show();
        });
        navigation.addView(sound);
        for (Button button : new Button[]{back, queue, sound}) {
            button.setAllCaps(false);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
        }
        layout.addView(navigation);
        status = new TextView(this);
        status.setTextSize(22);
        status.setMaxLines(2);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setText(getIntent().getData() == null ? "Oynatıcı" : getIntent().getStringExtra("title"));
        layout.addView(status);
        artwork = new android.widget.ImageView(this);
        artwork.setContentDescription("Albüm kapağı");
        artwork.setVisibility(android.view.View.GONE);
        layout.addView(artwork, new LinearLayout.LayoutParams(-1, (int)(100 * getResources().getDisplayMetrics().density)));
        favorite = new Button(this);
        favorite.setText("Favorilere ekle");
        favorite.setEnabled(false);
        favorite.setOnClickListener(v -> {
            Player player = view.getPlayer();
            if (player == null || player.getCurrentMediaItem() == null) return;
            String id = player.getCurrentMediaItem().mediaId;
            android.content.SharedPreferences prefs = getSharedPreferences("favorites", MODE_PRIVATE);
            String key = MusicCatalog.favoriteKey(id);
            prefs.edit().putBoolean(key, !prefs.getBoolean(key, prefs.getBoolean(id, false))).apply();
            updateTrack(player);
        });
        layout.addView(favorite);
        volume = new android.widget.SeekBar(this);
        volume.setContentDescription("Oynatıcı ses düzeyi");
        volume.setMax(100);
        volume.setEnabled(false);
        volume.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(android.widget.SeekBar bar) {}
            public void onStopTrackingTouch(android.widget.SeekBar bar) {}
            public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                if (user && view.getPlayer() != null) view.getPlayer().setVolume(value / 100f);
            }
        });
        layout.addView(volume);
        retry = new Button(this);
        retry.setText("Yeniden dene");
        skip = new Button(this);
        skip.setText("Sonraki parçaya geç");
        for (Button button : new Button[]{retry, skip}) {
            layout.addView(button);
            button.setVisibility(android.view.View.GONE);
            button.setOnClickListener(v -> {
                Player player = view.getPlayer();
                if (player == null) return;
                if (v == skip && player.hasNextMediaItem()) player.seekToNextMediaItem();
                status.setText(player.getMediaMetadata().title);
                player.prepare();
                player.play();
            });
        }
        view = new PlayerView(this);
        view.setShowShuffleButton(true);
        view.setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_ONE | RepeatModeUtil.REPEAT_TOGGLE_MODE_ALL);
        view.setControllerShowTimeoutMs(0);
        view.setControllerHideOnTouch(false);
        layout.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(layout);
    }

    private void showQueue() {
        Player player = view.getPlayer();
        if (player == null) return;
        android.widget.ListView list = new android.widget.ListView(this);
        android.widget.ArrayAdapter<String> rows = new android.widget.ArrayAdapter<>(this,
            android.R.layout.simple_list_item_1);
        list.setAdapter(rows);
        Runnable refresh = () -> {
            rows.setNotifyOnChange(false);
            rows.clear();
            for (int i = 0; i < player.getMediaItemCount(); i++) {
                MediaItem item = player.getMediaItemAt(i);
                String prefix = i == player.getCurrentMediaItemIndex() ? "Çalan · " : "";
                rows.add(prefix + (i + 1) + ". " + item.mediaMetadata.title);
            }
            rows.notifyDataSetChanged();
        };
        refresh.run();
        Player.Listener changes = new Player.Listener() {
            @Override public void onEvents(Player p, Player.Events events) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
                    refresh.run();
            }
        };
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
            .setTitle("Oynatma kuyruğu").setView(list).setPositiveButton("Kapat", null).create();
        queueDialog = dialog;
        player.addListener(changes);
        dialog.setOnDismissListener(d -> {
            player.removeListener(changes);
            queueDialog = null;
        });
        list.setOnItemClickListener((parent, row, index, ignored) -> {
            if (index >= player.getMediaItemCount()) return;
            MediaItem item = player.getMediaItemAt(index);
            java.util.List<String> options = new java.util.ArrayList<>();
            options.add("Oynat");
            if (index > 0) options.add("Yukarı taşı");
            if (index + 1 < player.getMediaItemCount()) options.add("Aşağı taşı");
            options.add("Kuyruktan çıkar");
            queueActions = new android.app.AlertDialog.Builder(this).setTitle(item.mediaMetadata.title)
                .setItems(options.toArray(new String[0]), (d, choice) -> {
                    int at = 0;
                    while (at < player.getMediaItemCount() && !item.mediaId.equals(player.getMediaItemAt(at).mediaId)) at++;
                    if (at >= player.getMediaItemCount()) return;
                    switch (options.get(choice)) {
                        case "Oynat": player.seekToDefaultPosition(at); player.prepare(); player.play(); break;
                        case "Yukarı taşı": if (at > 0) player.moveMediaItem(at, at - 1); break;
                        case "Aşağı taşı": if (at + 1 < player.getMediaItemCount()) player.moveMediaItem(at, at + 1); break;
                        case "Kuyruktan çıkar": player.removeMediaItem(at); break;
                    }
                }).show();
        });
        if (player.getMediaItemCount() == 0) dialog.setMessage("Kuyruk boş.");
        dialog.show();
        list.setSelection(Math.max(0, player.getCurrentMediaItemIndex()));
    }

    @Override protected void onStart() {
        super.onStart();
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        ListenableFuture<MediaController> pending = new MediaController.Builder(this, token)
            .setListener(new MediaController.Listener() {
                @Override public void onDisconnected(MediaController disconnected) {
                    if (view.getPlayer() != disconnected) return;
                    view.setPlayer(null);
                    if (queueActions != null) queueActions.dismiss();
                    if (queueDialog != null) queueDialog.dismiss();
                    volume.setEnabled(false);
                    favorite.setEnabled(false);
                    retry.setVisibility(android.view.View.GONE);
                    skip.setVisibility(android.view.View.GONE);
                    status.setText("Bağlantı kesildi. Oynatıcıyı yeniden aç.");
                }
            }).buildAsync();
        connection = pending;
        pending.addListener(() -> {
            if (connection != pending) return;
            try {
                MediaController controller = pending.get();
                view.setPlayer(controller);
                controller.addListener(listener);
                String id = getIntent().getDataString();
                MediaItem current = controller.getCurrentMediaItem();
                if (id != null && !requested) {
                    MediaMetadata metadata = new MediaMetadata.Builder()
                        .setTitle(getIntent().getStringExtra("title"))
                        .setArtist(getIntent().getStringExtra("artist")).build();
                    Bundle extras = new Bundle();
                    extras.putString("scope", getIntent().getStringExtra("scope"));
                    extras.putString("sort", getIntent().getStringExtra("sort"));
                    extras.putString("query", getIntent().getStringExtra("query"));
                    MediaItem.RequestMetadata request = new MediaItem.RequestMetadata.Builder()
                        .setExtras(extras).build();
                    long position = current != null && id.equals(current.mediaId)
                        && controller.getPlaybackState() != Player.STATE_ENDED ? controller.getCurrentPosition() : 0;
                    controller.setMediaItem(new MediaItem.Builder().setRequestMetadata(request).setUri(id)
                        .setMediaId(id).setMediaMetadata(metadata).build(), position);

                    controller.prepare();
                    controller.play();
                    requested = true;
                }
                if (id == null && current == null) status.setText("Oynatma kuyruğu boş.");
                if (controller.getMediaMetadata().title != null)
                    status.setText(controller.getMediaMetadata().title);
                volume.setProgress(Math.round(controller.getVolume() * 100));
                volume.setEnabled(controller.isCommandAvailable(Player.COMMAND_SET_VOLUME));
                updateTrack(controller);
                if (controller.getPlayerError() != null) {
                    retry.setVisibility(android.view.View.VISIBLE);
                    skip.setVisibility(controller.hasNextMediaItem() ? android.view.View.VISIBLE : android.view.View.GONE);
                }
                view.showController();
                if (controller.getPlayerError() != null) listener.onPlayerError(controller.getPlayerError());
            } catch (ExecutionException e) {
                status.setText("Oynatıcıya bağlanılamadı.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, getMainExecutor());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("requested", requested);
    }

    @Override protected void onStop() {
        if (queueActions != null) { queueActions.dismiss(); queueActions = null; }
        if (queueDialog != null) queueDialog.dismiss();
        Player player = view.getPlayer();
        if (player != null) player.removeListener(listener);
        view.setPlayer(null);
        if (connection != null) MediaController.releaseFuture(connection);
        connection = null;
        super.onStop();
    }
}
