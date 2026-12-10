package app.multitempo.multitempo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

final class SoundPanel {
    private final Activity activity;
    private final EqualizerProcessor engine;
    private final SharedPreferences prefs;
    private final LinearLayout content;
    private final TextView info;
    private final View spectrumView;
    private final SeekBar[] frequency = new SeekBar[5], gain = new SeekBar[5];
    private final TextView[] labels = new TextView[5];
    private final CheckBox enabled;
    private final int[] hz, db;
    private boolean updating;

    static EqualizerProcessor.Curve read(SharedPreferences prefs, String key) {
        int[] hz = EqualizerProcessor.DEFAULT_HZ.clone(), db = new int[5];
        for (int i = 0; i < 5; i++) {
            hz[i] = prefs.getInt(key + ".hz" + i, hz[i]);
            db[i] = prefs.getInt(key + ".db" + i, 0);
        }
        return new EqualizerProcessor.Curve(hz, db, prefs.getBoolean(key + ".on", false));
    }

    private void save(String key) {
        SharedPreferences.Editor edit = prefs.edit().putBoolean(key + ".on", enabled.isChecked());
        for (int i = 0; i < 5; i++)
            edit.putInt(key + ".hz" + i, hz[i]).putInt(key + ".db" + i, db[i]);
        edit.apply();
    }

    SoundPanel(Activity owner, EqualizerProcessor processor) {
        activity = owner;
        engine = processor;
        prefs = owner.getSharedPreferences("sound", Activity.MODE_PRIVATE);
        hz = engine.requested.hz.clone();
        db = engine.requested.gain.clone();
        content = new LinearLayout(owner);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(16 * owner.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        enabled = new CheckBox(owner);
        enabled.setText("Ekolayzır");
        enabled.setChecked(engine.requested.enabled);
        content.addView(enabled);
        info = new TextView(owner);
        content.addView(info);
        spectrumView = new View(owner) {
            final Paint paint = new Paint();
            @Override protected void onDraw(Canvas canvas) {
                float[] levels = engine.spectrum;
                if (levels == null || SystemClock.elapsedRealtime() - engine.lastFrame > 700) return;
                paint.setColor(0xffffbf70);
                float step = getWidth() / (float)levels.length;
                for (int i = 0; i < levels.length; i++)
                    canvas.drawRect(i * step, getHeight() * (1 - levels[i]), (i + 0.8f) * step, getHeight(), paint);
            }
        };
        content.addView(spectrumView, -1, pad * 5);
        Button profiles = new Button(owner);
        profiles.setText("Profil seç");
        profiles.setOnClickListener(v -> chooseProfile());
        content.addView(profiles);
        Button store = new Button(owner);
        store.setText("Özel profil kaydet");
        store.setOnClickListener(v -> {
            EditText name = new EditText(owner);
            name.setHint("Profil adı");
            name.setSingleLine();
            new AlertDialog.Builder(owner).setTitle("Profili kaydet").setView(name)
                .setNegativeButton("Vazgeç", null).setPositiveButton("Kaydet", (dialog, button) -> {
                    String value = name.getText().toString().trim();
                    if (!value.isEmpty()) save("user." + value);
                }).show();
        });
        content.addView(store);
        for (int i = 0; i < 5; i++) {
            labels[i] = new TextView(owner);
            content.addView(labels[i]);
            frequency[i] = slider(i, true);
            gain[i] = slider(i, false);
        }
        enabled.setOnCheckedChangeListener((v, checked) -> apply());
        display();
    }

    private SeekBar slider(int index, boolean pitch) {
        SeekBar bar = new SeekBar(activity);
        bar.setMax(pitch ? 1000 : 24);
        bar.setContentDescription((index + 1) + (pitch ? ". bant frekansı" : ". bant kazancı"));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) { save("current"); }
            public void onProgressChanged(SeekBar b, int value, boolean user) {
                if (!user) return;
                if (pitch) hz[index] = (int)Math.round(20 * Math.pow(1000, value / 1000.0));
                else db[index] = value - 12;
                updateCurve();
            }
        });
        content.addView(bar);
        return bar;
    }

    private void updateCurve() {
        engine.requested = new EqualizerProcessor.Curve(hz, db, enabled.isChecked());
        for (int i = 0; i < 5; i++) labels[i].setText(hz[i] + " Hz   " + (db[i] > 0 ? "+" : "") + db[i] + " dB");
    }

    private void apply() {
        if (updating) return;
        updateCurve();
        save("current");
    }

    private void display() {
        for (int i = 0; i < 5; i++) {
            frequency[i].setProgress((int)Math.round(1000 * Math.log(hz[i] / 20.0) / Math.log(1000)));
            gain[i].setProgress(db[i] + 12);
        }
        apply();
    }

    private void chooseProfile() {
        List<String> names = new ArrayList<>(java.util.Arrays.asList("Düz", "Bas", "Vokal", "Tiz"));
        int[][] presets = {{0,0,0,0,0}, {5,2,0,0,0}, {-2,0,3,2,-1}, {0,0,0,2,4}};
        for (String key : prefs.getAll().keySet())
            if (key.startsWith("user.") && key.endsWith(".on")) names.add(key.substring(5, key.length() - 3));
        new AlertDialog.Builder(activity).setTitle("Ses profili")
            .setItems(names.toArray(new String[0]), (dialog, index) -> {
                EqualizerProcessor.Curve curve = index < presets.length
                    ? new EqualizerProcessor.Curve(EqualizerProcessor.DEFAULT_HZ, presets[index], true)
                    : read(prefs, "user." + names.get(index));
                System.arraycopy(curve.hz, 0, hz, 0, 5);
                System.arraycopy(curve.gain, 0, db, 0, 5);
                updating = true;
                enabled.setChecked(curve.enabled);
                updating = false;
                display();
            }).show();
    }

    private String route() {
        if (Build.VERSION.SDK_INT < 33) return "Çıkış bilgisi kullanılamıyor";
        AudioManager manager = activity.getSystemService(AudioManager.class);
        AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        try {
            List<AudioDeviceInfo> devices = manager.getAudioDevicesForAttributes(attrs);
            if (!devices.isEmpty()) return "Android çıkışı · " + devices.get(0).getProductName();
        } catch (SecurityException ignored) {}
        return "Çıkış belirlenemedi";
    }

    private final Runnable refresh = new Runnable() {
        long nextRoute;
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            if (now >= nextRoute) {
                boolean live = engine.spectrum != null && now - engine.lastFrame < 700;
                info.setText(route() + "\n" + (live ? "PCM · " + engine.rate + " Hz · " + engine.channels + " kanal"
                    : "Spektrum kapalı · PCM bekleniyor"));
                nextRoute = now + 1000;
            }
            spectrumView.invalidate();
            content.postDelayed(this, 67);
        }
    };

    void show() {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Ses ayarları")
            .setView(scroll).setPositiveButton("Kapat", null).create();
        dialog.setOnDismissListener(d -> {
            engine.analyzing = false;
            content.removeCallbacks(refresh);
            save("current");
        });
        dialog.show();
        engine.analyzing = true;
        content.post(refresh);
    }
}
