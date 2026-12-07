package poker

import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress
import java.util.UUID
import scala.util.control.NonFatal
import ujson.{Arr, Obj, Str, Value}

private[poker] case class ErrorWeb(codigo: Int, detalle: String) extends Exception(detalle)
private case class Asiento(id: Int, nombre: String)

private final class Buzon(using ec: scala.concurrent.ExecutionContext):
  import scala.concurrent.Future
  private var cola = Future.successful(())

  def enviar[A](mensaje: => Future[A]): Future[A] = synchronized {
    val respuesta = cola.flatMap(_ => mensaje)
    cola = respuesta.transform(_ => scala.util.Success(()))
    respuesta
  }

private class ActorMesa(using scala.concurrent.ExecutionContext):
  private val buzon = new Buzon
  def solicitar(ruta: String, clave: String, datos: Value): scala.concurrent.Future[Value] =
    buzon.enviar(scala.concurrent.Future.successful(atender(ruta, clave, datos)))

  private var sesiones = Map.empty[String, Asiento]
  private var mesa = Option.empty[Mesa]
  private var votos = Set.empty[Int]
  private var version = 0

  private def salir(clave: String): Unit =
    if mesa.isDefined then
      mesa = None
      sesiones = Map.empty
      votos = Set.empty
    else sesiones -= clave
    version += 1

  private def carta(c: Carta): String =
    val rango = Map(11 -> "J", 12 -> "Q", 13 -> "K", 14 -> "A").getOrElse(c.valor, c.valor.toString)
    rango + Vector("h", "d", "c", "s")(c.palo.ordinal)

  private def estado(id: Int): Value = mesa match
    case None => Obj("esperando" -> true, "mensaje" -> s"Esperando jugadores: ${sesiones.size}/4")
    case Some(m) =>
      val yo = m.jugadores(id)
      val falta = m.apuestaActual - yo.apuestaRonda
      val opciones = Arr()
      if !m.liquidada && m.turno == id then
        opciones.value += Str(if falta > 0 then "Igualar" else "Pasar")
        if m.puedenSubir(id) && yo.fichas > falta then
          opciones.value += Str(if m.apuestaActual == 0 then "Apostar" else "Subir")
        if yo.fichas <= falta || m.puedenSubir(id) then opciones.value += Str("AllIn")
        opciones.value += Str("Retirarse")
      val jugadores = m.jugadores.map { j =>
        val visible = j.id == id || (m.liquidada && m.fase == Fase.Showdown && !j.retirado)
        Obj("id" -> j.id, "nombre" -> j.nombre, "dinero" -> j.fichas, "apuesta" -> j.apuestaRonda,
          "retirado" -> j.retirado, "cartas" -> Arr.from(j.cartas.map(c => Str(if visible then carta(c) else "back"))))
      }
      val pagos = m.repartos.flatMap(_.pagos).map((i, n) => s"${m.jugadores(i).nombre} recibe $n fichas")
      val jugadas = m.resultados.toVector.sortBy(_._1).map((i, mano) => s"${m.jugadores(i).nombre}: ${mano.nombre}")
      val premios = m.repartos.filterNot(_.devolucion).flatMap(_.pagos)
        .groupMapReduce(_._1)(_._2)(_ + _).toVector.sortBy(_._1)
        .map((i, n) => Obj("nombre" -> m.jugadores(i).nombre, "fichas" -> n))
      val campeon = Motor.ganadorFinal(m)
      Obj("version" -> version, "jugador_id_actual" -> id, "turno_id" -> m.turno,
        "jugadores" -> Arr.from(jugadores), "opciones" -> opciones,
        "mesa" -> Obj("pot" -> m.pozo, "cartas" -> Arr.from(m.comunitarias.map(c => Str(carta(c)))),
          "fase" -> m.fase.toString, "apuesta" -> m.apuestaActual, "minima" -> m.subidaMinima),
        "ganador" -> m.liquidada, "resumen" -> (pagos ++ jugadas ++ campeon.map(j => s"Campeón: ${j.nombre}")).mkString(" · "),
        "premios" -> Arr.from(premios),
        "puedeVotar" -> (m.liquidada && campeon.isEmpty && yo.fichas > 0 && !votos(id)),
        "votos" -> votos.size, "vivos" -> m.jugadores.count(_.fichas > 0), "finalizada" -> campeon.isDefined)

  private def atender(ruta: String, clave: String, datos: Value): Value = {
    if ruta == "/api/conectar" then
      val nombre = datos("nombre").str.trim
      if nombre.isEmpty || nombre.length > 30 || nombre.exists(_.isControl) then
        throw ErrorWeb(400, "Escribe un nombre de 1 a 30 caracteres.")
      if sesiones.size >= 4 then throw ErrorWeb(409, "La mesa está llena.")
      val id = (0 until 4).find(i => !sesiones.values.exists(_.id == i)).get
      val token = UUID.randomUUID().toString
      sesiones += token -> Asiento(id, nombre)
      if sesiones.size == 4 then mesa = Some(Motor.iniciar(sesiones.values.toVector.sortBy(_.id).map(_.nombre)))
      version += 1
      Obj("sesion" -> token)
    else
      val jugador = sesiones.getOrElse(clave, throw ErrorWeb(401, "La sesión terminó. Vuelve a entrar a la mesa."))
      ruta match
        case "/api/salir" =>
          salir(clave)
          Obj("ok" -> true)
        case "/api/decision" =>
          val m = mesa.getOrElse(throw ErrorWeb(409, "Espera a los cuatro jugadores."))
          if datos("version").num != version then throw ErrorWeb(409, "La mesa cambió. Revisa el turno.")
          val accion = datos("accion").str
          if accion == "siguiente" then
            if !m.liquidada || Motor.ganadorFinal(m).isDefined || m.jugadores(jugador.id).fichas == 0 then
              throw ErrorWeb(409, "No puedes votar ahora.")
            votos += jugador.id
            if votos.size == m.jugadores.count(_.fichas > 0) then
              mesa = Some(Motor.siguienteMano(m).fold(e => throw ErrorWeb(409, e), identity))
              votos = Set.empty
          else
            val a = Protocolo.accion(accion).getOrElse(throw ErrorWeb(400, "Acción desconocida."))
            mesa = Some(Motor.aplicarAccion(m, jugador.id, a).fold(e => throw ErrorWeb(409, e), identity))
          version += 1
          estado(jugador.id)
        case _ => estado(jugador.id)
  }

