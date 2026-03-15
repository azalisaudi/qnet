package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class GAPSOAllocator implements Scheduler {

    @Override public String name() { return "GA-PSO"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        MemeticGABase solver = new MemeticGABase() {
            @Override protected LocalSearch localSearch() {
                return (start, f, gg, pp, rnd, iters, swarmSize, sigma) ->
                        LocalRefiners.psoRefine(start, f, gg, pp, rnd, iters, swarmSize, sigma);
            }
        };
        return solver.solve(g, requests, allPaths, p, fMin, minCapacity);
    }
}
