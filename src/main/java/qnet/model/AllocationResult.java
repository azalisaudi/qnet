package qnet.model;

import java.util.Map;

public record AllocationResult(
        Map<PathKey, Integer> flowOnPath
) { }
