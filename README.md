# Póker Scala

Requiere Scala CLI y Java 21. Ejecuta todos los comandos desde esta carpeta.

## Mesa distribuida en navegador

Instala Scala CLI y Java 21 en los equipos que ejecuten un proceso. Extrae el ZIP y abre las terminales en la carpeta que contiene `project.scala`. La primera ejecución descarga las dependencias.

Arranca una sola vez el servidor central:

```powershell
scala-cli run . --main-class poker.servidorCentral -- 8080
```

Cada jugador arranca un cliente con los argumentos PUERTO_WEB IP_SERVIDOR PUERTO_SERVIDOR. Para una prueba en la misma computadora, usa cuatro terminales distintas:

```powershell
scala-cli run . --main-class poker.clienteWeb -- 3001 localhost 8080
scala-cli run . --main-class poker.clienteWeb -- 3002 localhost 8080
scala-cli run . --main-class poker.clienteWeb -- 3003 localhost 8080
scala-cli run . --main-class poker.clienteWeb -- 3004 localhost 8080
```

Abre http://localhost:3001 hasta http://localhost:3004 y registra un nombre en cada página. La partida empieza al cuarto ingreso. Cada proceso cliente representa un jugador.

### Jugar desde cuatro computadoras por LAN

Conecta las computadoras a la misma red. Se pueden combinar Wi-Fi y Ethernet si el router permite la comunicación entre los equipos. En este ejemplo la laptop aloja el servidor y también participa como jugador.

1. **Laptop, primera terminal.** Ejecuta `ipconfig` y comparte la dirección IPv4 del adaptador conectado al router. En nuestra prueba fue `192.168.18.60`. Inicia el servidor y deja abierta la terminal hasta terminar la partida.

   ```powershell
   scala-cli run . --main-class poker.servidorCentral -- 8080
   ```

2. **Laptop, segunda terminal.** Cuando aparezca «Esperando cuatro jugadores», inicia tu cliente.

   ```powershell
   scala-cli run . --main-class poker.clienteWeb -- 3001 localhost 8080
   ```

3. **Cada una de las otras tres PCs.** Desde la carpeta que contiene `project.scala`, ejecuta este bloque e introduce la IPv4 de la laptop.

   ```powershell
   $ipServidor = Read-Host "IPv4 de la laptop que aloja el servidor"
   scala-cli run . --main-class poker.clienteWeb -- 3001 $ipServidor 8080
   ```

