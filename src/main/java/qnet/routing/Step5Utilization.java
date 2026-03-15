package qnet.routing;

import org.jgrapht.Graph;
import qnet.model.*;

import java.util.*;

public class Step5Utilization {

    public record Utilization(double avgUtil, double varUtil) { }

    public static Utilization compute(Graph<Node, QEdge> g,
                                      List<List<PathInfo>> allPaths,
                                      Map<PathKey, Integer> flowOnPath) {

        double sumUtil = 0.0;
        int usedEdges = 0;

        List<Double> utilList = new ArrayList<>();

        for (QEdge e : g.edgeSet()) {
            if (e.attr.uses.isEmpty()) {
                e.attr.trafficPct = 0.0;
                continue;
            }
            int realCap = 0;
            for (PathUse u : e.attr.uses) {
                int f = flowOnPath.getOrDefault(new PathKey(u.requestId(), u.pathId()), 0);
                realCap += f;
            }
            if (e.attr.capacity > 0) {
                double util = realCap / (double)e.attr.capacity;
                e.attr.trafficPct = util * 100.0;
                usedEdges++;
                sumUtil += util;
                utilList.add(e.attr.trafficPct);
            } else {
                e.attr.trafficPct = 0.0;
            }
        }

        double avg = usedEdges == 0 ? 0.0 : (sumUtil / usedEdges);

        double var = 0.0;
        if (utilList.size() > 1) {
            double mean = utilList.stream().mapToDouble(d->d).average().orElse(0.0);
            double s = 0.0;
            for (double v : utilList) s += (v-mean)*(v-mean);
            var = (s / (utilList.size()-1)) / 10000.0; // match Python scaling
        }
        return new Utilization(avg, var);
    }
}