private final class ActorJugador(ws: WebSocket, mesa: ActorMesa)(using scala.concurrent.ExecutionContext):
  import scala.concurrent.Future
  private val buzon = new Buzon
  private var sesion = ""

  private def responder(codigo: Int, datos: Value): Unit =
    if ws.isOpen then ws.send(ujson.write(Obj("codigo" -> codigo, "datos" -> datos)))

  private def procesar(texto: String): Future[Unit] =
    val mensaje = ujson.read(texto)
    val ruta = mensaje("ruta").str
    val datos = mensaje("datos")
    val solicitud = ruta match
      case "/api/conectar" if sesion.nonEmpty =>
        mesa.solicitar("/api/messages", sesion, Obj()).flatMap { _ =>
          Future.failed(ErrorWeb(409, "Este cliente ya tiene un jugador."))
        }.recoverWith { case e: ErrorWeb if e.codigo == 401 =>
          sesion = ""
          mesa.solicitar(ruta, "", datos)
        }
      case "/api/conectar" => mesa.solicitar(ruta, "", datos)
      case _ if sesion.isEmpty || mensaje("sesion").str != sesion =>
        Future.failed(ErrorWeb(401, "Vuelve a entrar a la mesa."))
      case "/api/messages" | "/api/decision" | "/api/salir" =>
        mesa.solicitar(ruta, sesion, datos)
      case _ => Future.failed(ErrorWeb(404, "Ruta desconocida."))
    solicitud.map { resultado =>
      if ruta == "/api/conectar" then sesion = resultado("sesion").str
      if ruta == "/api/salir" then sesion = ""
      responder(200, resultado)
    }

  def recibir(texto: String): Unit =
    buzon.enviar {
      Future.successful(()).flatMap(_ => procesar(texto)).recover {
        case e: ErrorWeb => responder(e.codigo, Obj("error" -> e.detalle))
        case NonFatal(_) => responder(400, Obj("error" -> "Mensaje inválido."))
      }
    }
    ()

  def cerrar(): Unit =
    buzon.enviar {
      if sesion.isEmpty then Future.successful(())
      else mesa.solicitar("/api/salir", sesion, Obj()).map(_ => ())
    }
    ()

@main def servidorCentral(puerto: Int = 8080): Unit =
  import scala.concurrent.ExecutionContext.Implicits.global
  val mesa = new ActorMesa
  val servidor = new WebSocketServer(new InetSocketAddress(puerto)):
    override def onOpen(ws: WebSocket, saludo: ClientHandshake): Unit =
      ws.setAttachment(new ActorJugador(ws, mesa))
    override def onMessage(ws: WebSocket, texto: String): Unit =
      ws.getAttachment[ActorJugador]().recibir(texto)
    override def onClose(ws: WebSocket, codigo: Int, motivo: String, remoto: Boolean): Unit =
      Option(ws.getAttachment[ActorJugador]()).foreach(_.cerrar())
    override def onError(ws: WebSocket, error: Exception): Unit =
      System.err.println(error.getMessage)
    override def onStart(): Unit =
      println(s"Servidor central en puerto ${getPort()}. Esperando cuatro jugadores.")
  servidor.start()
