package poker

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import java.net.{InetSocketAddress, URI}
import java.net.http.{HttpClient, WebSocket}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.util.concurrent.{CompletableFuture, CompletionStage, Executors, LinkedBlockingQueue, TimeUnit}
import scala.util.Using
import scala.util.control.NonFatal
import ujson.{Obj, Value}

private class EnlaceCentral(host: String, puerto: Int) extends AutoCloseable:
  private val cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()
  private val destino = new URI("ws", null, host, puerto, "/", null, null)
  private class Canal extends WebSocket.Listener:
    val respuestas = new LinkedBlockingQueue[Option[String]]()
    private val texto = new StringBuilder
    override def onText(ws: WebSocket, parte: CharSequence, fin: Boolean): CompletionStage[?] =
      texto.append(parte.toString)
      if fin then
        respuestas.offer(Some(texto.toString))
        texto.clear()
      ws.request(1)
      CompletableFuture.completedFuture(null)
    override def onError(ws: WebSocket, e: Throwable): Unit =
      respuestas.offer(None)
      ()
    override def onClose(ws: WebSocket, codigo: Int, motivo: String): CompletionStage[?] =
      respuestas.offer(None)
      CompletableFuture.completedFuture(null)
  private var conexion = Option.empty[(WebSocket, Canal)]
  def close(): Unit = synchronized {
    conexion.foreach(_._1.abort())
    conexion = None
  }
  // Una petición en vuelo por cliente mantiene cada respuesta asociada a su solicitud HTTP.
  def consultar(ruta: String, clave: String, datos: Value): Value = synchronized {
    val respuesta = try
      val (ws, canal) = conexion.getOrElse {
        val receptor = new Canal
        val socket = cliente.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(4))
          .buildAsync(destino, receptor).get(5, TimeUnit.SECONDS)
        conexion = Some((socket, receptor))
        (socket, receptor)
      }
      val mensaje = Obj("ruta" -> ruta, "sesion" -> clave, "datos" -> datos)
      ws.sendText(ujson.write(mensaje), true).get(4, TimeUnit.SECONDS)
      val recibido = Option(canal.respuestas.poll(5, TimeUnit.SECONDS)).flatten
      ujson.read(recibido.getOrElse(throw new java.io.IOException("Conexión cerrada")))
    catch
      case NonFatal(_) =>
        close()
        throw ErrorWeb(503, s"No se pudo comunicar con el servidor en $host:$puerto.")
    val codigo = respuesta("codigo").num.toInt
    if codigo != 200 then throw ErrorWeb(codigo, respuesta("datos")("error").str)
    respuesta("datos")
  }

@main def clienteWeb(puertoWeb: Int, ipServidor: String, puertoServidor: Int): Unit =
  val enlace = new EnlaceCentral(ipServidor, puertoServidor)
  val http = HttpServer.create(new InetSocketAddress("127.0.0.1", puertoWeb), 0)
  http.setExecutor(Executors.newVirtualThreadPerTaskExecutor())
  val tipos = Map("html" -> "text/html", "css" -> "text/css", "js" -> "text/javascript",
    "png" -> "image/png", "otf" -> "font/otf")
  http.createContext("/", (x: HttpExchange) =>
    def enviar(codigo: Int, tipo: String, bytes: Array[Byte]): Unit =
      x.getResponseHeaders.set("Content-Type", tipo)
      x.getResponseHeaders.set("Cache-Control", "no-store")
      x.sendResponseHeaders(codigo, bytes.length)
      x.getResponseBody.write(bytes)
    def json(codigo: Int, v: Value): Unit = enviar(codigo, "application/json; charset=utf-8", ujson.write(v).getBytes(UTF_8))
    try
      val ruta = x.getRequestURI.getPath
      val metodo = x.getRequestMethod
      if ruta.startsWith("/api/") then
        val esperado = ruta match
          case "/api/messages" => "GET"
          case "/api/conectar" | "/api/decision" | "/api/salir" => "POST"
          case _ => throw ErrorWeb(404, "Ruta desconocida.")
        if metodo != esperado then throw ErrorWeb(405, "Método incorrecto.")
        val datos = if metodo == "POST" then
          if !Option(x.getRequestHeaders.getFirst("Content-Type")).exists(_.takeWhile(_ != ';') == "application/json") then
            throw ErrorWeb(415, "Se requiere JSON.")
          val bytes = x.getRequestBody.readNBytes(4097)
          if bytes.length > 4096 then throw ErrorWeb(413, "Petición demasiado grande.")
          ujson.read(new String(bytes, UTF_8))
        else Obj()
        json(200, enlace.consultar(ruta, Option(x.getRequestHeaders.getFirst("X-Sesion")).getOrElse(""), datos))
      else
        if metodo != "GET" then throw ErrorWeb(405, "Método incorrecto.")
        val recurso = ruta match
          case "/" => "/login.html"
          case "/mesa" => "/index.html"
          case r if r.matches("/(css|js|assets)/[A-Za-z0-9_]+[.](css|js|png|otf)") => r
          case _ => throw ErrorWeb(404, "Recurso desconocido.")
        val flujo = Option(classOf[EnlaceCentral].getResourceAsStream(recurso)).getOrElse(throw ErrorWeb(404, "Recurso desconocido."))
        enviar(200, tipos(recurso.split("[.]").last), Using.resource(flujo)(_.readAllBytes()))
    catch
      case e: ErrorWeb => json(e.codigo, Obj("error" -> e.detalle))
      case NonFatal(_) => json(400, Obj("error" -> "Petición inválida."))
    finally x.close()
  )
  Runtime.getRuntime.addShutdownHook(new Thread(() => enlace.close()))
  http.start()
  println(s"Mesa web en http://localhost:${http.getAddress.getPort}/")
