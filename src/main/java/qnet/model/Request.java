package qnet.model;

public record Request(int id, Node src, Node dst, int weight) { }
