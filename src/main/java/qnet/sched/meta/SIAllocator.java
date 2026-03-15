package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class SIAllocator implements Scheduler {

    @Override public String name() { return "SI"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int nPaths = f.paths().size();
        if (nPaths == 0) return new AllocationResult(new HashMap<>());

        Random rnd = p.rng();

        int swarm = Math.max(10, p.popSize);
        int iters = Math.max(20, p.psoIterations);

        double[][] pos = new double[swarm][nPaths];
        double[][] vel = new double[swarm][nPaths];
        double[][] pbest = new double[swarm][nPaths];
        double[] pbestFit = new double[swarm];

        int[] gbestInt = null;
        double gbestFit = Double.NEGATIVE_INFINITY;
        double[] gbestPos = new double[nPaths];

        // init: feasible int -> pos
        for (int i=0;i<swarm;i++) {
            int[] xi = FlowUtils.randomFeasible(f, g, rnd);
            for (int d=0;d<nPaths;d++) {
                pos[i][d] = xi[d];
                vel[i][d] = rnd.nextGaussian();
                pbest[i][d] = pos[i][d];
            }
            int[] round = roundAndRepair(pos[i], f, g, p, rnd);
            double fit = FlowUtils.fitness(round, f, p);
            pbestFit[i] = fit;

            if (fit > gbestFit) {
                gbestFit = fit;
                gbestInt = round;
                System.arraycopy(pos[i], 0, gbestPos, 0, nPaths);
            }
        }

        for (int t=0;t<iters;t++) {
            for (int i=0;i<swarm;i++) {
                for (int d=0;d<nPaths;d++) {
                    double r1 = rnd.nextDouble();
                    double r2 = rnd.nextDouble();
                    vel[i][d] = p.psoW * vel[i][d]
                            + p.psoC1 * r1 * (pbest[i][d] - pos[i][d])
                            + p.psoC2 * r2 * (gbestPos[d] - pos[i][d]);
                    pos[i][d] = Math.max(0.0, pos[i][d] + vel[i][d]);
                }

                int[] round = roundAndRepair(pos[i], f, g, p, rnd);
                double fit = FlowUtils.fitness(round, f, p);

                if (fit > pbestFit[i]) {
                    pbestFit[i] = fit;
                    for (int d=0;d<nPaths;d++) pbest[i][d] = pos[i][d];
                }
                if (fit > gbestFit) {
                    gbestFit = fit;
                    gbestInt = round;
                    System.arraycopy(pos[i], 0, gbestPos, 0, nPaths);
                }
            }
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(gbestInt, f);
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
