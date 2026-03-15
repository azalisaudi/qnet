package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;

import java.util.*;

/**
 * Memetic GA skeleton with elitism + tournament selection + uniform crossover + gaussian mutation.
 * Subclasses provide elite refinement local-search (PSO/SCSO/HBA).
 *
 * Chromosome: int[] path-flow vector over flattened paths.
 */
public abstract class MemeticGABase {

    protected static class Ind {
        int[] x;
        double fit;
        Ind(int[] x, double fit) { this.x = x; this.fit = fit; }
    }

    protected interface LocalSearch {
        int[] refine(int[] start, FlowUtils.Flattened f, Graph<Node, QEdge> g, Params p, Random rnd,
                     int iters, int swarmSize, double sigma);
    }

    protected abstract LocalSearch localSearch();

    public AllocationResult solve(Graph<Node, QEdge> g, List<Request> requests,
                                  List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        FlowUtils.Flattened f = FlowUtils.build(g, requests, allPaths, p);
        int n = f.paths().size();
        if (n == 0) return new AllocationResult(new HashMap<>());

        Random rnd = p.rng();

        int popSize = Math.max(10, p.popSize);
        int gens    = Math.max(10, p.generations);
        int eliteK  = Math.max(1, p.gaElite);

        int refineCount = Math.max(0, Math.min(eliteK, p.gaMemeticEliteRefineCount));
        int localIters  = Math.max(1, p.gaMemeticLocalIters);
        int swarmSize   = Math.max(4, p.gaMemeticSwarmSize);
        double sigma    = p.gaMemeticSigmaInit;

        // init
        List<Ind> pop = new ArrayList<>(popSize);
        for (int i=0;i<popSize;i++) {
            int[] xi = FlowUtils.randomFeasible(f, g, rnd);
            double fit = FlowUtils.fitness(xi, f, p);
            pop.add(new Ind(xi, fit));
        }

        Ind globalBest = bestOf(pop);

        LocalSearch ls = localSearch();

        for (int gen=0; gen<gens; gen++) {
            pop.sort((a,b) -> Double.compare(b.fit, a.fit));

            if (p.gaMemeticRefineElites && refineCount > 0) {
                for (int i=0;i<refineCount;i++) {
                    Ind e = pop.get(i);
                    int[] refined = ls.refine(e.x, f, g, p, rnd, localIters, swarmSize, sigma);
                    double fref = FlowUtils.fitness(refined, f, p);
                    if (fref > e.fit) {
                        e.x = refined;
                        e.fit = fref;
                    }
                }
                pop.sort((a,b) -> Double.compare(b.fit, a.fit));
            }

            if (pop.get(0).fit > globalBest.fit) globalBest = new Ind(pop.get(0).x.clone(), pop.get(0).fit);

            List<Ind> next = new ArrayList<>(popSize);

            // elitism
            for (int i=0;i<eliteK;i++) {
                Ind e = pop.get(i);
                next.add(new Ind(e.x.clone(), e.fit));
            }

            while (next.size() < popSize) {
                Ind p1 = tournament(pop, rnd, 3);
                Ind p2 = tournament(pop, rnd, 3);
                int[] c = crossoverUniform(p1.x, p2.x, rnd);
                mutate(c, rnd, p.mutationRate, p.mutationSigma);
                FlowUtils.repairToFeasible(c, f, g);
                double fit = FlowUtils.fitness(c, f, p);
                next.add(new Ind(c, fit));
            }

            pop = next;
        }

        pop.sort((a,b)->Double.compare(b.fit, a.fit));
        Ind best = pop.get(0);

        // optional final refinement
        if (p.gaMemeticRefineElitesLast) {
            int[] refined = ls.refine(best.x, f, g, p, rnd, Math.max(1, localIters*2), swarmSize, sigma);
            double fref = FlowUtils.fitness(refined, f, p);
            if (fref > best.fit) best = new Ind(refined, fref);
        }

        Map<PathKey, Integer> flowMap = FlowUtils.toFlowMap(best.x, f);
        FlowUtils.writeEdgeFlowsFromPathFlows(g, flowMap);
        return new AllocationResult(flowMap);
    }

    private static Ind bestOf(List<Ind> pop) {
        Ind best = pop.get(0);
        for (Ind ind : pop) if (ind.fit > best.fit) best = ind;
        return new Ind(best.x.clone(), best.fit);
    }

    private static Ind tournament(List<Ind> pop, Random rnd, int k) {
        Ind best = null;
        for (int i=0;i<k;i++) {
            Ind cand = pop.get(rnd.nextInt(pop.size()));
            if (best == null || cand.fit > best.fit) best = cand;
        }
        return best;
    }

    private static int[] crossoverUniform(int[] a, int[] b, Random rnd) {
        int[] c = new int[a.length];
        for (int i=0;i<a.length;i++) c[i] = (rnd.nextBoolean() ? a[i] : b[i]);
        return c;
    }

    private static void mutate(int[] x, Random rnd, double rate, double sigma) {
        if (rate <= 0) return;
        for (int i=0;i<x.length;i++) {
            if (rnd.nextDouble() < rate) {
                int delta = (int)Math.round(rnd.nextGaussian() * sigma);
                x[i] = Math.max(0, x[i] + delta);
            }
        }
    }
}
