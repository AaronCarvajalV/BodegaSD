package main.java;

import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

public class BodegaNode implements ICGT {
    private static final Logger logger = Logger.getLogger(BodegaNode.class.getName());

    private int id;
    private int port;
    private boolean isLeader = false;

    // Componentes del Sistema Distribuido
    private VectorClock vectorClock;
    private MaekawaProtocol maekawa;
    private RingElection ringElection;
    private NodeInfo successor;

    // Estado del Inventario
    private Map<String, Integer> stockLocal = new HashMap<>();
    // Memoria de la red (Réplica)
    private Map<Integer, Map<String, Integer>> stockRed = new HashMap<>();

    private DatabaseManager dbManager;

    // Variables Maekawa
    private final Object maekawaLock = new Object();
    private int votesReceivedCount = 0;
    private final int QUORUM_SIZE;
    private int[] votingSet;

    public BodegaNode(int id, int[] allNodes, int port, NodeInfo successor, DatabaseManager dbManager) {
        this.id = id;
        this.port = port;
        this.successor = successor;
        this.dbManager = dbManager;

        this.vectorClock = new VectorClock(id, allNodes);
        this.ringElection = new RingElection();

        this.QUORUM_SIZE = (int) Math.ceil(Math.sqrt(allNodes.length));
        this.maekawa = new MaekawaProtocol(id, QUORUM_SIZE);
        this.votingSet = allNodes;

        // 1. Cargar inventario propio
        this.stockLocal = dbManager.loadInventory(id);

        // 2. Cargar inventario de la red (Histórico en BD)
        for (int nodeId : allNodes) {
            if (nodeId != this.id) {
                Map<String, Integer> inventarioVecino = dbManager.loadInventory(nodeId);
                if (!inventarioVecino.isEmpty()) {
                    stockRed.put(nodeId, inventarioVecino);
                    System.out.println("📥 [INICIO] Inventario cargado de Bodega " + nodeId + " desde BD.");
                }
            }
        }

        new Thread(this::startP2PServer).start();
        logger.info("Bodega " + id + " lista en puerto " + port);
    }

    // --- RMI ---
    // En BodegaNode.java, busca este método y reemplázalo:

    @Override
    public void registrarNuevoProducto(String nombre, int cantidadInicial) throws RemoteException {
        if (!isLeader)
            throw new RemoteException("No soy el CGT");

        System.out.println("CGT: Recibida orden de crear producto global: " + nombre);

        // [SOLUCIÓN] ¡Llamamos al método local que ya sabe hacer Broadcast y guardar en
        // BD!
        this.addProduct(nombre, cantidadInicial);

        System.out.println("CGT: Producto " + nombre + " creado y notificado a la red.");
    }

    @Override
    public void iniciarReabastecimientoCritico() throws RemoteException {
        if (!isLeader)
            throw new RemoteException("No soy el CGT");
        System.out.println("CGT: Iniciando Maekawa...");

        synchronized (maekawaLock) {
            votesReceivedCount = 0;
        }

        vectorClock.tick();
        dbManager.saveNodeState(id, isLeader, vectorClock);
        broadcastMessage(new Mensaje(Mensaje.Tipo.MAEKAWA_REQUEST, id, "Solicitud Acceso", vectorClock));

        synchronized (maekawaLock) {
            try {
                maekawaLock.wait(5000);
            } catch (InterruptedException e) {
            }
        }

        consolidarInventarioGlobal();

        vectorClock.tick();
        dbManager.saveNodeState(id, isLeader, vectorClock);
        broadcastMessage(new Mensaje(Mensaje.Tipo.MAEKAWA_RELEASE, id, "Libero Acceso", vectorClock));
    }

