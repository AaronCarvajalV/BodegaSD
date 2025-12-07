package main.java;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Scanner;

public class OficinaCentral {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        System.out.println("\n=== 🏢 OFICINA CENTRAL (CLIENTE RMI) ===");
        System.out.println("Esperando conectar con el Coordinador Global (CGT)...");

        while (true) {
            System.out.println("\n--- MENÚ DE GESTIÓN ---");
            System.out.println("1. 🆕 Registrar Nuevo Producto (Global)");
            System.out.println("2. 🚨 Iniciar Reabastecimiento Crítico (Exclusión Mutua)");
            System.out.println("3. ❌ Salir");
            System.out.print("Seleccione una orden: ");

            String input = scanner.nextLine();

            try {
                int opcion = Integer.parseInt(input);

                // Paso Crítico: Buscamos al líder ACTUAL antes de cada operación.
                // Esto hace al sistema robusto frente a cambios de líder.
                ICGT cgt = conectarConCGT();

                if (cgt == null) {
                    System.out.println("⚠️ ERROR: No se encontró un CGT activo.");
                    System.out.println("   -> Asegúrese de haber iniciado una ELECCIÓN en las bodegas.");
                    continue;
                }

                switch (opcion) {
                    // En OficinaCentral.java, dentro del switch case 1:

                    case 1:
                        System.out.print("Ingrese nombre del nuevo producto: ");
                        String nombreProd = scanner.nextLine();

                        // [NUEVO] Pedir cantidad
                        System.out.print("Ingrese cantidad inicial (Stock base): ");
                        int cantInicial = 0;
                        try {
                            cantInicial = Integer.parseInt(scanner.nextLine());
                        } catch (NumberFormatException e) {
                            System.out.println("Cantidad inválida, se usará 0.");
                        }

                        // Llamada Remota (RMI) con los dos datos
                        cgt.registrarNuevoProducto(nombreProd, cantInicial);
                        System.out.println("✅ Orden enviada al CGT exitosamente.");
                        break;

                    case 2:
                        System.out.println("Solicitando consolidación global...");
                        // Llamada Remota (RMI)
                        cgt.iniciarReabastecimientoCritico();
                        System.out.println("✅ Reabastecimiento Crítico finalizado.");
                        break;

                    case 3:
                        System.out.println("Cerrando Oficina Central...");
                        System.exit(0);
                        break;

                    default:
                        System.out.println("Opción no válida.");
                }

            } catch (NumberFormatException e) {
                System.out.println("Por favor ingrese un número.");
            } catch (Exception e) {
                System.out.println("❌ Error de comunicación RMI: " + e.getMessage());
                e.printStackTrace();
            }
        }
    }

    /**
     * Busca en el registro RMI local el servicio llamado "CGT_Service".
     * Este servicio siempre apuntará al nodo que sea líder en ese momento.
     */
    private static ICGT conectarConCGT() {
        try {
            // Conectar al registro en el puerto 1099 (puerto por defecto RMI)
            Registry registry = LocateRegistry.getRegistry("127.0.0.1", 1099);
            // Buscar el objeto remoto (Lookup)
            return (ICGT) registry.lookup("CGT_Service");
        } catch (Exception e) {
            // Si falla, es probable que nadie sea líder todavía
            return null;
        }
    }
}