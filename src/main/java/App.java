package main.java;

import java.util.Scanner;
import java.util.logging.Logger;

public class App {
    private static final Logger logger = Logger.getLogger(App.class.getName());

    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Uso: java main.java.App <NodeID> (1, 2, o 3)");
            return;
        }

        int nodeId = Integer.parseInt(args[0]);
        System.out.println("Iniciando Bodega Node " + nodeId + "...");

        // Cargar configuración
        DatabaseManager dbManager = new DatabaseManager();

        // Configuración de red simulada (Puertos fijos para el demo)
        int port = 5000 + nodeId;
        int[] allNodes = { 1, 2, 3 }; // IDs de los nodos en la red

        // Configuración del anillo (Sucesor)
        // Nodo 1 -> 2, Nodo 2 -> 3, Nodo 3 -> 1
        int successorId = (nodeId % 3) + 1;
        NodeInfo successor = new NodeInfo(successorId, "127.0.0.1", 5000 + successorId);

        // Instanciar el Nodo
        BodegaNode nodo = new BodegaNode(nodeId, allNodes, port, successor, dbManager);

        // Interfaz de consola simple
        Scanner scanner = new Scanner(System.in);
        boolean running = true;

        while (running) {
            try {
                System.out.println("\n--- MENU BODEGA " + nodeId + " ---");
                System.out.println("1. Ver Estado (Reloj y Líder)");
                System.out.println("2. [Anillo] Iniciar Elección (Si CGT falla)");
                System.out.println("3. [DEBUG/TEST] Forzar Acceso Crítico Local (Sin RMI)");
                System.out.println("4. [P2P] Simular evento local (Tick manual)");
                System.out.println("5. Ver Inventario");
                System.out.println("6. Agregar Producto");
                System.out.println("7. Salir");
                System.out.print("Seleccione opción: ");

                String input = scanner.nextLine();
                int opcion = Integer.parseInt(input);

                switch (opcion) {
                    case 1:
                        System.out.println(nodo.getStatus());
                        break;
                    case 2:
                        nodo.startElection();
                        break;
                    case 3:
                        try {
                            nodo.iniciarReabastecimientoCritico();
                        } catch (Exception e) {
                            System.out.println("Error: " + e.getMessage());
                        }
                        break;
                    case 4:
                        nodo.simulateLocalEvent();
                        break;
                    // --- AQUÍ ESTÁ EL CAMBIO PARA EL ERROR ---
                    case 5:
                        System.out.println("\n--- CONSULTA DE INVENTARIO ---");
                        System.out.println("1. Ver solo Bodega Local");
                        System.out.println("2. Ver Inventario Global (Todos)");
                        System.out.print("Elige opcion: ");

                        try {
                            int subOpcion = Integer.parseInt(scanner.nextLine());
                            if (subOpcion == 1) {
                                nodo.showLocalInventory();
                            } else if (subOpcion == 2) {
                                nodo.showGlobalInventory();
                            } else {
                                System.out.println("Opción inválida.");
                            }
                        } catch (NumberFormatException e) {
                            System.out.println("Entrada inválida.");
                        }
                        break;
                    // -----------------------------------------
                    case 6:
                        System.out.print("Nombre del producto: ");
                        String prod = scanner.nextLine();
                        System.out.print("Cantidad inicial: ");
                        int qty = Integer.parseInt(scanner.nextLine());
                        nodo.addProduct(prod, qty);
                        break;
                    case 7:
                        running = false;
                        dbManager.close();
                        System.out.println("Saliendo...");
                        System.exit(0);
                        break;
                    default:
                        System.out.println("Opción no válida.");
                }
            } catch (Exception e) {
                System.out.println("Error en el menú: " + e.getMessage());
                // e.printStackTrace(); // Descomentar para debug
            }
        }
        scanner.close();
    }
}