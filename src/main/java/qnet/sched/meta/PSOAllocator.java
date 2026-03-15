package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class PSOAllocator implements Scheduler {

    private static class Particle {
        double[] x;
        double[] v;
        double[] pbest;
        double pbestFit;
    }

    @Override public String name() { return "PSO"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int n = f.paths().size();
        if (n == 0) return new AllocationResult(new HashMap<>());

        Random rnd = p.rng();

        double[] lb = new double[n];
        double[] ub = new double[n];
        for (int i=0;i<n;i++) {
            ub[i] = Math.max(0, FlowUtils.pathBottleneckCap(f, i));
        }

        double[] vMax = new double[n];
        double[] vMin = new double[n];
        for (int i=0;i<n;i++) {
            vMax[i] = 0.5 * (ub[i] - lb[i]);
            vMin[i] = -vMax[i];
        }

        int popSize = Math.max(10, p.psoParticles);
        int iters   = Math.max(20, p.psoIterations);

        Particle[] pop = new Particle[popSize];

        double[] gBest = new double[n];
        int[] gBestInt = null;
        double gBestFit = Double.NEGATIVE_INFINITY;

        for (int i=0;i<popSize;i++) {
            Particle pt = new Particle();
            pt.x = new double[n];
            pt.v = new double[n];
            pt.pbest = new double[n];

            int[] x0 = FlowUtils.randomFeasible(f, g, rnd);
            for (int d=0; d<n; d++) {
                pt.x[d] = x0[d];
                pt.v[d] = vMin[d] + rnd.nextDouble() * (vMax[d] - vMin[d]);
                pt.pbest[d] = pt.x[d];
            }

            int[] xInt = roundAndRepair(pt.x, f, g, p, rnd);
            double fit = FlowUtils.fitness(xInt, f, p);
            pt.pbestFit = fit;

            if (fit > gBestFit) {
                gBestFit = fit;
                gBestInt = xInt;
                System.arraycopy(pt.x, 0, gBest, 0, n);
            }

            pop[i] = pt;
        }

        double c1 = p.psoC1;
        double c2 = p.psoC2;
        double w  = p.psoW;

        for (int t=0; t<iters; t++) {
            for (int i=0;i<popSize;i++) {
                Particle pt = pop[i];
                for (int d=0; d<n; d++) {
                    double r1 = rnd.nextDouble();
                    double r2 = rnd.nextDouble();
                    double cognitive = c1 * r1 * (pt.pbest[d] - pt.x[d]);
                    double social    = c2 * r2 * (gBest[d] - pt.x[d]);

                    pt.v[d] = w * pt.v[d] + cognitive + social;
                    if (pt.v[d] > vMax[d]) pt.v[d] = vMax[d];
                    if (pt.v[d] < vMin[d]) pt.v[d] = vMin[d];

                    pt.x[d] = pt.x[d] + pt.v[d];

                    // amend_solution behavior: reset to random if outside bounds
                    if (pt.x[d] < lb[d] || pt.x[d] > ub[d]) {
                        pt.x[d] = lb[d] + rnd.nextDouble() * (ub[d] - lb[d]);
                    }
                }

                int[] xInt = roundAndRepair(pt.x, f, g, p, rnd);
                double fit = FlowUtils.fitness(xInt, f, p);

                if (fit > pt.pbestFit) {
                    pt.pbestFit = fit;
                    System.arraycopy(pt.x, 0, pt.pbest, 0, n);
                }
                if (fit > gBestFit) {
                    gBestFit = fit;
                    gBestInt = xInt;
                    System.arraycopy(pt.x, 0, gBest, 0, n);
                }
            }
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(gBestInt, f);
        FlowUtils.writeEdgeFlowsFromPathFlows(g, flowMap);
        return new AllocationResult(flowMap);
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
