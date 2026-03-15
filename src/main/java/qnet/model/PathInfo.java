package qnet.model;

import java.util.List;

public record PathInfo(int requestId, int pathId, List<Node> nodes) {
    public int length() { return nodes.size() - 1; }
}
