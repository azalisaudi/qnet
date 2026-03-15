package qnet.io;

import qnet.model.Node;
import qnet.model.PathInfo;
import qnet.model.PathKey;
import qnet.model.Request;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class AllocationSnapshotWriter {
    private AllocationSnapshotWriter() {}

    public static void saveAllocation(
            List<Request> requests,
            List<List<PathInfo>> allPaths,
            Map<PathKey, Integer> flowOnPath,
            String outDir,
            String fileName
    ) {
        try {
            Path dir = Paths.get(outDir);
            Files.createDirectories(dir);
            Path file = dir.resolve(fileName);

            try (BufferedWriter bw = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                bw.write("request_id,src,dst,path_id,hops,allocated_flow,node_sequence\n");

                for (List<PathInfo> reqPaths : allPaths) {
                    for (PathInfo p : reqPaths) {
                        Request r = findRequest(requests, p.requestId());

                        PathKey key = new PathKey(p.requestId(), p.pathId());
                        int flow = flowOnPath.getOrDefault(key, 0);

                        String nodeSeq = p.nodes().stream()
                                .map(n -> Integer.toString(((Node) n).getId()))
                                .collect(Collectors.joining("->"));

                        bw.write(
                                p.requestId() + "," +
                                r.src().getId() + "," +
                                r.dst().getId() + "," +
                                p.pathId() + "," +
                                p.length() + "," +
                                flow + "," +
                                csv(nodeSeq) + "\n"
                        );
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to save allocation snapshot: " + fileName, e);
        }
    }

    private static Request findRequest(List<Request> requests, int requestId) {
        for (Request r : requests) {
            if (r.id() == requestId) return r;
        }
        throw new IllegalArgumentException("Request id not found: " + requestId);
    }

    private static String csv(String s) {
        String escaped = s.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }
}
