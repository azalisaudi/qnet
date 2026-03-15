package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class GAAllocator implements Scheduler {

    @Override public String name() { return "GA"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int nPaths = f.paths().size();
        if (nPaths == 0) return new AllocationResult(new HashMap<>());

        Random rnd = p.rng();

        int popSize = Math.max(10, p.popSize);
        int gens = Math.max(10, p.generations);

        int[][] pop = new int[popSize][];
        double[] fit = new double[popSize];

        // init
        for (int i=0;i<popSize;i++) {
            pop[i] = FlowUtils.randomFeasible(f, g, rnd);
            fit[i] = FlowUtils.fitness(pop[i], f, p);
        }

        int[] best = pop[argMax(fit)].clone();
        double bestFit = FlowUtils.fitness(best, f, p);

        for (int gen=0; gen<gens; gen++) {
            int[][] next = new int[popSize][];

            // elitism: keep best
            next[0] = best.clone();

            for (int i=1;i<popSize;i++) {
                int[] p1 = pop[tournament(fit, rnd, 3)];
                int[] p2 = pop[tournament(fit, rnd, 3)];

                int[] child;
                if (rnd.nextDouble() < p.crossoverRate) child = crossoverUniform(p1, p2, rnd);
                else child = p1.clone();

                mutate(child, f, g, rnd, p.mutationRate);
                FlowUtils.repairToFeasible(child, f, g);

                next[i] = child;
            }

            pop = next;
            for (int i=0;i<popSize;i++) fit[i] = FlowUtils.fitness(pop[i], f, p);

            int bi = argMax(fit);
            double bf = fit[bi];
            if (bf > bestFit) {
                bestFit = bf;
                best = pop[bi].clone();
            }
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(best, f);
        FlowUtils.writeEdgeFlowsFromPathFlows(g, flowMap);
        return new AllocationResult(flowMap);
    }

    private static int tournament(double[] fit, Random rnd, int k) {
        int best = rnd.nextInt(fit.length);
        for (int i=1;i<k;i++) {
            int j = rnd.nextInt(fit.length);
            if (fit[j] > fit[best]) best = j;
        }
        return best;
    }

    private static int argMax(double[] a) {
        int bi = 0;
        for (int i=1;i<a.length;i++) if (a[i] > a[bi]) bi = i;
        return bi;
    }

    private static int[] crossoverUniform(int[] a, int[] b, Random rnd) {
        int[] c = new int[a.length];
        for (int i=0;i<a.length;i++) c[i] = rnd.nextBoolean() ? a[i] : b[i];
        return c;
    }

    private static void mutate(int[] x, FlowUtils.Flattened f, Graph<Node, QEdge> g, Random rnd, double rate) {
        for (int i=0;i<x.length;i++) {
            if (rnd.nextDouble() < rate) {
                // random reset with small bias; cap will be handled by repair
                int delta = rnd.nextInt(11) - 5; // [-5,5]
                int v = x[i] + delta;
                if (v < 0) v = 0;
                x[i] = v;
            }
        }
    }
}
