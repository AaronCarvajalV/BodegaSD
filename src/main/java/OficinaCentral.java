package main.java;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Scanner;

public class OficinaCentral {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        System.out.println("\n=== 🏢 OFICINA CENTRAL (CLIENTE RMI) ===");
        System.out.println("El sistema buscará automáticamente al Líder (CGT) actual para cada orden.");

        while (true) {
            System.out.println("\n--- MENÚ DE GESTIÓN ---");
            System.out.println("1. 🆕 Registrar Nuevo Producto (En Bodega Lider)");
            System.out.println("2. 🚨 Iniciar Reabastecimiento Crítico (Exclusión Mutua)");
            System.out.println("3. ❌ Salir");
            System.out.print("Seleccione una orden: ");

            String input = scanner.nextLine();

            try {
                int opcion = Integer.parseInt(input);

                if (opcion == 3) {
                    System.out.println("👋 Cerrando Oficina Central...");
                    System.exit(0);
                }

                // ---------------------------------------------------------
                // PASO CRÍTICO: BÚSQUEDA DINÁMICA DEL LÍDER
                // Buscamos quién es el líder AHORA MISMO. Si el líder cambió
                // hace 1 segundo, aquí obtendremos la referencia correcta.
                // ---------------------------------------------------------
                System.out.println("🔍 Conectando con el líder actual...");
                ICGT cgt = conectarConCGT();

                if (cgt == null) {
                    System.out.println("⚠️  AVISO: No se pudo conectar con el CGT.");
                    System.out.println("   -> Posiblemente se está eligiendo un nuevo líder.");
                    System.out.println("   -> Espere unos segundos e intente de nuevo.");
                    continue; // Volver al menú
                }

                switch (opcion) {
                    case 1:
                        System.out.print("Ingrese nombre del nuevo producto: ");
                        String nombreProd = scanner.nextLine();

                        System.out.print("Ingrese cantidad inicial (Stock base): ");
                        int cantInicial = 0;
                        try {
                            cantInicial = Integer.parseInt(scanner.nextLine());
                        } catch (NumberFormatException e) {
                            System.out.println("⚠️ Cantidad inválida, se usará 0.");
                        }

                        // Llamada Remota (RMI)
                        // Nota: Asegúrate que tu interfaz ICGT tenga este método. 
                        // Usualmente lo llamamos 'registrarProducto'.
                        cgt.registrarProducto(nombreProd, cantInicial);
                        
                        System.out.println("✅ Orden recibida por el CGT. El producto se propagará a la red.");
                        break;

                    case 2:
                        System.out.println("🚨 Solicitando consolidación global (Esto bloqueará las bodegas)...");
                        
                        // Llamada Remota (RMI)
                        cgt.iniciarReabastecimientoCritico();
                        
                        System.out.println("✅ Reabastecimiento Crítico finalizado correctamente.");
                        break;

                    default:
                        System.out.println("🚫 Opción no válida.");
                }

            } catch (NumberFormatException e) {
                System.out.println("❌ Por favor ingrese un número válido.");
            } catch (Exception e) {
                // Si ocurre un error aquí, es probable que el líder haya caído 
                // justo en el milisegundo en que enviamos la orden.
                System.out.println("❌ Error de comunicación con el Líder.");
                System.out.println("   Causa: " + e.getMessage());
                System.out.println("   (Intente de nuevo, el sistema ya debería estar eligiendo otro líder)");
            }
        }
    }

    /**
     * Busca en el registro RMI local el servicio llamado "CGT_Service".
     * Este servicio siempre apuntará al nodo que sea líder en ese momento.
     */
    private static ICGT conectarConCGT() {
        try {
            // Conectar al registro en el puerto 1099 (localhost)
            Registry registry = LocateRegistry.getRegistry("127.0.0.1", 1099);
            // Buscar el objeto remoto (Lookup)
            return (ICGT) registry.lookup("CGT_Service");
        } catch (Exception e) {
            // Retornamos null para manejar el error amigablemente en el menú
            return null;
        }
    }
}