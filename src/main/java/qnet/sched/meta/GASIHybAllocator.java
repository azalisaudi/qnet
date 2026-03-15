package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class GASIHybAllocator implements Scheduler {

    @Override public String name() { return "GA-SI"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        // 1) Run GA for a solid starting solution
        GAAllocator ga = new GAAllocator();
        AllocationResult ar = ga.allocate(g, requests, allPaths, p, fMin, minCapacity);

        // 2) Local refinement using a small PSO around GA best
        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int nPaths = f.paths().size();
        if (nPaths == 0) return ar;

        int[] start = new int[nPaths];
        for (int i=0;i<nPaths;i++) {
            PathInfo pi = f.paths().get(i);
            start[i] = ar.flowOnPath().getOrDefault(new PathKey(pi.requestId(), pi.pathId()), 0);
        }

        Random rnd = p.rng();
        int swarm = Math.max(8, p.popSize / 2);
        int iters = Math.max(20, p.hybridLocalIters);

        double[][] pos = new double[swarm][nPaths];
        double[][] vel = new double[swarm][nPaths];

        int[] bestInt = start.clone();
        double bestFit = FlowUtils.fitness(bestInt, f, p);

        // init around start
        for (int i=0;i<swarm;i++) {
            for (int d=0;d<nPaths;d++) {
                pos[i][d] = Math.max(0.0, start[d] + rnd.nextGaussian() * 3.0);
                vel[i][d] = rnd.nextGaussian();
            }
        }

        double[] gbestPos = new double[nPaths];
        for (int d=0;d<nPaths;d++) gbestPos[d] = start[d];

        for (int t=0;t<iters;t++) {
            for (int i=0;i<swarm;i++) {
                for (int d=0;d<nPaths;d++) {
                    double r2 = rnd.nextDouble();
                    vel[i][d] = 0.5 * vel[i][d] + 1.5 * r2 * (gbestPos[d] - pos[i][d]);
                    pos[i][d] = Math.max(0.0, pos[i][d] + vel[i][d]);
                }
                int[] round = new int[nPaths];
                for (int d=0; d<nPaths; d++) {
                    int ub = (int)Math.round(Math.max(0.0, FlowUtils.pathBottleneckCap(f, d)));
                    if (p.useSigmoidQuantization) {
                        round[d] = Quantizer.sigmoidQuantize(pos[i][d], ub, rnd, p.sigmoidAlpha);
                    } else {
                        int v = (int)Math.round(pos[i][d]);
                        if (v < 0) v = 0;
                        if (v > ub) v = ub;
                        round[d] = v;
                    }
                }
                FlowUtils.repairToFeasible(round, f, g);

                double fit = FlowUtils.fitness(round, f, p);
                if (fit > bestFit) {
                    bestFit = fit;
                    bestInt = round.clone();
                    for (int d=0;d<nPaths;d++) gbestPos[d] = pos[i][d];
                }
            }
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(bestInt, f);
        FlowUtils.writeEdgeFlowsFromPathFlows(g, flowMap);
        return new AllocationResult(flowMap);
    }
}
