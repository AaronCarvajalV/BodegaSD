package main.java;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

// Implementación de Relojes Vectoriales para garantizar orden causal
public class VectorClock implements Serializable {
    // Map<NodeID, Timestamp>
    private Map<Integer, Integer> clock = new HashMap<>();
    private int myId;

    public VectorClock(int myId, int[] allNodeIds) {
        this.myId = myId;
        for (int id : allNodeIds) {
            clock.put(id, 0);
        }
    }

    // Evento Local: Incrementar mi propio contador
    public synchronized void tick() {
        clock.put(myId, clock.get(myId) + 1);
    }

    // Evento de Recepción: Max(Local, Remoto)
    public synchronized void update(VectorClock incomingClock) {
        for (Integer id : incomingClock.clock.keySet()) {
            int localVal = this.clock.getOrDefault(id, 0);
            int remoteVal = incomingClock.clock.get(id);
            this.clock.put(id, Math.max(localVal, remoteVal));
        }
        // Después de actualizar, incrementamos el propio (regla estándar de VC)
        tick();
    }

    // Regla de Desempate para Maekawa
    // Retorna true si este reloj es "menor" (ocurrió antes) que el otro.
    // Si son concurrentes, desempatar por ID menor.
    public boolean isPriorityHigh(VectorClock other, int otherId) {
        boolean isLess = true;
        boolean isGreater = false;

        for (Integer id : clock.keySet()) {
            int myVal = clock.get(id);
            int otherVal = other.clock.getOrDefault(id, 0);
            if (myVal > otherVal)
                isLess = false;
            if (myVal < otherVal)
                isGreater = true;
        }

        if (isLess && isGreater) { // Concurrentes
            return this.myId < otherId; // Desempate por ID
        }
        return isLess; // Causalmente anterior
    }

    // En VectorClock.java
    public void setClockValue(int nodeId, int value) {
        this.clock.put(nodeId, value);
    }

    @Override
    public String toString() {
        return clock.toString();
    }

    // Getters y copia defensiva para enviar en mensajes...
}