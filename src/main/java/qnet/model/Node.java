package qnet.model;

/** Node with optional coordinates (used by Waxman/RGG distance). */
public record Node(int id, double x, double y) {

    public int getId() {
        return id;
    }

    @Override
    public String toString() {
        return Integer.toString(id);
    }
}
