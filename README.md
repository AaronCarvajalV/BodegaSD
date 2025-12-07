# Sistema Bodega - Instalación y Ejecución

## ¿Qué se implementó?

Este proyecto es un **sistema distribuido simulado para la gestión de bodegas (almacenes)** que utiliza algoritmos distribuidos avanzados. En esta sesión se implementaron las siguientes mejoras:

### ✅ Funcionalidades Agregadas:
- **Base de Datos H2**: Persistencia completa de inventario y estado de nodos
- **Sistema de Logging**: Logging configurable con archivos y consola
- **Configuración Externa**: Archivos properties para fácil mantenimiento
- **Gestión de Inventario**: Agregar/ver productos desde el menú
- **Manejo de Errores**: Mejorado con excepciones y logging detallado
- **Pruebas Unitarias**: Tests JUnit para validar funcionalidades

### ✅ Componentes del Sistema:
- **Nodos Distribuidos**: 3 bodegas que se comunican vía sockets y RMI
- **Elección de Líder**: Algoritmo de anillo para elegir CGT (líder)
- **Exclusión Mutua**: Protocolo Maekawa para acceso a secciones críticas
- **Relojes Vectoriales**: Garantizan orden causal de eventos
- **Persistencia**: Estado guardado automáticamente en BD

### ✅ Archivos Implementados:
- `DatabaseManager.java` - Manejo de conexiones JDBC
- `config.properties` - Configuración de red y BD
- `logging.properties` - Configuración de logging
- `DatabaseManagerTest.java` - Pruebas unitarias
- `pom.xml` - Configuración Maven
- `README.md` - Esta documentación

## Requisitos Previos
- **JDK 8 o superior** (verificar con `java -version`)
- **PowerShell 7** (recomendado para Windows)

## Instalación

### Paso 1: Preparar Carpetas
```powershell
# Crear carpetas necesarias
md lib bin
```

### Paso 2: Descargar Dependencias
```powershell
# Descargar H2 Database
Invoke-WebRequest -Uri "https://repo1.maven.org/maven2/com/h2database/h2/2.1.214/h2-2.1.214.jar" -OutFile "lib/h2-2.1.214.jar"
```

### Paso 3: Compilar el Proyecto
```powershell
# Compilar todos los archivos Java
javac -cp "lib/h2-2.1.214.jar" src/main/java/*.java -d bin/
```

## Ejecución

### Ejecutar un Nodo de Bodega
```powershell
# Ejecutar nodo 1 (puerto 5001)
java -cp "bin/;lib/h2-2.1.214.jar" main.java.App 1

# Ejecutar nodo 2 (puerto 5002)
java -cp "bin/;lib/h2-2.1.214.jar" main.java.App 2

# Ejecutar nodo 3 (puerto 5003)
java -cp "bin/;lib/h2-2.1.214.jar" main.java.App 3
```

### Menú de Opciones
Una vez ejecutado, verás este menú:

```
--- MENU BODEGA X ---
1. Ver Estado (Reloj y Líder)
2. [Anillo] Iniciar Elección (Si CGT falla)
3. [Maekawa] Solicitar Acceso Crítico (Solo CGT)
4. [P2P] Simular venta local (Tick reloj)
5. Ver Inventario
6. Agregar Producto
7. Salir
Seleccione opción:
```

## Acceso a Base de Datos

### Ver Datos en H2 Console
1. **Mientras el programa corre**, abre tu navegador
2. Ve a: `http://localhost:8082`
3. Conecta con:
   - **JDBC URL:** `jdbc:h2:./bodega_db`
   - **Usuario:** `sa`
   - **Contraseña:** *(vacía)*

### Consultas SQL de Ejemplo
```sql
-- Ver inventario
SELECT * FROM INVENTORY;

-- Ver estado de nodos
SELECT * FROM NODE_STATE;
```

## Probar Funcionalidades

1. **Agregar Productos**: Opción 6 → Ingresa nombre y cantidad
2. **Ver Inventario**: Opción 5 → Muestra productos guardados
3. **Simular Eventos**: Opción 4 → Incrementa reloj vectorial
4. **Ver Estado**: Opción 1 → Muestra ID, líder y reloj

## Ejecutar Múltiples Nodos (Sistema Distribuido)

Para probar el sistema completo:
1. Abre **terminales separadas** (PowerShell)
2. Ejecuta cada nodo en su terminal:
   ```powershell
   # Terminal 1
   java -cp "bin/;lib/h2-2.1.214.jar" main.java.App 1

   # Terminal 2
   java -cp "bin/;lib/h2-2.1.214.jar" main.java.App 2

   # Terminal 3
   java -cp "bin/;lib/h2-2.1.214.jar" main.java.App 3
   ```
3. Prueba elecciones de líder (opción 2) y acceso crítico (opción 3)

## Verificar Logging

- Los eventos se registran en `bodega.log` (carpeta raíz)
- También aparecen en la consola en tiempo real

## Ejecutar Pruebas (Opcional)

```powershell
# Compilar y ejecutar pruebas
javac -cp "lib/h2-2.1.214.jar;lib/junit-platform-console-standalone-1.8.2.jar" src/test/java/*.java -d bin/
java -cp "bin/;lib/h2-2.1.214.jar;lib/junit-platform-console-standalone-1.8.2.jar" org.junit.platform.console.ConsoleLauncher --scan-classpath
```

## Notas Importantes

- La base de datos H2 se crea automáticamente en `bodega_db.mv.db`
- Si hay errores de conexión, verifica que los puertos 5001-5003 estén libres
- Para múltiples nodos, usa terminales separadas
- El sistema incluye logging detallado para debugging
