package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class SCSOAllocator implements Scheduler {

    @Override public String name() { return "SCSO"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int n = f.paths().size();
        if (n == 0) return new AllocationResult(new HashMap<>());

        Random rnd = p.rng();
        int popSize = Math.max(10, p.scsoAgents);
        int iters   = Math.max(20, p.scsoIterations);

        double[] ub = new double[n];
        for (int i=0;i<n;i++) ub[i] = Math.max(0, FlowUtils.pathBottleneckCap(f, i));

        // roulette weights proportional to angle value (1..360)
        double total = (360.0 * 361.0) / 2.0;
        double[] cdf = new double[360];
        double acc = 0.0;
        for (int i=1;i<=360;i++) {
            acc += i / total;
            cdf[i-1] = acc;
        }

        double[][] X = new double[popSize][n];

        double[] best = new double[n];
        int[] bestInt = null;
        double bestFit = Double.NEGATIVE_INFINITY;

        for (int i=0;i<popSize;i++) {
            int[] xi = FlowUtils.randomFeasible(f, g, rnd);
            for (int d=0; d<n; d++) X[i][d] = xi[d];

            int[] xInt = roundAndRepair(X[i], f, g, p, rnd);
            double fit = FlowUtils.fitness(xInt, f, p);
            if (fit > bestFit) {
                bestFit = fit;
                bestInt = xInt;
                System.arraycopy(X[i], 0, best, 0, n);
            }
        }

        final double ss = 2.0;

        for (int t=0; t<iters; t++) {
            double guides_r = ss - (ss * t / (double)iters);

            double[][] Xnew = new double[popSize][n];

            for (int i=0;i<popSize;i++) {
                double r = rnd.nextDouble() * guides_r;
                double R = (2.0 * guides_r) * rnd.nextDouble() - guides_r;

                for (int d=0; d<n; d++) {
                    int thetaDeg = rouletteAngle(rnd, cdf); // 1..360
                    double theta = thetaDeg; // match python numeric input to cos()

                    if (-1.0 <= R && R <= 1.0) {
                        double randPos = Math.abs(rnd.nextDouble() * best[d] - X[i][d]);
                        Xnew[i][d] = best[d] - r * randPos * Math.cos(theta);
                    } else {
                        int cp = rnd.nextInt(popSize);
                        Xnew[i][d] = r * (X[cp][d] - rnd.nextDouble() * X[i][d]);
                    }

                    if (Xnew[i][d] < 0.0) Xnew[i][d] = 0.0;
                    if (Xnew[i][d] > ub[d]) Xnew[i][d] = ub[d];
                }
            }

            for (int i=0;i<popSize;i++) {
                X[i] = Xnew[i];

                int[] xInt = roundAndRepair(X[i], f, g, p, rnd);
                double fit = FlowUtils.fitness(xInt, f, p);
                if (fit > bestFit) {
                    bestFit = fit;
                    bestInt = xInt;
                    System.arraycopy(X[i], 0, best, 0, n);
                }
            }
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(bestInt, f);
        FlowUtils.writeEdgeFlowsFromPathFlows(g, flowMap);
        return new AllocationResult(flowMap);
    }

    private static int rouletteAngle(Random rnd, double[] cdf) {
        double r = rnd.nextDouble();
        for (int i=0;i<cdf.length;i++) {
            if (r <= cdf[i]) return i + 1;
        }
        return 360;
    }

    private static int[] roundAndRepair(double[] x, FlowUtils.Flattened f, Graph<Node, QEdge> g, Params p, Random rnd) {
        int[] xi = new int[x.length];
        for (int i=0;i<x.length;i++) {
            int ub = (int)Math.round(Math.max(0.0, FlowUtils.pathBottleneckCap(f, i)));
            if (p.useSigmoidQuantization) {
                xi[i] = Quantizer.sigmoidQuantize(x[i], ub, rnd, p.sigmoidAlpha);
            } else {
                int v = (int)Math.round(x[i]);
                if (v < 0) v = 0;
                if (v > ub) v = ub;
                xi[i] = v;
            }
        }
        FlowUtils.repairToFeasible(xi, f, g);
        return xi;
    }
}
