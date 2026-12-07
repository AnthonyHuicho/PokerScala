package poker

import java.net.{ServerSocket, Socket}
import java.io.{BufferedReader, InputStreamReader, PrintWriter}
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.{LinkedBlockingQueue, ArrayBlockingQueue, TimeUnit}
import scala.util.control.NonFatal

/** Un único hilo modifica la mesa. Lectores y escritores solo intercambian mensajes. */
class ServidorPoker(puerto: Int) extends AutoCloseable:
  private val escucha = new ServerSocket(puerto)
  val puertoLocal: Int = escucha.getLocalPort
  private case class Conexion(socket: Socket):
    val salida = new ArrayBlockingQueue[String](64)
    var grafica = false
  private enum Evento:
    case Unir(c: Conexion, nombre: String)
    case Comando(c: Conexion, texto: String)
    case Desconectar(c: Conexion)
  private val eventos = new LinkedBlockingQueue[Evento](256)
  @volatile private var abierto = true
  private var clientes = Map.empty[Int, (Conexion, String)]
  private var mesa: Option[Mesa] = None
  private var votos = Set.empty[Int]
  private val conexiones = java.util.concurrent.ConcurrentHashMap.newKeySet[Socket]()

  private def enviar(c: Conexion, tipo: String, texto: String): Unit =
    if !c.salida.offer(Protocolo.mensaje(tipo, texto)) then c.socket.close()
  private def difundir(): Unit =
    clientes.foreach { case (id, (c, _)) =>
      mesa match
        case Some(m) =>
          if c.grafica then enviar(c, "MESA", VistaGrafica.codificar(m, id, votos))
          else enviar(c, "ESTADO", Protocolo.vista(m, id, votos))
        case None => enviar(c, "AVISO", s"Esperando jugadores: ${clientes.size}/4. Tu asiento: ${id + 1}")
    }
  private def cerrarPartida(texto: String): Unit =
    clientes.values.foreach((c, _) => enviar(c, "FIN", texto))
    clientes = Map.empty
    mesa = None
    votos = Set.empty

  private val motor = Thread.ofVirtual().start(() =>
    while abierto do
      try
        eventos.poll(200, TimeUnit.MILLISECONDS) match
          case Evento.Unir(c, nombre) =>
            if clientes.size == 4 || mesa.nonEmpty then enviar(c, "FIN", "La mesa está completa")
            else
              val id = (0 until 4).find(!clientes.contains(_)).get
              clientes += id -> (c, nombre)
              enviar(c, "AVISO", s"Bienvenido, $nombre. Tu asiento es ${id + 1}.")
              if clientes.size == 4 then
                mesa = Some(Motor.iniciar((0 until 4).map(i => clientes(i)._2).toVector))
              difundir()
          case Evento.Comando(c, texto) =>
            clientes.find(_._2._1 == c).foreach { case (id, _) =>
              if texto == "salir" then eventos.offer(Evento.Desconectar(c))
              else mesa match
                case None => enviar(c, "ERROR", "Espera a que se conecten cuatro jugadores")
                case Some(m) =>
                  if texto == "siguiente" then
                    if !m.liquidada || Motor.ganadorFinal(m).nonEmpty then
                      enviar(c, "ERROR", "No se puede iniciar otra mano ahora")
                    else if m.jugadores(id).fichas == 0 then
                      enviar(c, "ERROR", "Estás eliminado; puedes observar la partida")
                    else
                      votos += id
                      val vivos = m.jugadores.filter(_.fichas > 0).map(_.id).toSet
                      if vivos.subsetOf(votos) then
                        mesa = Motor.siguienteMano(m).toOption
                        votos = Set.empty
                      difundir()
                  else Protocolo.accion(texto) match
                    case None => enviar(c, "ERROR", "Comando inválido")
                    case Some(a) => Motor.aplicarAccion(m, id, a) match
                      case Left(error) => enviar(c, "ERROR", error)
                      case Right(nueva) =>
                        mesa = Some(nueva)
                        difundir()
            }
          case Evento.Desconectar(c) =>
            clientes.find(_._2._1 == c).foreach { case (id, (_, nombre)) =>
              if mesa.nonEmpty then
                cerrarPartida(s"$nombre se desconectó. Partida cancelada; vuelve a conectar los cuatro clientes para empezar otra.")
              else
                clientes -= id
                enviar(c, "FIN", "Has salido de la sala")
                difundir()
            }
          case null => ()
      catch
        case _: InterruptedException => Thread.currentThread().interrupt()
        case NonFatal(e) =>
          if abierto then
            System.err.println(s"Error de mesa: ${e.getMessage}")
            cerrarPartida("La partida se canceló por un error interno")
  )

  private val aceptador = Thread.ofVirtual().start(() =>
    while abierto do
      try
        val socket = escucha.accept()
        conexiones.add(socket)
        Thread.ofVirtual().start(() => atender(socket))
      catch case NonFatal(_) => ()
  )

  private def atender(socket: Socket): Unit =
    val c = Conexion(socket)
    val escritor = Thread.ofVirtual().start(() =>
      try
        val salida = new PrintWriter(socket.getOutputStream, true, UTF_8)
        var continuar = true
        while continuar && !socket.isClosed do
          val linea = c.salida.take()
          salida.println(linea)
          if salida.checkError() then throw new java.io.IOException("Conexión cerrada")
          if linea.startsWith("FIN\t") then continuar = false
      catch
        case _: InterruptedException => Thread.currentThread().interrupt()
        case NonFatal(_) => ()
      finally socket.close()
    )
    try
      socket.setSoTimeout(30000)
      val entrada = new BufferedReader(new InputStreamReader(socket.getInputStream, UTF_8))
      val saludo = leerLinea(entrada)
      if saludo == null || !(saludo.startsWith("NOMBRE\t") || saludo.startsWith("GRAFICO\t")) then
        enviar(c, "FIN", "Identificación inválida")
      else
        c.grafica = saludo.startsWith("GRAFICO\t")
        val nombre = Protocolo.decodificar(saludo.substring(saludo.indexOf('\t') + 1)).trim
        if nombre.isEmpty || nombre.length > 30 || nombre.exists(_.isControl) then
          enviar(c, "FIN", "El nombre debe tener entre 1 y 30 caracteres sin saltos de línea")
        else
          eventos.put(Evento.Unir(c, nombre))
          socket.setSoTimeout(0)
          var linea = leerLinea(entrada)
          while linea != null do
            eventos.put(Evento.Comando(c, linea.trim.toLowerCase))
            linea = leerLinea(entrada)
    catch case NonFatal(_) => ()
    finally
      eventos.offer(Evento.Desconectar(c))
      // Permite entregar FIN antes de cerrar una identificación rechazada.
      if !socket.isClosed && !c.salida.isEmpty then escritor.join(1000)
      socket.close()
      escritor.interrupt()
      conexiones.remove(socket)

  private def leerLinea(entrada: BufferedReader): String =
    val texto = new StringBuilder
    var caracter = entrada.read()
    if caracter == -1 then return null
    while caracter != -1 && caracter != '\n' do
      if texto.length >= 1024 then throw new java.io.IOException("Mensaje demasiado largo")
      if caracter != '\r' then texto.append(caracter.toChar)
      caracter = entrada.read()
    texto.toString

  override def close(): Unit =
    abierto = false
    escucha.close()
    conexiones.forEach(s => s.close())
    motor.interrupt()
    aceptador.interrupt()

@main def servidor(puerto: Int = 8080): Unit =
  val servidor = new ServidorPoker(puerto)
  Runtime.getRuntime.addShutdownHook(new Thread(() => servidor.close()))
  println(s"Servidor de póker en puerto ${servidor.puertoLocal}. Esperando cuatro jugadores.")
  new java.util.concurrent.CountDownLatch(1).await()
