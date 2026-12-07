package poker

import java.net.Socket
import java.io.{BufferedReader, InputStreamReader, PrintWriter}
import java.nio.charset.StandardCharsets.UTF_8

@main def probarRed(): Unit =
  class ClientePrueba(puerto: Int, nombre: String) extends AutoCloseable:
    val socket = new Socket("localhost", puerto)
    socket.setSoTimeout(5000)
    val entrada = new BufferedReader(new InputStreamReader(socket.getInputStream, UTF_8))
    val salida = new PrintWriter(socket.getOutputStream, true, UTF_8)
    salida.println(Protocolo.mensaje("NOMBRE", nombre))
    def enviar(texto: String): Unit = salida.println(texto)
    def esperar(tipo: String, contiene: String = ""): String =
      var intentos = 0
      while intentos < 30 do
        val linea = entrada.readLine()
        assert(linea != null, "La conexión se cerró antes de recibir la respuesta")
        val partes = linea.split("\t", 2)
        val texto = Protocolo.decodificar(partes(1))
        if partes(0) == tipo && texto.contains(contiene) then return texto
        intentos += 1
      throw new AssertionError(s"No llegó $tipo: $contiene")
    def close(): Unit = socket.close()
  val servidor = new ServidorPoker(0)
  var clientes = Vector.empty[ClientePrueba]
  try
    for id <- 0 until 4 do
      val c = new ClientePrueba(servidor.puertoLocal, s"Persona$id")
      clientes :+= c
      c.esperar("AVISO", s"asiento es ${id + 1}")
    clientes.zipWithIndex.foreach { case (c, id) =>
      val vista = c.esperar("ESTADO")
      val filas = vista.linesIterator.filter(_.matches("[1-4]\\. .*" )).toVector
      assert(filas.size == 4)
      filas.zipWithIndex.foreach { case (fila, asiento) =>
        assert(fila.contains("Carta(") == (asiento == id), s"Se filtraron cartas: $fila")
      }
    }
    val extra = new ClientePrueba(servidor.puertoLocal, "Quinto")
    try extra.esperar("FIN", "completa") finally extra.close()
    clientes(0).enviar("allin")
    clientes(0).esperar("ERROR", "turno")
    clientes(3).enviar("subir -1")
    clientes(3).esperar("ERROR", "Cantidad")
    clientes(3).enviar("retirarse")
    clientes(0).esperar("ESTADO", "Turno: Persona0")
    clientes(0).enviar("retirarse")
    clientes(1).esperar("ESTADO", "Turno: Persona1")
    clientes(1).enviar("retirarse")
    clientes.foreach(_.esperar("ESTADO", "Escribe siguiente"))
    clientes.foreach(_.enviar("siguiente"))
    clientes.foreach(_.esperar("ESTADO", "Mano 2"))
    clientes(0).close()
    clientes.drop(1).foreach(_.esperar("FIN", "cancelada"))
    val nuevo = new ClientePrueba(servidor.puertoLocal, "Nueva sala")
    try nuevo.esperar("AVISO", "asiento es 1") finally nuevo.close()
    println("Pruebas correctas: cuatro sockets, privacidad, quinto rechazado, turnos, validación, segunda mano, desconexión y nueva sala.")
  finally
    clientes.foreach(_.close())
    servidor.close()
