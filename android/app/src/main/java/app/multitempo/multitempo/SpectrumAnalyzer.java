package app.multitempo.multitempo;

import java.util.Arrays;

final class SpectrumAnalyzer {
    private static final int SIZE = 2048;
    private final double[] real = new double[SIZE], imag = new double[SIZE];
    private final double[] window = new double[SIZE];
    private int count, skip;

    SpectrumAnalyzer() {
        for (int i = 0; i < SIZE; i++)
            window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (SIZE - 1));
    }

    void reset() { count = skip = 0; }

    float[] accept(double sample, int rate) {
        if (skip > 0) { skip--; return null; }
        real[count] = sample * window[count];
        if (++count < SIZE) return null;
        count = 0;
        skip = Math.max(0, rate / 15 - SIZE);
        Arrays.fill(imag, 0);
        transform();
        float[] bands = new float[24];
        double range = Math.log(Math.min(20000, rate / 2.0) / 20);
        for (int i = 1; i < SIZE / 2; i++) {
            double hz = i * (double)rate / SIZE;
            if (hz < 20 || hz >= 20000) continue;
            int band = Math.min(23, (int)(24 * Math.log(hz / 20) / range));
            double amplitude = 4 * Math.hypot(real[i], imag[i]) / SIZE;
            double level = 1 + 20 * Math.log10(Math.max(amplitude, 0.0001)) / 80;
            bands[band] = Math.max(bands[band], (float)Math.min(1, level));
        }
        return bands;
    }

    private void transform() {
        for (int i = 1, j = 0; i < SIZE; i++) {
            int bit = SIZE >> 1;
            while ((j & bit) != 0) { j ^= bit; bit >>= 1; }
            j ^= bit;
            if (i < j) {
                double temp = real[i];
                real[i] = real[j];
                real[j] = temp;
            }
        }
        for (int width = 2; width <= SIZE; width *= 2) {
            double angle = -2 * Math.PI / width;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            for (int start = 0; start < SIZE; start += width) {
                double c = 1, s = 0;
                for (int i = start; i < start + width / 2; i++) {
                    int j = i + width / 2;
                    double x = c * real[j] - s * imag[j];
                    double y = s * real[j] + c * imag[j];
                    real[j] = real[i] - x;
                    imag[j] = imag[i] - y;
                    real[i] += x;
                    imag[i] += y;
                    double next = c * cos - s * sin;
                    s = s * cos + c * sin;
                    c = next;
                }
            }
        }
    }
}
