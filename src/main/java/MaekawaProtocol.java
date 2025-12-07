package main.java;
import java.util.PriorityQueue;
import java.util.HashSet;
import java.util.Set;


public class MaekawaProtocol {
    private int myId;
    private boolean hasVoted = false;
    private int votedFor = -1; // ID del nodo al que le di mi voto
    private VectorClock votedForClock = null;

    // Cola de prioridad basada en Relojes Vectoriales
    private PriorityQueue<Mensaje> requestQueue; 
    private Set<Integer> receivedVotes = new HashSet<>();
    private final int QUORUM_SIZE; // Definido por diseño (ej. raiz de N)

    public MaekawaProtocol(int myId, int quorumSize) {
        this.myId = myId;
        this.QUORUM_SIZE = quorumSize;
        // Comparador personalizado para la cola usando la lógica de relojes 
        this.requestQueue = new PriorityQueue<>((m1, m2) -> {
             if (m1.vectorClock.isPriorityHigh(m2.vectorClock, m2.senderId)) return -1;
             return 1;
        });
    }

    // Manejo de mensaje REQUEST 
    public synchronized Mensaje handleRequest(Mensaje msg, VectorClock localClock) {
        if (!hasVoted) {
            // No he votado, otorgo voto
            hasVoted = true;
            votedFor = msg.senderId;
            votedForClock = msg.vectorClock;
            return new Mensaje(Mensaje.Tipo.MAEKAWA_VOTE, myId, null, localClock);
        } else {
            // Ya voté, verificar prioridad
            if (msg.vectorClock.isPriorityHigh(votedForClock, votedFor)) {
                // El nuevo solicitante tiene mayor prioridad -> INQUIRE
                // (Nota: En implementación real, se envía INQUIRE al dueño actual del voto)
                requestQueue.add(msg);
                return new Mensaje(Mensaje.Tipo.MAEKAWA_INQUIRE, myId, votedFor, localClock); 
            } else {
                // El nuevo tiene menor prioridad -> Encolar
                requestQueue.add(msg);
                return null; // No responder por ahora
            }
        }
    }

    // Manejo de mensaje RELEASE 
    public synchronized Mensaje handleRelease(Mensaje msg, VectorClock localClock) {
        hasVoted = false;
        votedFor = -1;
        
        if (!requestQueue.isEmpty()) {
            // Otorgar permiso al siguiente en la cola
            Mensaje nextRequest = requestQueue.poll();
            hasVoted = true;
            votedFor = nextRequest.senderId;
            votedForClock = nextRequest.vectorClock;
            return new Mensaje(Mensaje.Tipo.MAEKAWA_VOTE, myId, null, localClock);
            // Este mensaje debe enviarse al senderId de nextRequest
        }
        return null;
    }
}