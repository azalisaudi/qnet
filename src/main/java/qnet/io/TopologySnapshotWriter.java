package qnet.io;

import qnet.config.Params;
import qnet.model.Node;
import qnet.model.QEdge;

import org.jgrapht.Graph;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * Saves topology snapshots as CSV, DOT, and PNG.
 * PNG layout follows the topology generators in qnet.topo.
 */
public final class TopologySnapshotWriter {

    private TopologySnapshotWriter() {}

    public static void save(Graph<Node, QEdge> g, Params p, String outDir, String baseName) {
        try {
            Path dir = Paths.get(outDir);
            Files.createDirectories(dir);

            Path csvFile = dir.resolve(baseName + ".csv");
            Path dotFile = dir.resolve(baseName + ".dot");
            Path pngFile = dir.resolve(baseName + ".png");

            Map<Node, Pt> pos = computePositions(g, p);

            writeCsv(g, csvFile, p.topology.name());
			writeDot(g, p, dotFile, pos, p.topology.name());            
            writePng(dotFile, pngFile);

        } catch (IOException e) {
            throw new RuntimeException("Failed to save topology snapshot: " + baseName, e);
        }
    }

    private static void writeCsv(Graph<Node, QEdge> g, Path file, String topo) throws IOException {
        try (BufferedWriter bw = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            bw.write("topology,src,dst,capacity,fidelity,weight\n");
            for (QEdge e : g.edgeSet()) {
                Node s = g.getEdgeSource(e);
                Node t = g.getEdgeTarget(e);
                bw.write(
                    topo + "," +
                    s.getId() + "," +
                    t.getId() + "," +
                    e.getCapacity() + "," +
                    e.getFidelity() + "," +
                    e.getWeight() + "\n"
                );
            }
        }
    }

	private static void writeDot(Graph<Node, QEdge> g, Params p, Path file, Map<Node, Pt> pos, String topo) throws IOException {
        try (BufferedWriter bw = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            bw.write("graph G {\n");
            bw.write("  graph [layout=neato, overlap=false, splines=true, outputorder=edgesfirst];\n");
            bw.write("  node [shape=circle, width=0.35, height=0.35, fixedsize=true, fontsize=10];\n");
            bw.write("  edge [fontsize=9];\n");
            bw.write("  labelloc=\"t\";\n");
            bw.write("  label=\"Topology: " + topo + "\";\n");

            for (Node n : g.vertexSet()) {
                Pt po = pos.get(n);
                String nodeLabel = String.valueOf(n.getId());
                bw.write("  " + n.getId() +
                        " [label=\"" + nodeLabel + "\", pos=\"" +
                        fmt(po.x) + "," + fmt(po.y) + "!\"];\n");
            }

            for (QEdge e : g.edgeSet()) {
                Node s = g.getEdgeSource(e);
                Node t = g.getEdgeTarget(e);

				double ratio = e.getCapacity() / (double) p.maxCapacity;

				String color = capacityColor(ratio);

				double width = 1.0 + 3.0 * ratio;

				bw.write("  " + s.getId() + " -- " + t.getId() +
						" [color=\"" + color + "\", penwidth=" + width + "];\n");
            }

            bw.write("}\n");
        }
    }

    private static void writePng(Path dotFile, Path pngFile) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(
                "neato",
                "-n",
                "-Tpng",
                dotFile.toAbsolutePath().toString(),
                "-o",
                pngFile.toAbsolutePath().toString()
        );
        pb.redirectErrorStream(true);

        try {
            Process p = pb.start();
            String output;
            try (InputStream is = p.getInputStream()) {
                output = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
            int exit = p.waitFor();
            if (exit != 0) {
                throw new IOException("Graphviz neato failed: " + output);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while generating PNG for " + dotFile.getFileName(), e);
        } catch (IOException e) {
            throw new IOException(
                    "Could not generate PNG. Make sure Graphviz is installed and 'neato' is on PATH.",
                    e
            );
        }
    }

	private static String capacityColor(double capRatio) {
		if (capRatio < 0.3) return "#2ecc71";   // green
		if (capRatio < 0.7) return "#f1c40f";   // yellow
		return "#e74c3c";                       // red
	}

    // ---------- layout generation ----------

    private static Map<Node, Pt> computePositions(Graph<Node, QEdge> g, Params p) {
        return switch (p.topology) {
            case GRID -> gridPositions(g, p.gridWidth);
            case ER -> randomPositions(g, p.erN, p.seed, 100.0);
            case RGG -> randomPositions(g, p.rggN, p.seed, 100.0);
            case WAXMAN -> randomPositions(g, p.waxmanN, p.seed, 100.0);
            case BA -> radialBaPositions(g);
        };
    }

    /**
     * GridTopology builds nodes in row-major order with ids 0..w*w-1,
     * nodes[i][j] = id++, then links right/down (and diagonals optionally).
     */
    private static Map<Node, Pt> gridPositions(Graph<Node, QEdge> g, int w) {
        Map<Node, Pt> pos = new HashMap<>();
        double gap = 100.0;

        for (Node n : g.vertexSet()) {
            int id = n.getId();
            int row = id / w;
            int col = id % w;

            double x = col * gap;
            double y = (w - 1 - row) * gap; // invert so top row stays on top
            pos.put(n, new Pt(x, y));
        }
        return pos;
    }

    /**
     * For ER / RGG / Waxman, match the generator style:
     * create one deterministic random coordinate per node using the same seed.
     * The topology builders add nodes in id order 0..n-1.
     */
    private static Map<Node, Pt> randomPositions(Graph<Node, QEdge> g, int n, long seed, double scale) {
        Map<Integer, Pt> byId = new HashMap<>();
        Random rnd = new Random(seed);

        for (int id = 0; id < n; id++) {
            double x = rnd.nextDouble() * scale;
            double y = rnd.nextDouble() * scale;
            byId.put(id, new Pt(x, y));
        }

        Map<Node, Pt> pos = new HashMap<>();
        for (Node node : g.vertexSet()) {
            Pt p = byId.get(node.getId());
            if (p == null) {
                p = new Pt(0.0, 0.0);
            }
            pos.put(node, p);
        }
        return pos;
    }

    /**
     * BA has no geometric generator in topo/, so use a deterministic radial layout.
     */
    private static Map<Node, Pt> radialBaPositions(Graph<Node, QEdge> g) {
        List<Node> nodes = new ArrayList<>(g.vertexSet());
        nodes.sort(Comparator.comparingInt(Node::getId));

        int n = nodes.size();
        double radius = 220.0;
        double cx = 250.0;
        double cy = 250.0;

        Map<Node, Pt> pos = new HashMap<>();
        for (int i = 0; i < n; i++) {
            double theta = 2.0 * Math.PI * i / Math.max(n, 1);
            double x = cx + radius * Math.cos(theta);
            double y = cy + radius * Math.sin(theta);
            pos.put(nodes.get(i), new Pt(x, y));
        }
        return pos;
    }

    private static String fmt(double v) {
        return String.format(Locale.US, "%.3f", v);
    }

    private record Pt(double x, double y) {}
}
