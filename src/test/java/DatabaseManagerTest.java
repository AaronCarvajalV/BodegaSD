package main.java;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

public class DatabaseManagerTest {
    private DatabaseManager dbManager;

    @BeforeEach
    public void setUp() {
        dbManager = new DatabaseManager();
    }

    @AfterEach
    public void tearDown() {
        if (dbManager != null) {
            dbManager.close();
        }
    }

    @Test
    public void testSaveAndLoadInventory() {
        int nodeId = 1;
        Map<String, Integer> inventory = new HashMap<>();
        inventory.put("Producto A", 10);
        inventory.put("Producto B", 20);

        // Guardar inventario
        dbManager.saveInventory(nodeId, inventory);

        // Cargar inventario
        Map<String, Integer> loadedInventory = dbManager.loadInventory(nodeId);

        // Verificar
        assertEquals(10, loadedInventory.get("Producto A"));
        assertEquals(20, loadedInventory.get("Producto B"));
        assertEquals(2, loadedInventory.size());
    }

    @Test
    public void testSaveNodeState() {
        int nodeId = 1;
        boolean isLeader = true;
        VectorClock vectorClock = new VectorClock(1, new int[]{1, 2, 3});
        vectorClock.tick();

        // Guardar estado
        dbManager.saveNodeState(nodeId, isLeader, vectorClock);

        // Nota: Para verificar, necesitaríamos un método para cargar estado
        // Por ahora, solo verificamos que no lance excepciones
        assertTrue(true); // Placeholder
    }
}
