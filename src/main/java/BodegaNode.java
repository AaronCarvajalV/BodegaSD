package main.java;

import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

public class BodegaNode implements ICGT {
    private static final Logger logger = Logger.getLogger(BodegaNode.class.getName());

    private int id;
    private int port;
    private boolean isLeader = false;

    // Estado de bloqueo por operación crítica (Maekawa / Reabastecimiento)
    private boolean bloqueoCritico = false;

    // Variables para Tolerancia a Fallos y Elección
    private boolean isElectionRunning = false;
    private int currentLeaderId = -1;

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

        // 1. Inicializar componentes
        this.vectorClock = new VectorClock(id, allNodes);

        // Recuperamos el tiempo desde la BD para no tener amnesia
        dbManager.loadVectorClock(id, this.vectorClock);

        this.ringElection = new RingElection();

        // Configuración Maekawa
        this.QUORUM_SIZE = (int) Math.ceil(Math.sqrt(allNodes.length));
        this.maekawa = new MaekawaProtocol(id, QUORUM_SIZE);
        this.votingSet = allNodes;

        // 2. Cargar inventario propio
        this.stockLocal = dbManager.loadInventory(id);

        // 3. Cargar inventario de la red (Histórico en BD)
        for (int nodeId : allNodes) {
            if (nodeId != this.id) {
                Map<String, Integer> inventarioVecino = dbManager.loadInventory(nodeId);
                if (!inventarioVecino.isEmpty()) {
                    stockRed.put(nodeId, inventarioVecino);
                    System.out.println("📥 [INICIO] Inventario cargado de Bodega " + nodeId + " desde BD.");
                }
            }
        }

        // Iniciar servidores y hilos de fondo
        new Thread(this::startP2PServer).start();
        startFailureDetector(); // Watchdog activado