    private void consolidarInventarioGlobal() {
        System.out.println(">>> [CRITICAL] CONSOLIDANDO INVENTARIO <<<");
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
        }
        System.out.println(">>> [CRITICAL] FIN CONSOLIDACIÓN <<<");
    }

    // --- Elección ---
    public void startElection() {
        System.out.println("Iniciando elección...");
        vectorClock.tick();
        dbManager.saveNodeState(id, isLeader, vectorClock);
        sendToRingSuccessor(new Mensaje(Mensaje.Tipo.ELECTION, id, id, vectorClock));
    }

    public void becomeLeader() {
        if (this.isLeader)
            return;
        this.isLeader = true;
        dbManager.saveNodeState(id, isLeader, vectorClock);
        System.out.println("!!! SOY EL NUEVO LÍDER (CGT) !!!");
        try {
            ICGT stub = (ICGT) UnicastRemoteObject.exportObject(this, 0);
            Registry registry;
            try {
                registry = LocateRegistry.createRegistry(1099);
            } catch (Exception e) {
                registry = LocateRegistry.getRegistry(1099);
            }
            registry.rebind("CGT_Service", stub);
        } catch (Exception e) {
        }
    }

    // --- P2P ---
    private void startP2PServer() {
        try (ServerSocket serverSocket = new ServerSocket(this.port)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                try (ObjectInputStream in = new ObjectInputStream(clientSocket.getInputStream())) {
                    Mensaje msg = (Mensaje) in.readObject();
                    this.vectorClock.update(msg.vectorClock);
                    dbManager.saveNodeState(id, isLeader, vectorClock);
                    dispatchMessage(msg);
                } catch (Exception e) {
                }
                clientSocket.close();
            }
        } catch (Exception e) {
        }
    }

    private void dispatchMessage(Mensaje msg) {
        switch (msg.tipo) {
            case STOCK_UPDATE:
                try {
                    String contenido = (String) msg.contenido;
                    if (contenido.contains(":")) {
                        String[] parts = contenido.split(":");
                        String prodName = parts[0];
                        int qty = Integer.parseInt(parts[1]);
                        stockRed.putIfAbsent(msg.senderId, new HashMap<>());
                        stockRed.get(msg.senderId).merge(prodName, qty, Integer::sum);
                        System.out.println("📦 [RED] Bodega " + msg.senderId + " actualizó: " + prodName);
                    }
                } catch (Exception e) {
                }
                break;
            case ELECTION:
                int incomingId = (int) msg.contenido;
                if (incomingId < id) {
                    msg.contenido = id;
                    sendToRingSuccessor(msg);
                } else if (incomingId > id) {
                    sendToRingSuccessor(msg);
                } else {
                    becomeLeader();
                    sendToRingSuccessor(new Mensaje(Mensaje.Tipo.COORDINATOR, id, id, vectorClock));
                }
                break;
            case COORDINATOR:
                if ((int) msg.contenido != id) {
                    this.isLeader = false;
                    dbManager.saveNodeState(id, isLeader, vectorClock);
                    System.out.println("👑 Nuevo Líder: Nodo " + msg.contenido);
                    sendToRingSuccessor(msg);
                }
                break;
            case MAEKAWA_REQUEST:
                Mensaje response = maekawa.handleRequest(msg, vectorClock);
                if (response != null)
                    sendDirectMessage("127.0.0.1", 5000 + msg.senderId, response);
                break;
            case MAEKAWA_VOTE:
                synchronized (maekawaLock) {
                    votesReceivedCount++;
                    if (votesReceivedCount >= QUORUM_SIZE)
                        maekawaLock.notifyAll();
                }
                break;
            case MAEKAWA_RELEASE:
                maekawa.handleRelease(msg, vectorClock);
                break;
        }
    }

    private void sendDirectMessage(String ip, int port, Mensaje msg) {
        try (Socket s = new Socket(ip, port); ObjectOutputStream out = new ObjectOutputStream(s.getOutputStream())) {
            out.writeObject(msg);
        } catch (Exception e) {
        }
    }

    private void broadcastMessage(Mensaje msg) {
        int[] simulationPorts = { 5001, 5002, 5003 };
        for (int p : simulationPorts)
            if (p != this.port)
                sendDirectMessage("127.0.0.1", p, msg);
    }

    private void sendToRingSuccessor(Mensaje msg) {
        try {
            sendDirectMessage(successor.ip, successor.port, msg);
        } catch (Exception e) {
        }
    }

    // --- NUEVAS FUNCIONES DE VISUALIZACIÓN ---

    public String getStatus() {
        return "ID: " + id + " | Líder: " + isLeader + " | Reloj: " + vectorClock.toString();
    }

    // Opción 5.1: Solo Local
    public void showLocalInventory() {
        System.out.println("\n=== 🏠 INVENTARIO LOCAL (Bodega " + id + ") ===");
        if (stockLocal.isEmpty())
            System.out.println("   (Vacío)");
        else
            stockLocal.forEach((k, v) -> System.out.println("   - " + k + ": " + v));
        System.out.println("==============================================\n");
    }

    // Opción 5.2: Global Completo
    public void showGlobalInventory() {
        System.out.println("\n=== 🌎 INVENTARIO GLOBAL DE LA RED ===");

        // 1. Mostrar el mío primero
        System.out.println("[Bodega " + id + "] (Propio)");
        if (stockLocal.isEmpty())
            System.out.println("   (Vacío)");
        else
            stockLocal.forEach((k, v) -> System.out.println("   - " + k + ": " + v));

        // 2. Mostrar lo de los demás
        if (stockRed.isEmpty()) {
            System.out.println("\n[Otros Nodos] -> Sin información.");
        } else {
            stockRed.forEach((nodoId, productos) -> {
                System.out.println("\n[Bodega " + nodoId + "]");
                if (productos.isEmpty())
                    System.out.println("   (Vacío)");
                else
                    productos.forEach((prod, cant) -> System.out.println("   - " + prod + ": " + cant));
            });
        }
        System.out.println("======================================\n");
    }

    public void addProduct(String productName, int quantity) {
        stockLocal.put(productName, stockLocal.getOrDefault(productName, 0) + quantity);
        dbManager.saveInventory(id, stockLocal);

        this.vectorClock.tick();
        dbManager.saveNodeState(id, isLeader, vectorClock);

        Mensaje updateMsg = new Mensaje(Mensaje.Tipo.STOCK_UPDATE, this.id, productName + ":" + quantity,
                this.vectorClock);
        broadcastMessage(updateMsg);

        logger.info("Producto agregado: " + productName);
    }

    public void simulateLocalEvent() {
        this.vectorClock.tick();
        dbManager.saveNodeState(id, isLeader, vectorClock);
        broadcastMessage(new Mensaje(Mensaje.Tipo.STOCK_UPDATE, id, "TICK", this.vectorClock));
        logger.fine("Evento local simulado.");
    }
}