package qnet.io;

import qnet.model.Node;
import qnet.model.PathInfo;
import qnet.model.Request;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;

public final class RoutingSnapshotWriter {
    private RoutingSnapshotWriter() {}

    public static void saveRequests(List<Request> requests, String outDir, String fileName) {
        try {
            Path dir = Paths.get(outDir);
            Files.createDirectories(dir);
            Path file = dir.resolve(fileName);

            try (BufferedWriter bw = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                bw.write("request_id,src,dst,weight\n");
                for (Request r : requests) {
                    bw.write(
                        r.id() + "," +
                        r.src().getId() + "," +
                        r.dst().getId() + "," +
                        r.weight() + "\n"
                    );
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to save requests: " + fileName, e);
        }
    }

    public static void saveKShortestPaths(List<List<PathInfo>> allPaths,
                                          String outDir,
                                          String fileName) {
        try {
            Path dir = Paths.get(outDir);
            Files.createDirectories(dir);
            Path file = dir.resolve(fileName);

            try (BufferedWriter bw = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                bw.write("request_id,path_id,hops,node_sequence\n");

                for (List<PathInfo> reqPaths : allPaths) {
                    for (PathInfo p : reqPaths) {
                        String nodeSeq = p.nodes().stream()
                                .map(n -> Integer.toString(((Node) n).getId()))
                                .collect(Collectors.joining("->"));

                        bw.write(
                            p.requestId() + "," +
                            p.pathId() + "," +
                            p.length() + "," +
                            csv(nodeSeq) + "\n"
                        );
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to save k-shortest paths: " + fileName, e);
        }
    }

    private static String csv(String s) {
        String escaped = s.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }
}
