package main.java;
import java.io.Serializable;

public class RingElection implements Serializable {
    // Estado simple para saber si ya estoy participando en una elección
    private boolean participating = false;

    public RingElection() {
        this.participating = false;
    }

    public boolean isParticipating() {
        return participating;
    }

    public void setParticipating(boolean participating) {
        this.participating = participating;
    }
}