        logger.info("Bodega " + id + " lista en puerto " + port);
    }

    // --- LÓGICA DE NEGOCIO Y P2P ---

    private void startP2PServer() {
        try (ServerSocket serverSocket = new ServerSocket(this.port)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                try (ObjectInputStream in = new ObjectInputStream(clientSocket.getInputStream())) {
                    Mensaje msg = (Mensaje) in.readObject();

                    // Actualizar reloj lógico al recibir mensaje
                    this.vectorClock.update(msg.vectorClock);
                    dbManager.saveNodeState(id, isLeader, vectorClock);

                    dispatchMessage(msg);
                } catch (Exception e) {
                    // Ignorar errores de conexión puntual
                }
                clientSocket.close();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void dispatchMessage(Mensaje msg) {
        // [DEBUG] Chivato para ver todo lo que llega
        System.out.println("📨 [DEBUG] Recibido mensaje Tipo: " + msg.tipo + " | De: " + msg.senderId);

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
                String listaIdsStr = (String) msg.contenido;
                String[] ids = listaIdsStr.split(",");
                boolean soyElIniciador = false;

                // 1. Verificar si el mensaje dio la vuelta completa
                for (String idStr : ids) {
                    if (Integer.parseInt(idStr) == this.id) {
                        soyElIniciador = true;
                        break;
                    }
                }

                if (soyElIniciador) {
                    // --- FASE DE DECISIÓN ---
                    System.out.println("🔄 [ANILLO] Vuelta completa. Candidatos: " + listaIdsStr);

                    int maxId = -1;
                    for (String idStr : ids) {
                        int participanteId = Integer.parseInt(idStr);
                        if (participanteId > maxId)
                            maxId = participanteId;
                    }
                    System.out.println("🗳️ [DECISIÓN] El ID más alto es: " + maxId);

                    this.isElectionRunning = false; // Liberar bandera

                    if (maxId == this.id) {
                        this.becomeLeader();
                    }

                    Mensaje coordMsg = new Mensaje(Mensaje.Tipo.COORDINATOR, id, maxId, vectorClock);
                    sendToRingSuccessor(coordMsg);

                } else {
                    // --- FASE DE PROPAGACIÓN ---
                    String nuevaLista = listaIdsStr + "," + this.id;
                    System.out.println("➡️ [ANILLO] Paso al sucesor: " + nuevaLista);
                    msg.contenido = nuevaLista;
                    sendToRingSuccessor(msg);
                }
                break;

            case COORDINATOR:
                int nuevoLider = (int) msg.contenido;
                this.currentLeaderId = nuevoLider;

                if (nuevoLider == this.id) {
                    if (!this.isLeader)
                        this.becomeLeader();
                    System.out.println("👑 [ANILLO] Ciclo completado. Soy el Líder confirmado.");
                } else {
                    this.isLeader = false;
                    dbManager.saveNodeState(id, isLeader, vectorClock);
                    System.out.println("👑 Nuevo Líder confirmado: Nodo " + nuevoLider);
                    sendToRingSuccessor(msg);
                }
                break;

            case MAEKAWA_REQUEST:
                this.bloqueoCritico = true;
                System.out.println("🔒 ALERTA: Sistema entrando en modo crítico.");
                Mensaje response = maekawa.handleRequest(msg, vectorClock);

                if (response != null) {
                    try {
                        int targetPort = 5000 + msg.senderId;
                        sendDirectMessage("127.0.0.1", targetPort, response);
                    } catch (Exception e) {
                    }
                }
                break;

            case MAEKAWA_VOTE:
                synchronized (maekawaLock) {
                    votesReceivedCount++;
                    if (votesReceivedCount >= QUORUM_SIZE)
                        maekawaLock.notifyAll();
                }
                break;

            case MAEKAWA_RELEASE:
                this.bloqueoCritico = false;
                System.out.println("🔓 ALERTA: Sistema desbloqueado.");
                maekawa.handleRelease(msg, vectorClock);
                break;

            case GLOBAL_RESTOCK:
                System.out.println("👀 [DEBUG] Recibida orden GLOBAL_RESTOCK.");
                try {
                    int cantidadExtra = Integer.parseInt((String) msg.contenido);
                    System.out.println("🎁 ¡REGALO DEL CGT! Sumando " + cantidadExtra);

                    for (String prod : stockLocal.keySet()) {
                        int antes = stockLocal.get(prod);
                        stockLocal.put(prod, antes + cantidadExtra);
                        System.out.println("   -> " + prod + ": " + antes + " -> " + (antes + cantidadExtra));
                    }
                    dbManager.saveInventory(id, stockLocal);
                } catch (Exception e) {
                    System.out.println("❌ Error en RESTOCK: " + e.getMessage());
                }
                break;

            case TRANSFER_RECEIVE:
                try {
                    String contenido = (String) msg.contenido;
                    String[] parts = contenido.split(":");
                    String prodName = parts[0];
                    int qty = Integer.parseInt(parts[1]);
                    System.out.println("🚚 Recibidos " + qty + " " + prodName + " de Bodega " + msg.senderId);
                    this.addProduct(prodName, qty);
                } catch (Exception e) {
                }
                break;
        }
    }

    // --- ENVÍO DE MENSAJES ---

    private void sendDirectMessage(String ip, int port, Mensaje msg) throws Exception {
        try (Socket s = new Socket(ip, port); ObjectOutputStream out = new ObjectOutputStream(s.getOutputStream())) {
            out.writeObject(msg);
        } // Lanzamos la excepción hacia arriba si falla
    }

    private void broadcastMessage(Mensaje msg) {
        int[] simulationPorts = { 5001, 5002, 5003 };
        for (int p : simulationPorts) {
            if (p != this.port) {
                try {
                    sendDirectMessage("127.0.0.1", p, msg);
                } catch (Exception e) {
                    System.out.println("⚠️ Falló broadcast a puerto " + p);
                }
            }
        }
    }

    // Lógica Blindada: Verifica vida antes de enviar para evitar "Falsos Positivos"
    private void sendToRingSuccessor(Mensaje msg) {
        boolean sent = false;
        int attempts = 0;
        int targetId = (this.id % 3) + 1; // Sucesor natural

        while (!sent && attempts < 3) {
            System.out.println("   Start--> Intentando conectar con Bodega " + targetId + "...");
            try {
                if (!isNodeAlive(targetId)) {
                    throw new Exception("El nodo " + targetId + " no responde Ping.");
                }
                int targetPort = 5000 + targetId;
                sendDirectMessage("127.0.0.1", targetPort, msg);
                System.out.println("   --> ✅ ¡Mensaje enviado a Bodega " + targetId + "!");
                sent = true;
            } catch (Exception e) {
                System.out.println("   ⚠️ [ANILLO] Fallo con Bodega " + targetId + ". Saltando...");
                targetId = (targetId % 3) + 1;
                attempts++;
            }
        }

        if (!sent) {
            System.out.println("❌ ERROR CRÍTICO: Anillo roto.");
            this.isElectionRunning = false;
            becomeLeader();
        }
    }

    // --- FUNCIONES DEL SISTEMA ---

    // a. Inicio de la Elección
    public void startElection() {
        if (isElectionRunning)
            return;
        isElectionRunning = true;
        System.out.println("🗳️ [ANILLO] Iniciando elección (Soy Nodo P)...");
        String listaParticipantes = String.valueOf(this.id);
        vectorClock.tick();
        sendToRingSuccessor(new Mensaje(Mensaje.Tipo.ELECTION, id, listaParticipantes, vectorClock));
    }

    // Método para asumir el liderazgo y registrar el servicio RMI
    private void becomeLeader() {
        if (this.isLeader)
            return;

        this.isLeader = true;
        this.currentLeaderId = this.id;

        System.out.println("\n!!! SOY EL NUEVO LÍDER (CGT) !!!");
        System.out.println("📡 Registrando servicio RMI...");

        try {
            try {
                LocateRegistry.createRegistry(1099);
            } catch (Exception e) {
            } // Ya existe

            ICGT stub;
            try {
                stub = (ICGT) UnicastRemoteObject.exportObject(this, 0);
            } catch (Exception e) {
                stub = (ICGT) UnicastRemoteObject.toStub(this);
            }
            Registry registry = LocateRegistry.getRegistry(1099);
            registry.rebind("CGT_Service", stub);
            System.out.println("✅ Servicio RMI vinculado.");

        } catch (Exception e) {
            System.out.println("❌ Error RMI: " + e.getMessage());
        }
        dbManager.saveNodeState(id, isLeader, vectorClock);
    }

    // --- DETECTOR DE FALLOS (WATCHDOG) ---
    private void startFailureDetector() {
        new Thread(() -> {
            System.out.println("🕵️‍♂️ Watchdog activado.");
            while (true) {
                try {
                    Thread.sleep(4000);
                    if (!isLeader && currentLeaderId != -1 && !isElectionRunning) {
                        if (!isNodeAlive(currentLeaderId)) {
                            System.out.println("\n🚨 ALERTA: Líder caído.");
                            startElection();
                        }
                    }
                } catch (InterruptedException e) {
                    break;
                }
            }
        }).start();
    }

    private boolean isNodeAlive(int targetId) {
        if (targetId == this.id)
            return true;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 5000 + targetId), 1000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // --- OPERACIONES DE INVENTARIO ---

    public void addProduct(String productName, int quantity) {
        if (bloqueoCritico) {
            System.out.println("⛔ ¡ACCESO DENEGADO! El sistema está en mantenimiento crítico (CGT).");
            System.out.println("   Espere a que el Líder termine.");
            return; // <--- AQUÍ SE DETIENE LA BODEGA 1
        }
        stockLocal.put(productName, stockLocal.getOrDefault(productName, 0) + quantity);
        dbManager.saveInventory(id, stockLocal);
        this.vectorClock.tick();
        dbManager.saveNodeState(id, isLeader, vectorClock);

        broadcastMessage(
                new Mensaje(Mensaje.Tipo.STOCK_UPDATE, this.id, productName + ":" + quantity, this.vectorClock));

        if (quantity > 0)
            logger.info("➕ Stock entrante: " + productName + " (+" + quantity + ")");
        else
            logger.info("➖ Stock saliente: " + productName + " (" + quantity + ")");
    }

    public void sellProduct(String productName, int quantity) {
        if (bloqueoCritico) {
            System.out.println("⛔ SISTEMA BLOQUEADO.");
            return;
        }
        if (!stockLocal.containsKey(productName)) {
            System.out.println("❌ Error: Producto no existe.");
            return;
        }
        int currentStock = stockLocal.get(productName);
        if (currentStock < quantity) {
            System.out.println("❌ Error: Stock insuficiente.");
            return;
        }
        addProduct(productName, -quantity);
        System.out.println("💰 Venta registrada: " + quantity + " " + productName);
    }

    public void transferProduct(int targetNodeId, String productName, int quantity) {
        int currentStock = stockLocal.getOrDefault(productName, 0);
        if (currentStock < quantity) {
            System.out.println("❌ Stock insuficiente.");
            return;
        }
        addProduct(productName, -quantity);
        Mensaje transferMsg = new Mensaje(Mensaje.Tipo.TRANSFER_RECEIVE, this.id, productName + ":" + quantity,
                this.vectorClock);
        try {
            sendDirectMessage("127.0.0.1", 5000 + targetNodeId, transferMsg);
            System.out.println("🚚 Enviado a Bodega " + targetNodeId);
        } catch (Exception e) {
            System.out.println("❌ Error en transferencia.");
        }
    }

    public void simulateLocalEvent() {
        this.vectorClock.tick();
        broadcastMessage(new Mensaje(Mensaje.Tipo.STOCK_UPDATE, id, "TICK", this.vectorClock));
    }

    private void consolidarInventarioGlobal() {
        System.out.println("\n🚨 INICIANDO REABASTECIMIENTO CRÍTICO 🚨");

        // [PASO CLAVE] 1. Gritar a la red: "¡BLOQUEENSE TODOS!"
        System.out.println("🔒 Enviando orden de BLOQUEO a la red...");

        // Usamos MAEKAWA_REQUEST como señal de bloqueo universal
        broadcastMessage(new Mensaje(Mensaje.Tipo.MAEKAWA_REQUEST, id, "BLOQUEO_TOTAL", vectorClock));

        // Me bloqueo a mí mismo también
        this.bloqueoCritico = true;

        // --- FASE DE ESPERA (Para que te de tiempo de probar en Bodega 1) ---
        try {
            System.out.println("\n⏳ SISTEMA BLOQUEADO (30 segundos)...");
            System.out.println("👉 ¡CORRE A LA BODEGA 1 E INTENTA AGREGAR ALGO! (Debe fallar)");
            Thread.sleep(30000);
        } catch (InterruptedException e) {
        }

        // --- FASE DE TRABAJO ---
        System.out.println("\n📦 Reforzando Stock del Líder...");
        for (String prod : stockLocal.keySet()) {
            stockLocal.put(prod, stockLocal.get(prod) + 40);
            vectorClock.tick();
            broadcastMessage(new Mensaje(Mensaje.Tipo.STOCK_UPDATE, id, prod + ":40", vectorClock));
        }

        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
        }

        System.out.println("📢 Enviando orden GLOBAL_RESTOCK...");
        Mensaje restockOrder = new Mensaje(Mensaje.Tipo.GLOBAL_RESTOCK, id, "40", vectorClock);
        broadcastMessage(restockOrder);

        dbManager.saveInventory(id, stockLocal);
        dbManager.saveNodeState(id, isLeader, vectorClock);

        // [PASO FINAL] 2. Gritar a la red: "¡YA PUEDEN SEGUIR!"
        System.out.println("🔓 Liberando sistema...");
        broadcastMessage(new Mensaje(Mensaje.Tipo.MAEKAWA_RELEASE, id, "LIBERAR", vectorClock));

        // Me desbloqueo a mí mismo
        this.bloqueoCritico = false;

        System.out.println("\n✅ REABASTECIMIENTO COMPLETADO.");
    }

    // --- VISUALIZACIÓN ---
    public String getStatus() {
        return "ID: " + id + " | Líder: " + isLeader + " | Reloj: " + vectorClock.toString();
    }

    public void showLocalInventory() {
        System.out.println("\n=== 🏠 INVENTARIO LOCAL ===");
        stockLocal.forEach((k, v) -> System.out.println("   - " + k + ": " + v));
    }

    public void showGlobalInventory() {
        System.out.println("\n=== 🌎 INVENTARIO GLOBAL ===");
        System.out.println("[Propio]");
        stockLocal.forEach((k, v) -> System.out.println("   - " + k + ": " + v));
        stockRed.forEach((nid, prods) -> {
            System.out.println("\n[Bodega " + nid + "]");
            prods.forEach((p, c) -> System.out.println("   - " + p + ": " + c));
        });
        System.out.println("==========================\n");
    }

    // ==========================================
    // SECCIÓN RMI (Implementación de ICGT)
    // ==========================================

    @Override
    public void registrarProducto(String nombre, int cantidad) throws RemoteException {
        if (!this.isLeader) {
            System.out.println("⚠️ [RMI] No soy líder. Ignorando.");
            return;
        }
        System.out.println("\n📝 [RMI] Solicitud registro: " + nombre);
        this.addProduct(nombre, cantidad);
        System.out.println("✅ Producto registrado.");
    }

    @Override
    public void iniciarReabastecimientoCritico() throws RemoteException {
        if (!this.isLeader)
            return;
        System.out.println("🚨 [RMI] Solicitud Reabastecimiento.");
        new Thread(this::consolidarInventarioGlobal).start();
    }
}