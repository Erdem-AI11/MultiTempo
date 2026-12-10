package app.multitempo.multitempo;

import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONException;

final class PlaybackCheckpoint implements Player.Listener {
    private final SharedPreferences prefs;
    private final Player player;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::savePosition;

    PlaybackCheckpoint(Player player, SharedPreferences prefs) {
        this.player = player;
        this.prefs = prefs;
        restorePaused();
        player.addListener(this);
    }

    private void restorePaused() {
        try {
            JSONArray rows = new JSONArray(prefs.getString("queue", "[]"));
            ArrayList<MediaItem> items = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONArray row = rows.getJSONArray(i);
                String id = row.getString(0);
                if (!"content".equals(Uri.parse(id).getScheme())) throw new JSONException("Invalid source");
                MediaMetadata.Builder tags = new MediaMetadata.Builder().setTitle(row.getString(1))
                    .setArtist(row.optString(2)).setAlbumTitle(row.optString(3));
                if (!row.optString(4).isEmpty()) tags.setArtworkUri(Uri.parse(row.getString(4)));
                items.add(new MediaItem.Builder().setMediaId(id).setUri(id).setMediaMetadata(tags.build()).build());
            }
            if (items.isEmpty()) return;
            int index = Math.max(0, Math.min(items.size() - 1, prefs.getInt("index", 0)));
            player.setPlayWhenReady(false);
            player.setVolume(prefs.getFloat("volume", 1f));
            player.setRepeatMode(prefs.getInt("repeat", Player.REPEAT_MODE_OFF));
            player.setShuffleModeEnabled(prefs.getBoolean("shuffle", false));
            player.setMediaItems(items, index, Math.max(0L, prefs.getLong("position", 0L)));
        } catch (JSONException | ClassCastException invalid) {
            prefs.edit().clear().apply();
        }
    }

    private void savePosition() {
        save(false);
    }

    private void save(boolean queueChanged) {
        handler.removeCallbacks(tick);
        if (player.getMediaItemCount() == 0) {
            prefs.edit().clear().apply();
            return;
        }
        SharedPreferences.Editor edit = prefs.edit();
        if (queueChanged) {
            JSONArray rows = new JSONArray();
            for (int i = 0; i < player.getMediaItemCount(); i++) {
                MediaItem item = player.getMediaItemAt(i);
                MediaMetadata tags = item.mediaMetadata;
                rows.put(new JSONArray().put(item.mediaId)
                    .put(tags.title == null ? "Adsız parça" : tags.title.toString())
                    .put(tags.artist == null ? "" : tags.artist.toString())
                    .put(tags.albumTitle == null ? "" : tags.albumTitle.toString())
                    .put(tags.artworkUri == null ? "" : tags.artworkUri.toString()));
            }
            edit.putString("queue", rows.toString());
        }
        edit.putInt("index", player.getCurrentMediaItemIndex())
            .putLong("position", player.getPlaybackState() == Player.STATE_ENDED ? 0L : player.getCurrentPosition())
            .putFloat("volume", player.getVolume())
            .putBoolean("shuffle", player.getShuffleModeEnabled())
            .putInt("repeat", player.getRepeatMode()).apply();
        if (player.isPlaying()) handler.postDelayed(tick, 15000L);
    }

    @Override public void onEvents(Player source, Player.Events events) {
        boolean changed = events.contains(Player.EVENT_TIMELINE_CHANGED);
        if (changed || events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_VOLUME_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED)) save(changed);
    }

    void close() {
        player.removeListener(this);
        save(true);
        handler.removeCallbacks(tick);
    }
}
