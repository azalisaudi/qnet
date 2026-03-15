package qnet.io;

import qnet.model.Metrics;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class ResultsCsv {

    private final Path path;
    private boolean headerWritten = false;

    public ResultsCsv(String file) {
        this.path = Paths.get(file);
        this.headerWritten = Files.exists(path) && path.toFile().length() > 0;
    }

    public synchronized void writeHeaderIfNeeded() throws IOException {
        if (headerWritten) return;
        Files.createDirectories(path.toAbsolutePath().getParent() == null ? Paths.get(".") : path.toAbsolutePath().getParent());
        try (BufferedWriter bw = Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            bw.write(String.join(",", header()));
            bw.newLine();
        }
        headerWritten = true;
    }

    private List<String> header() {
        return List.of(
                "topology","run","seed","algorithm",
                "vertices","edges","requests","fMin","minCapacity",
                "elapsed_ms",
                "fitness",
                "avg_capacity_util","var_capacity_util",
                "weighted_throughput","weighted_min_throughput",
                "avg_norm_path_length","avg_flow_variance",
                "jain_paths","jain_requests"
        );
    }

        private static String esc(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v);
        if (s.contains(",") || s.contains("\"") || s.contains("")) {
            s = s.replace("\"", "\"\"");
            return "\"" + s + "\"";
        }
        return s;
    }

    public synchronized void appendRow(String topology, int run, long seed, String algorithm,
                                       int vertices, int edges, int requests, int fMin, int minCapacity,
                                       long elapsedMs, double fitness, Metrics m) throws IOException {
        writeHeaderIfNeeded();
        List<String> row = new ArrayList<>();
        row.add(esc(topology));
        row.add(String.valueOf(run));
        row.add(String.valueOf(seed));
        row.add(esc(algorithm));
        row.add(String.valueOf(vertices));
        row.add(String.valueOf(edges));
        row.add(String.valueOf(requests));
        row.add(String.valueOf(fMin));
        row.add(String.valueOf(minCapacity));
        row.add(String.valueOf(elapsedMs));
        row.add(String.valueOf(fitness));

        row.add(String.valueOf(m.avgCapacityUtil()));
        row.add(String.valueOf(m.varCapacityUtil()));
        row.add(String.valueOf(m.weightedThroughput()));
        row.add(String.valueOf(m.weightedMinThroughput()));
        row.add(String.valueOf(m.avgNormPathLength()));
        row.add(String.valueOf(m.avgFlowVariance()));
        row.add(String.valueOf(m.jainPaths()));
        row.add(String.valueOf(m.jainRequests()));

        try (BufferedWriter bw = Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            bw.write(String.join(",", row));
            bw.newLine();
        }
    }
}
