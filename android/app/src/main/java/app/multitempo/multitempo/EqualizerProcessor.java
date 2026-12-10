package app.multitempo.multitempo;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;
import java.util.Arrays;

final class EqualizerProcessor extends BaseAudioProcessor {
    static final int[] DEFAULT_HZ = {60, 250, 1000, 4000, 12000};
    static final class Curve {
        final int[] hz, gain;
        final boolean enabled;
        final double preamp;
        Curve(int[] hz, int[] gain, boolean enabled) {
            this.hz = hz.clone();
            this.gain = gain.clone();
            this.enabled = enabled;
            int boost = 0;
            for (int db : gain) boost += Math.max(0, db);
            preamp = Math.pow(10, -boost / 20.0);
        }
    }

    volatile Curve requested = new Curve(DEFAULT_HZ, new int[5], false);
    volatile int rate, channels;
    volatile boolean analyzing;
    volatile float[] spectrum;
    volatile long lastFrame;
    private Curve active;
    private double[][] delay;
    private final double[][] coeff = new double[5][5];
    private final SpectrumAnalyzer analyzer = new SpectrumAnalyzer();

    @Override protected AudioFormat onConfigure(AudioFormat format) {
        return format.encoding == C.ENCODING_PCM_16BIT ? format : AudioFormat.NOT_SET;
    }

    @Override protected void onFlush() {
        rate = inputAudioFormat.sampleRate;
        channels = inputAudioFormat.channelCount;
        delay = new double[5][Math.max(0, channels * 2)];
        active = null;
        spectrum = null;
        analyzer.reset();
    }

    @Override protected void onReset() {
        rate = channels = 0;
        spectrum = null;
    }

    // Normalized peaking biquads, Q = 1. Each channel owns two delay values per band.
    private void configure(Curve curve) {
        for (int i = 0; i < 5; i++) {
            Arrays.fill(delay[i], 0);
            double omega = 2 * Math.PI * curve.hz[i] / rate;
            double a = Math.pow(10, curve.gain[i] / 40.0);
            double alpha = Math.sin(omega) / 2;
            double norm = 1 + alpha / a;
            double[] b = coeff[i];
            b[0] = (1 + alpha * a) / norm;
            b[1] = -2 * Math.cos(omega) / norm;
            b[2] = (1 - alpha * a) / norm;
            b[3] = b[1];
            b[4] = (1 - alpha / a) / norm;
        }
        active = curve;
    }

    @Override public void queueInput(ByteBuffer input) {
        Curve curve = requested;
        if (curve != active) configure(curve);
        ByteBuffer output = replaceOutputBuffer(input.remaining());
        boolean capture = analyzing;
        if (channels <= 0 || (!capture && !curve.enabled)) {
            output.put(input).flip();
            return;
        }
        while (input.remaining() >= channels * 2) {
            double sum = 0;
            for (int channel = 0; channel < channels; channel++) {
                double x = input.getShort();
                if (curve.enabled) {
                    x *= curve.preamp;
                    int j = 2 * channel;
                    for (int i = 0; i < 5; i++) {
                        if (curve.gain[i] == 0 || curve.hz[i] * 2 >= rate) continue;
                        double[] b = coeff[i], z = delay[i];
                        double y = b[0] * x + z[j];
                        z[j] = b[1] * x - b[3] * y + z[j + 1];
                        z[j + 1] = b[2] * x - b[4] * y;
                        x = y;
                    }
                }
                short sample = (short)Math.max(-32768, Math.min(32767, Math.round(x)));
                output.putShort(sample);
                sum += sample;
            }
            if (capture) {
                float[] frame = analyzer.accept(sum / (32768.0 * channels), rate);
                if (frame != null) {
                    spectrum = frame;
                    lastFrame = android.os.SystemClock.elapsedRealtime();
                }
            }
        }
        output.flip();
    }
}
