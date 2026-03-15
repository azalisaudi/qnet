package qnet.model;

public record Metrics(
        double weightedThroughput,
        double weightedMinThroughput,
        double avgNormPathLength,
        double avgFlowVariance,
        double jainPaths,
        double jainRequests,
        double avgCapacityUtil,
        double varCapacityUtil
) { }
