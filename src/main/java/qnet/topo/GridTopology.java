package qnet.topo;

import org.jgrapht.Graph;
import org.jgrapht.graph.SimpleGraph;
import qnet.model.Node;
import qnet.model.QEdge;

public class GridTopology implements TopologyFactory {
    private final int w;
    private final boolean diagonal;

    public GridTopology(int w, boolean diagonal) { this.w = w; this.diagonal = diagonal; }

    @Override
    public Graph<Node, QEdge> build() {
        Graph<Node, QEdge> g = new SimpleGraph<>(QEdge.class);
        Node[][] nodes = new Node[w][w];
        int id = 0;
        for (int i=0;i<w;i++) for (int j=0;j<w;j++) {
            nodes[i][j] = new Node(id++, i, j);
            g.addVertex(nodes[i][j]);
        }
        for (int i=0;i<w;i++) for (int j=0;j<w;j++) {
            if (i+1<w) g.addEdge(nodes[i][j], nodes[i+1][j], new QEdge());
            if (j+1<w) g.addEdge(nodes[i][j], nodes[i][j+1], new QEdge());
            if (diagonal) {
                if (i+1<w && j+1<w) g.addEdge(nodes[i][j], nodes[i+1][j+1], new QEdge());
                if (i+1<w && j-1>=0) g.addEdge(nodes[i][j], nodes[i+1][j-1], new QEdge());
            }
        }
        return g;
    }
}
