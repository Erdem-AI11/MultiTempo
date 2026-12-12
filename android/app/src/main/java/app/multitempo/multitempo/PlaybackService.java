package app.multitempo.multitempo;

import android.app.PendingIntent;
import android.content.Context;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.common.audio.AudioProcessor;
import android.content.Intent;
import com.google.common.util.concurrent.SettableFuture;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.List;

import androidx.media3.common.MediaItem;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

public final class PlaybackService extends MediaSessionService {
    static volatile EqualizerProcessor sound;
    private MediaSession session;
    private MusicCatalog catalog;
    private PlaybackCheckpoint checkpoint;

    private final MediaSession.Callback callback = new MediaSession.Callback() {
        @Override public MediaSession.ConnectionResult onConnect(MediaSession session,
                MediaSession.ControllerInfo controller) {
            if (controller.getUid() == android.os.Process.myUid())
                return MediaSession.Callback.super.onConnect(session, controller);
            if (!controller.isTrusted()) return MediaSession.ConnectionResult.reject();
            Player.Commands transport = new Player.Commands.Builder()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_STOP)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_TIMELINE)
                .add(Player.COMMAND_GET_METADATA)
                .build();
            return new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(transport).build();
        }

        @Override public ListenableFuture<MediaSession.MediaItemsWithStartPosition>
        onSetMediaItems(MediaSession session, MediaSession.ControllerInfo controller,
                        List<MediaItem> items, int startIndex, long position) {
            if (items.size() != 1 || items.get(0).requestMetadata.extras == null
                    || !items.get(0).requestMetadata.extras.containsKey("query"))
                return MediaSession.Callback.super.onSetMediaItems(session, controller, items, startIndex, position);
            MediaItem selected = items.get(0);
            String search = selected.requestMetadata.extras.getString("query", "");
            SettableFuture<MediaSession.MediaItemsWithStartPosition> result =
                SettableFuture.create();
            MusicCatalog.worker.execute(() -> {
                try {
                    List<MediaItem> queue = catalog.playbackQueue(search,
                        selected.requestMetadata.extras.getString("scope"),
                        selected.requestMetadata.extras.getString("sort"));
                    for (int i = 0; i < queue.size(); i++) {
                        if (selected.mediaId.equals(queue.get(i).mediaId)) {
                            result.set(new MediaSession.MediaItemsWithStartPosition(queue, i, position));
                            return;
                        }
                    }
                    result.setException(new IllegalArgumentException("Parça artık listede yok."));
                } catch (RuntimeException e) {
                    result.setException(e);
                }
            });
            return result;
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        AudioAttributes audio = new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build();
        EqualizerProcessor processor = new EqualizerProcessor();
        processor.requested = SoundPanel.read(getSharedPreferences("sound", MODE_PRIVATE), "current");
        sound = processor;
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this) {
            @Override protected AudioSink buildAudioSink(Context context, boolean floatOutput, boolean playbackParams) {
                return new DefaultAudioSink.Builder(context)
                    .setAudioProcessors(new AudioProcessor[]{processor}).build();
            }
        };
        ExoPlayer player = new ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build();
        checkpoint = new PlaybackCheckpoint(player, getSharedPreferences("playback_checkpoint", MODE_PRIVATE));
        catalog = new MusicCatalog(getApplicationContext());
        player.addListener(new Player.Listener() {
            private String lastPlayed;
            @Override public void onEvents(Player source, Player.Events events) {
                MediaItem current = source.getCurrentMediaItem();
                if (current == null) { lastPlayed = null; return; }
                if (!source.isPlaying() || current.mediaId.equals(lastPlayed)) return;
                String uri = current.mediaId;
                lastPlayed = uri;
                MusicCatalog.worker.execute(() -> {
                    try { catalog.recordPlay(uri); }
                    catch (android.database.sqlite.SQLiteException error) {
                        android.util.Log.w("MultiTempo", "Dinleme geçmişi kaydedilemedi.");
                    }
                });
            }
        });
        Intent openPlayer = new Intent(this, PlayerActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent sessionActivity = PendingIntent.getActivity(this, 0, openPlayer,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        session = new MediaSession.Builder(this, player)
            .setCallback(callback)
            .setSessionActivity(sessionActivity)
            .build();
    }

    @Override public MediaSession onGetSession(MediaSession.ControllerInfo controller) {
        return session;
    }

    @Override public void onDestroy() {
        sound = null;
        checkpoint.close();
        session.getPlayer().release();
        session.release();
        MusicCatalog.worker.execute(catalog::close);
        super.onDestroy();
    }
}
