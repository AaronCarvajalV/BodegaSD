package main.java;

import java.util.Scanner;

public class App {
    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Uso: java main.java.App <nodeId>");
            return;
        }

        int nodeId = Integer.parseInt(args[0]);
        DatabaseManager dbManager = new DatabaseManager();

        // Configuración de la red (3 Nodos)
        int[] allNodes = {1, 2, 3};
        int port = 5000 + nodeId;

        // Definir el sucesor para el Anillo (1->2, 2->3, 3->1)
        int successorId = (nodeId % 3) + 1;
        NodeInfo successor = new NodeInfo(successorId, "127.0.0.1", 5000 + successorId);

        // Instanciar el Nodo
        BodegaNode nodo = new BodegaNode(nodeId, allNodes, port, successor, dbManager);

        // [AUTO-ARRANQUE] Esperamos un poco y buscamos líder automáticamente
        new Thread(() -> {
            try { Thread.sleep(2000); } catch (Exception e){}
            System.out.println("\n🔄 [AUTO] Iniciando búsqueda de líder al arrancar...");
            nodo.startElection();
        }).start();

        Scanner scanner = new Scanner(System.in);
        boolean running = true;

        while (running) {
            try {
                // MENÚ LIMPIO Y PROFESIONAL
                System.out.println("\n--- 🏭 MENU BODEGA " + nodeId + " 🏭 ---");
                System.out.println("1. 📊 Ver Estado (Reloj y Líder)");
                System.out.println("2. 📦 Ver Inventario (Local y Global)");
                System.out.println("3. ➕ Agregar Producto (Entrada)");
                System.out.println("4. 💰 Registrar Venta (Salida)");
                System.out.println("5. 🚚 Transferir Stock a otra Bodega");
                System.out.println("6. ❌ Salir");
                System.out.println("-------------------------------------");
                // (Opcional oculto) 99. Debug Maekawa Local
                
                System.out.print("Seleccione una opción: ");
                String input = scanner.nextLine();
                
                // Evitar error si dan Enter vacío
                if (input.trim().isEmpty()) continue;
                
                int option = Integer.parseInt(input);

                switch (option) {
                    case 1:
                        System.out.println(nodo.getStatus());
                        break;
                    case 2:
                        nodo.showGlobalInventory();
                        break;
                    case 3:
                        System.out.print("Nombre del producto: ");
                        String prodAdd = scanner.nextLine();
                        System.out.print("Cantidad a agregar: ");
                        int qtyAdd = Integer.parseInt(scanner.nextLine());
                        nodo.addProduct(prodAdd, qtyAdd);
                        break;
                    case 4:
                        System.out.print("Nombre del producto a vender: ");
                        String prodSell = scanner.nextLine();
                        System.out.print("Cantidad a vender: ");
                        int qtySell = Integer.parseInt(scanner.nextLine());
                        nodo.sellProduct(prodSell, qtySell);
                        break;
                    case 5:
                        System.out.print("ID Bodega destino (1-3): ");
                        int targetId = Integer.parseInt(scanner.nextLine());
                        System.out.print("Producto: ");
                        String prodTrans = scanner.nextLine();
                        System.out.print("Cantidad: ");
                        int qtyTrans = Integer.parseInt(scanner.nextLine());
                        nodo.transferProduct(targetId, prodTrans, qtyTrans);
                        break;
                    case 6:
                        System.out.println("Cerrando nodo...");
                        running = false;
                        System.exit(0);
                        break;
                        
                    // Opción Oculta para Debug (por si acaso quieres probar Maekawa sin la oficina)
                    case 99:
                        System.out.println("🛠️ [DEBUG] Forzando inicio de Sección Crítica...");
                        nodo.iniciarReabastecimientoCritico();
                        break;

                    default:
                        System.out.println("Opción no válida.");
                }
            } catch (NumberFormatException e) {
                System.out.println("⚠️ Por favor ingrese un número válido.");
            } catch (Exception e) {
                System.out.println("❌ Error: " + e.getMessage());
                e.printStackTrace();
            }
        }
    }
}