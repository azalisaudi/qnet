package qnet.topo;

import org.jgrapht.Graph;
import org.jgrapht.graph.SimpleGraph;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.Random;

public class WaxmanTopology implements TopologyFactory {
    private final int n;
    private final double alpha;
    private final double beta;
    private final long seed;

    public WaxmanTopology(int n, double alpha, double beta, long seed) {
        this.n = n; this.alpha = alpha; this.beta = beta; this.seed = seed;
    }

    @Override
    public Graph<Node, QEdge> build() {
        Graph<Node, QEdge> g = new SimpleGraph<>(QEdge.class);
        Random rnd = new Random(seed);
        Node[] nodes = new Node[n];
        for (int i=0;i<n;i++) {
            nodes[i] = new Node(i, rnd.nextDouble(), rnd.nextDouble());
            g.addVertex(nodes[i]);
        }

        double L = 0.0;
        for (int i=0;i<n;i++) for (int j=i+1;j<n;j++) {
            double d = dist(nodes[i], nodes[j]);
            if (d > L) L = d;
        }
        if (L == 0) L = 1.0;

        for (int i=0;i<n;i++) for (int j=i+1;j<n;j++) {
            double d = dist(nodes[i], nodes[j]);
            double p = alpha * Math.exp(-d / (beta * L));
            if (rnd.nextDouble() < p) g.addEdge(nodes[i], nodes[j], new QEdge());
        }
        return g;
    }

    private static double dist(Node a, Node b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        return Math.sqrt(dx*dx + dy*dy);
    }
}
