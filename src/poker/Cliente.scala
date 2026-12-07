package poker

import java.net.{Socket, InetSocketAddress}
import java.io.{BufferedReader, InputStreamReader, PrintWriter}
import java.nio.charset.StandardCharsets.UTF_8
import scala.io.StdIn
import scala.util.control.NonFatal

@main def cliente(nombre: String, host: String = "localhost", puerto: Int = 8080): Unit =
  val socket = new Socket()
  try
    socket.connect(new InetSocketAddress(host, puerto), 5000)
    val salida = new PrintWriter(socket.getOutputStream, true, UTF_8)
    val entrada = new BufferedReader(new InputStreamReader(socket.getInputStream, UTF_8))
    salida.println(Protocolo.mensaje("NOMBRE", nombre))
    println("Comandos: pasar, igualar, apostar N, subir N, allin, retirarse, siguiente, salir")
    println("N es el TOTAL de la apuesta en esta ronda.")
    Thread.ofVirtual().start(() =>
      try
        var continuar = true
        while continuar do
          val linea = Option(StdIn.readLine()).getOrElse("salir").trim
          salida.println(linea)
          continuar = linea != "salir" && !socket.isClosed
      catch case NonFatal(_) => ()
    )
    var continuar = true
    while continuar do
      val linea = entrada.readLine()
      if linea == null then continuar = false
      else
        val partes = linea.split("\t", 2)
        if partes.length == 2 then
          println(s"\n[${partes(0)}]\n${Protocolo.decodificar(partes(1))}")
          if partes(0) == "FIN" then continuar = false
  catch case NonFatal(e) => println(s"No se pudo mantener la conexión: ${e.getMessage}")
  finally socket.close()
