package qnet.sched.meta;

import java.util.Random;

/**
 * Sigmoid-quantization for discretizing continuous values into integer decisions.
 * For x in [0, ub], chooses floor(x) or ceil(x) with probability given by a sigmoid
 * over the fractional part.
 */
public final class Quantizer {
    private Quantizer() {}

    public static int sigmoidQuantize(double x, int ub, Random rnd, double alpha) {
        if (ub <= 0) return 0;

        // clamp x to [0, ub]
        if (x < 0.0) x = 0.0;
        if (x > ub)  x = ub;

        int lo = (int) Math.floor(x);
        if (lo >= ub) return ub;

        int hi = lo + 1;
        double frac = x - lo; // [0,1)

        // probability of rounding up around 0.5
        double z = alpha * (frac - 0.5);
        double pUp = 1.0 / (1.0 + Math.exp(-z));

        return (rnd.nextDouble() < pUp) ? hi : lo;
    }
}
