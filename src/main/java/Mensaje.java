package main.java;
import java.io.Serializable;


public class Mensaje implements Serializable {
    public enum Tipo {
        STOCK_UPDATE,       // Actualización P2P
        ELECTION,           // Algoritmo Ring
        COORDINATOR,        // Nuevo Líder Anunciado
        MAEKAWA_REQUEST,    // Exclusión Mutua
        MAEKAWA_VOTE,       // 
        MAEKAWA_RELEASE,    // 
        MAEKAWA_INQUIRE     // 
    }

    public Tipo tipo;
    public int senderId;
    public Object contenido; // Puede ser Stock, ID de elección, etc.
    public VectorClock vectorClock; // Obligatorio en cada mensaje

    public Mensaje(Tipo tipo, int senderId, Object contenido, VectorClock clock) {
        this.tipo = tipo;
        this.senderId = senderId;
        this.contenido = contenido;
        this.vectorClock = clock; // Se envía una copia del estado actual
    }
}