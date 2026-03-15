package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class HBAAllocator implements Scheduler {

    @Override public String name() { return "HBA"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int n = f.paths().size();
        if (n == 0) return new AllocationResult(new HashMap<>());

        Random rnd = p.rng();
        int popSize = Math.max(10, p.hbaAgents);
        int iters   = Math.max(20, p.hbaIterations);

        double[] ub = new double[n];
        for (int i=0;i<n;i++) ub[i] = Math.max(0, FlowUtils.pathBottleneckCap(f, i));

        final double beta = 6.0;
        final double C = 2.0;
        final double EPS = 1e-12;

        double[][] X = new double[popSize][n];
        double[] fit = new double[popSize];

        double[] best = new double[n];
        int[] bestInt = null;
        double bestFit = Double.NEGATIVE_INFINITY;

        for (int i=0;i<popSize;i++) {
            int[] xi = FlowUtils.randomFeasible(f, g, rnd);
            for (int d=0; d<n; d++) X[i][d] = xi[d];

            int[] xInt = roundAndRepair(X[i], f, g, p, rnd);
            fit[i] = FlowUtils.fitness(xInt, f, p);

            if (fit[i] > bestFit) {
                bestFit = fit[i];
                bestInt = xInt;
                System.arraycopy(X[i], 0, best, 0, n);
            }
        }

        // alpha constant per reference (tt is constant there)
        double alpha = C * Math.exp(-1.0);

        for (int t=0; t<iters; t++) {
            double[] I = computeIntensity(best, X, rnd, EPS);

            for (int i=0;i<popSize;i++) {
                double F = rnd.nextBoolean() ? 1.0 : -1.0;

                double[] di = new double[n];
                for (int d=0; d<n; d++) di[d] = best[d] - X[i][d];

                double[] r3 = randVec(rnd, n);
                double[] r4 = randVec(rnd, n);
                double[] r5 = randVec(rnd, n);
                double[] r6 = randVec(rnd, n);
                double[] r7 = randVec(rnd, n);

                double[] xNew = new double[n];

                for (int d=0; d<n; d++) {
                    double osc = Math.abs(Math.cos(2.0*Math.PI*r4[d]) * (1.0 - Math.cos(2.0*Math.PI*r5[d])));
                    double temp1 = best[d] + F * beta * I[i] * best[d] + F * r3[d] * alpha * di[d] * osc;
                    double temp2 = best[d] + F * r7[d] * alpha * di[d];
                    xNew[d] = (r6[d] < 0.5) ? temp1 : temp2;

                    if (xNew[d] < 0.0) xNew[d] = 0.0;
                    if (xNew[d] > ub[d]) xNew[d] = ub[d];
                }

                int[] xIntNew = roundAndRepair(xNew, f, g, p, rnd);
                double fitNew = FlowUtils.fitness(xIntNew, f, p);

                if (fitNew > fit[i]) {
                    X[i] = xNew;
                    fit[i] = fitNew;

                    if (fitNew > bestFit) {
                        bestFit = fitNew;
                        bestInt = xIntNew;
                        System.arraycopy(xNew, 0, best, 0, n);
                    }
                }
            }
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(bestInt, f);
        FlowUtils.writeEdgeFlowsFromPathFlows(g, flowMap);
        return new AllocationResult(flowMap);
    }

    private static double[] computeIntensity(double[] best, double[][] X, Random rnd, double EPS) {
        int size = X.length;
        int n = best.length;
        double[] di = new double[size];
        double[] si = new double[size];

        for (int i=0;i<size;i++) {
            di[i] = sq(normDiff(X[i], best, n) + EPS);
            double[] next = (i == size-1) ? X[0] : X[i+1];
            si[i] = sq(normDiff(X[i], next, n) + EPS);
        }

        double[] I = new double[size];
        for (int i=0;i<size;i++) {
            double r2 = rnd.nextDouble();
            I[i] = r2 * si[i] / (4.0 * Math.PI * di[i]);
        }
        return I;
    }

    private static double normDiff(double[] a, double[] b, int n) {
        double s=0;
        for (int i=0;i<n;i++) {
            double d=a[i]-b[i];
            s += d*d;
        }
        return Math.sqrt(s);
    }

    private static double sq(double x) { return x*x; }

    private static double[] randVec(Random rnd, int n) {
        double[] v = new double[n];
        for (int i=0;i<n;i++) v[i] = rnd.nextDouble();
        return v;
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
