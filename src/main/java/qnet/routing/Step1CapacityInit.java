package qnet.routing;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class Step1CapacityInit {

    public static int apply(Graph<Node, QEdge> g, Params p) {
        // Clear edge routing state
        for (QEdge e : g.edgeSet()) {
            e.attr.clearRoutingState();
            e.attr.capacity = p.maxCapacity;
        }

        Random rng = p.phyRng();

        List<QEdge> toRemove = new ArrayList<>();

        int minCap = Integer.MAX_VALUE;

        for (QEdge e : new ArrayList<>(g.edgeSet())) {
            double fid = gaussian(rng, p.fidMean, p.fidStd);
            e.attr.fidelity = fid;

            if (fid <= 0.5) {
                toRemove.add(e);
                continue;
            }

            int cap = p.maxCapacity;

            if (fid < p.fidTh) {
                int needPairs = Purification.purificationNum(fid, p.fidTh);
                cap = cap / Math.max(needPairs, 1);
            }

            // Success probability after purification: binomial thinning
            cap = binomial(rng, cap, p.pOut);

            if (cap < p.maxNumPath) {
                toRemove.add(e);
                continue;
            }

            e.attr.capacity = cap;
            if (cap < minCap) minCap = cap;
        }

        // Remove marked edges
        for (QEdge e : toRemove) {
            g.removeEdge(e);
        }

        if (g.edgeSet().isEmpty()) return 0;

        return minCap == Integer.MAX_VALUE ? 0 : minCap;
    }

    private static double gaussian(Random rng, double mean, double std) {
        return mean + std * rng.nextGaussian();
    }

    private static int binomial(Random rng, int n, double p) {
        if (n <= 0) return 0;
        int x = 0;
        for (int i=0;i<n;i++) if (rng.nextDouble() < p) x++;
        return x;
    }
}
