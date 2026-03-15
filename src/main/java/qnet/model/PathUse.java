package qnet.model;

/**
 * Mirrors Python encoding: [requestId, pathId, pathLength, orderInPath]
 * requestId and pathId are 1-based to match the original paper code.
 */
public record PathUse(int requestId, int pathId, int pathLength, int orderInPath) { }
