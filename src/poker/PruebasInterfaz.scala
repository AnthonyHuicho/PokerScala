package poker

import java.net.Socket
import java.io.{BufferedReader, InputStreamReader, PrintWriter}
import java.nio.charset.StandardCharsets.UTF_8
import java.awt.image.BufferedImage
import java.nio.file.{Files, Paths}
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

@main def probarInterfaz(): Unit =
  System.setProperty("java.awt.headless", "true")
  val original = Motor.iniciar(Vector("Ana", "Luis", "Eva", "Leo"))
  val texto = VistaGrafica.codificar(original, 0, Set.empty)
  val vista = VistaGrafica.leer(texto)
  assert(vista.jugadores(0).cartas.flatten == original.jugadores(0).cartas)
  assert(vista.jugadores.drop(1).forall(_.cartas == Vector(None, None)))
  for palo <- Palo.values; valor <- 2 to 14 do
    val recorte = ImagenesPoker.recorte(Some(Carta(valor, palo)))
    assert(recorte.getWidth == 48 && recorte.getHeight == 64)
  assert(ImagenesPoker.recorte(None).getHeight == 64)
  Vector("boton_pasar.png", "boton_apostar.png", "boton_igualar.png", "boton_retirar.png").foreach { n =>
    assert(ImagenesPoker.boton(n).getIconWidth > 0)
  }
  SwingUtilities.invokeAndWait(() =>
    val panel = new MesaPanel
    panel.vista = Some(vista)
    panel.setSize(1000, 580)
    val imagen = new BufferedImage(1000, 580, BufferedImage.TYPE_INT_RGB)
    val g = imagen.createGraphics()
    try panel.paint(g) finally g.dispose()
    Files.createDirectories(Paths.get(".scala-build"))
    ImageIO.write(imagen, "png", Paths.get(".scala-build", "vista-mesa.png").toFile)
  )
  val servidor = new ServidorPoker(0)
  val sockets = scala.collection.mutable.ArrayBuffer.empty[Socket]
  try
    val conexiones = (0 until 4).map { i =>
      val s = new Socket("localhost", servidor.puertoLocal)
      sockets += s; s.setSoTimeout(5000)
      val entrada = new BufferedReader(new InputStreamReader(s.getInputStream, UTF_8))
      val salida = new PrintWriter(s.getOutputStream, true, UTF_8)
      salida.println(Protocolo.mensaje("GRAFICO", s"Gráfico $i"))
      val bienvenida = entrada.readLine()
      assert(bienvenida.startsWith("AVISO\t"))
      (entrada, salida)
    }.toVector
    def leerEstado(id: Int): VistaGrafica =
      var linea = conexiones(id)._1.readLine()
      while linea != null && !linea.startsWith("MESA\t") do linea = conexiones(id)._1.readLine()
      assert(linea != null)
      VistaGrafica.leer(Protocolo.decodificar(linea.split("\t", 2)(1)))
    var estados = (0 until 4).map(leerEstado).toVector
    estados.zipWithIndex.foreach { (v, id) =>
      assert(v.id == id)
      assert(v.jugadores.filterNot(_.id == id).forall(_.cartas.forall(_.isEmpty)))
    }
    // Cuatro acciones gráficas: el servidor reparte y revela las manos al finalizar.
    for _ <- 0 until 4 do
      val turno = estados.head.turno
      conexiones(turno)._2.println("allin")
      estados = (0 until 4).map(leerEstado).toVector
    assert(estados.forall(_.liquidada))
    assert(estados.forall(_.jugadores.forall(_.cartas.forall(_.nonEmpty))))
    assert(estados.head.jugadores.map(_.fichas).sum == 4000)
    println("Pruebas correctas: imágenes, renderizado, privacidad gráfica y cuatro clientes gráficos hasta showdown.")
  finally
    sockets.foreach(_.close())
    servidor.close()
