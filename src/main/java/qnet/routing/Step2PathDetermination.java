package qnet.routing;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;

import java.util.*;

public class Step2PathDetermination {

    /**
     * For each request, compute up to k shortest paths and register each path use on every edge.
     * Returns allPathPool: list per request of PathInfo objects.
     */
    public static List<List<PathInfo>> apply(Graph<Node, QEdge> g, List<Request> requests, Params p) {

        // Clear uses/flows before building uses
        for (QEdge e : g.edgeSet()) e.attr.clearRoutingState();

        List<List<PathInfo>> all = new ArrayList<>();

        int reqCounter = 0;
        for (Request r : requests) {
            reqCounter++;
            Node s = r.src();
            Node t = r.dst();

            List<PathInfo> pool = new ArrayList<>();

            if (!g.containsVertex(s) || !g.containsVertex(t)) {
                all.add(pool);
                continue;
            }

            // hasPath check: if kShortest returns empty, treat as no path
            List<List<Node>> kPaths = KShortest.kShortestPaths(g, s, t, p.kMax);
            int pathId = 0;
            for (List<Node> nodes : kPaths) {
                if (nodes.size() < 2) continue;
                pathId++;
                PathInfo pi = new PathInfo(reqCounter, pathId, nodes);
                pool.add(pi);

                // register uses on each edge along the path
                for (int i=0;i<nodes.size()-1;i++) {
                    Node u = nodes.get(i);
                    Node v = nodes.get(i+1);
                    QEdge e = g.getEdge(u, v);
                    if (e == null) e = g.getEdge(v, u);
                    if (e == null) continue;

                    e.attr.uses.add(new PathUse(reqCounter, pathId, pi.length(), i));
                }
            }
            all.add(pool);
        }
        return all;
    }
}
