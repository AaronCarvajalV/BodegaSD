package main.java;
import java.rmi.Remote;
import java.rmi.RemoteException;

public interface ICGT extends Remote {
    void iniciarReabastecimientoCritico() throws RemoteException;
    
    // [CAMBIO] Ahora recibe nombre y cantidad inicial
    void registrarNuevoProducto(String nombre, int cantidadInicial) throws RemoteException;
}