4. **Cada jugador** abre [localhost:3001](http://localhost:3001) en su propio navegador e ingresa su nombre. Cada PC puede usar el mismo puerto local. La mesa empieza al entrar el cuarto jugador.

### Si aparece «No se pudo comunicar con el servidor»

Con el servidor abierto, ejecuta en la **PC que intenta entrar**:

```powershell
$ipServidor = Read-Host "IPv4 de la laptop"
Test-NetConnection $ipServidor -Port 8080
```

- Si `TcpTestSucceeded` es `True`, la conexión TCP llega al puerto. Si el login sigue fallando, comprueba que la laptop ejecuta `poker.servidorCentral` y abre en cada navegador la dirección que imprimió su cliente web.
- Si es `False`, incluso si el ping funciona, abre otra PowerShell **en la laptop**. Comprueba que el servidor escucha y acepta conexiones en su IPv4 de red:

  ```powershell
  Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue
  $ipServidor = Read-Host "IPv4 de esta laptop"
  Test-NetConnection $ipServidor -Port 8080 -InformationLevel Quiet
  ```

  Si no aparece un proceso escuchando, revisa la terminal del servidor. Si la prueba local devuelve `True` y la remota devuelve `False`, revisa la regla de entrada siguiente. En redes de invitados también puede estar activado el aislamiento entre dispositivos.

### Permitir el juego en el firewall de Windows

En la **laptop servidor**, abre PowerShell **como administrador**. Cada jugador remoto obtiene su IPv4 con `ipconfig`. Usa esas direcciones para permitir únicamente sus conexiones al puerto del juego. El bloque admite una o varias IP y se puede repetir si cambian los jugadores.

```powershell
$ipLaptop = Read-Host "IPv4 de la laptop servidor"
$jugadores = (Read-Host "IPv4 de las PCs jugadoras separadas por comas") -split '\s*,\s*'
$nombre = "PokerScala-LAN-8080"

if (Get-NetFirewallRule -Name $nombre -ErrorAction SilentlyContinue) {
    Set-NetFirewallRule -Name $nombre -LocalAddress $ipLaptop -RemoteAddress $jugadores -Enabled True
} else {
    New-NetFirewallRule -Name $nombre -DisplayName "Poker Scala LAN" -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8080 -LocalAddress $ipLaptop -RemoteAddress $jugadores
}
```

Repite la prueba del puerto desde la PC jugadora. Puedes mantener activo el firewall durante la partida. Para **desactivar solo el permiso del juego** al terminar, ejecuta en la laptop:

```powershell
Disable-NetFirewallRule -Name "PokerScala-LAN-8080"
```

[Documentación de Microsoft sobre reglas de firewall](https://learn.microsoft.com/en-us/windows/security/operating-system-security/network-security/windows-firewall/configure)

### Si aparece `Address already in use: bind`

Si ocurre al ejecutar `poker.clienteWeb`, el puerto web local ya está ocupado. Por ejemplo, si falló `3004`, elige otro disponible y abre la URL correspondiente. Sustituye la IPv4 del ejemplo por la del servidor actual.

```powershell
scala-cli run . --main-class poker.clienteWeb -- 3005 192.168.18.60 8080
```

Abre [localhost:3005](http://localhost:3005) en esa PC. El servidor central sigue usando el puerto `8080`.

### Funcionamiento de la mesa web

El navegador envía HTTP y JSON al proceso local, que sirve los HTML, CSS, JS e imágenes. Ese proceso mantiene un WebSocket con el servidor central y reenvía las consultas y decisiones en JSON. El navegador consulta la mesa cada segundo. El servidor central valida los turnos y las apuestas mediante Motor y genera una vista privada por jugador.

Recargar la página mantiene el asiento. Para abandonar usa Salir, o cierra el proceso cliente con Ctrl+C. Cerrar solo la pestaña mantiene conectado el proceso local. Si un jugador abandona una partida en curso, se disuelve la mesa y los cuatro pueden volver a registrarse.

Los modos TCP de consola y Swing descritos abajo se ejecutan aparte.

## Ventanas con imágenes

Inicia el servidor como se explica abajo. En otras cuatro terminales ejecuta
un comando por terminal:

```powershell
scala-cli run . --main-class poker.clienteGrafico -- Ana localhost 8080
scala-cli run . --main-class poker.clienteGrafico -- Luis localhost 8080
scala-cli run . --main-class poker.clienteGrafico -- Eva localhost 8080
scala-cli run . --main-class poker.clienteGrafico -- Leo localhost 8080
```

Pulsa **Conectar** en cada ventana. Los campos de conexión también pueden
modificarse antes de conectar. Usa el campo **Total** para apostar o subir;
indica tu apuesta total en esa ronda. Los botones se habilitan en tu turno.
Al terminar, cada jugador con fichas pulsa **Siguiente mano**.

Las cartas, reversos, fichas y cuatro botones usan las imágenes de la base
Clojure, copiadas en `resources/assets`. Swing recorta las cartas de la hoja
`Poker_cards.png` en celdas de 48×64 píxeles; no requiere imágenes individuales
ni dependencias externas. Puedes mezclar clientes gráficos y de consola.

## Cuatro jugadores por red

Abre cinco terminales. En la primera inicia el servidor:

```powershell
scala-cli run . --main-class poker.servidor -- 8080
```

En cada una de las otras cuatro ejecuta un cliente:

```powershell
scala-cli run . --main-class poker.cliente -- Ana localhost 8080
scala-cli run . --main-class poker.cliente -- Luis localhost 8080
scala-cli run . --main-class poker.cliente -- Eva localhost 8080
scala-cli run . --main-class poker.cliente -- Leo localhost 8080
```

Cada línea es un cliente independiente. En computadoras de la misma red sustituye
`localhost` por la IPv4 del equipo que ejecuta el servidor (consulta `ipconfig`
en ese equipo). Si Windows solicita acceso de Java a la red, permite la red privada.

La partida comienza al conectarse el cuarto jugador. Cada cliente solo recibe
sus cartas privadas. En showdown se muestran las cartas de quienes siguen en la mano.

Comandos: `pasar`, `igualar`, `apostar 40`, `subir 100`, `allin`, `retirarse`, `salir`.
Las cantidades representan el total apostado en la ronda. Al finalizar una mano,
los jugadores con fichas deben escribir `siguiente` para comenzar otra; los eliminados
pueden observar. Los votos repetidos no cuentan dos veces.

En la sala de espera una desconexión libera el asiento. Si alguien sale durante
una partida, esta se cancela para todos. Para comenzar otra hay que reconectar
los cuatro clientes; no hay reconexión ni recuperación de fichas de la partida cancelada.
Detén el servidor con Ctrl+C.

## Consola compartida y pruebas

```powershell
scala-cli run . --main-class poker.jugarConsola
scala-cli run . --main-class poker.probarMotor
scala-cli run . --main-class poker.probarEvaluador
scala-cli run . --main-class poker.probarPartida
scala-cli run . --main-class poker.probarRed
```

El servidor usa una cola de eventos y un solo procesador para modificar la mesa.
Las conexiones tienen lectores y escritores independientes con hilos virtuales de Java 21.
El protocolo utiliza líneas UTF-8 y Base64 para los textos; Base64 no cifra la conexión.
Prueba del protocolo gráfico y renderizado sin abrir ventanas:

```powershell
scala-cli run . --main-class poker.probarInterfaz
```
