package qnet.routing;

import org.jgrapht.Graph;
import org.jgrapht.alg.shortestpath.YenKShortestPath;
import org.jgrapht.graph.AsUnweightedGraph;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.ArrayList;
import java.util.List;

/**
 * K shortest simple paths (unweighted) using JGraphT YenKShortestPath.
 */
public class KShortest {

    public static List<List<Node>> kShortestPaths(Graph<Node, QEdge> g, Node s, Node t, int k) {
        // Treat as unweighted (like Python)
        YenKShortestPath<Node, QEdge> yen = new YenKShortestPath<>(new AsUnweightedGraph<>(g));
        var paths = yen.getPaths(s, t, k);
        List<List<Node>> out = new ArrayList<>();
        if (paths == null) return out;
        for (var gp : paths) out.add(gp.getVertexList());
        return out;
    }
}
