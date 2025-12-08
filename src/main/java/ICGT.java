package main.java;

import java.rmi.Remote;
import java.rmi.RemoteException;

public interface ICGT extends Remote {
    // Definimos el método exacto que usa la Oficina Central
    void registrarProducto(String nombre, int cantidad) throws RemoteException;
    
    // Y el método de reabastecimiento
    void iniciarReabastecimientoCritico() throws RemoteException;
}