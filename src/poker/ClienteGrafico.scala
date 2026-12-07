package poker

import java.awt.{BorderLayout, Color, Dimension, FlowLayout}
import java.awt.event.{WindowAdapter, WindowEvent}
import java.net.{Socket, InetSocketAddress}
import java.io.{BufferedReader, InputStreamReader, PrintWriter}
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.LinkedBlockingQueue
import javax.swing.*
import scala.util.control.NonFatal

class VentanaPoker(nombreInicial: String, hostInicial: String, puertoInicial: Int) extends JFrame("Póker Scala"):
  private val mesa = new MesaPanel
  private val estado = new JLabel("Introduce tu nombre y conéctate al servidor.")
  private val nombre = new JTextField(nombreInicial, 10)
  private val host = new JTextField(hostInicial, 10)
  private val puerto = new JTextField(puertoInicial.toString, 5)
  private val conectar = new JButton("Conectar")
  private val cantidad = new JSpinner(new SpinnerNumberModel(40, 1, 4000, 10))
  private val pasar = new JButton(ImagenesPoker.boton("boton_pasar.png"))
  private val igualar = new JButton(ImagenesPoker.boton("boton_igualar.png"))
  private val apostar = new JButton(ImagenesPoker.boton("boton_apostar.png"))
  private val retirar = new JButton(ImagenesPoker.boton("boton_retirar.png"))
  private val subir = new JButton("SUBIR")
  private val allin = new JButton("ALL-IN")
  private val siguiente = new JButton("Siguiente mano")
  private val botones = Vector(pasar, igualar, apostar, subir, allin, retirar, siguiente)
  private val historial = new JTextArea(5, 70)
  private val comandos = new LinkedBlockingQueue[String](16)
  @volatile private var socket: Socket = null
  private var conectado = false
  private var esperando = false
  private var generacion = 0
  private var escritor: Thread = null

  setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE)
  setLayout(new BorderLayout())
  val cabecera = new JPanel(new FlowLayout(FlowLayout.LEFT))
  cabecera.add(new JLabel("Nombre:")); cabecera.add(nombre)
  cabecera.add(new JLabel("Servidor:")); cabecera.add(host)
  cabecera.add(new JLabel("Puerto:")); cabecera.add(puerto); cabecera.add(conectar)
  add(cabecera, BorderLayout.NORTH)
  add(mesa, BorderLayout.CENTER)
  val pie = new JPanel(new BorderLayout())
  val acciones = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 4))
  Vector((pasar, "Pasar"), (igualar, "Igualar"), (apostar, "Apostar"), (retirar, "Retirarse")).foreach { (b, texto) =>
    b.setToolTipText(texto); b.getAccessibleContext.setAccessibleName(texto)
    b.setPreferredSize(new Dimension(112, 64)); b.setBorderPainted(false)
    b.setContentAreaFilled(false); b.setFocusPainted(true)
  }
  acciones.add(new JLabel("Total:")); acciones.add(cantidad)
  botones.foreach(acciones.add)
  pie.add(acciones, BorderLayout.NORTH)
  historial.setEditable(false); historial.setLineWrap(true); historial.setWrapStyleWord(true)
  pie.add(new JScrollPane(historial), BorderLayout.CENTER)
  pie.add(estado, BorderLayout.SOUTH)
  add(pie, BorderLayout.SOUTH)
  setMinimumSize(new Dimension(1050, 820)); pack(); setLocationRelativeTo(null)
  def enviar(texto: String): Unit =
    if conectado && !esperando then
      esperando = true
      if !comandos.offer(texto) then
        esperando = false
        estado.setText("No se pudo enviar la acción; vuelve a intentarlo.")
      actualizarBotones()
  pasar.addActionListener(_ => enviar("pasar"))
  igualar.addActionListener(_ => enviar("igualar"))
  retirar.addActionListener(_ => enviar("retirarse"))
  allin.addActionListener(_ => enviar("allin"))
  apostar.addActionListener(_ => enviar(s"apostar ${cantidad.getValue}"))
  subir.addActionListener(_ => enviar(s"subir ${cantidad.getValue}"))
  siguiente.addActionListener(_ => enviar("siguiente"))
  conectar.addActionListener(_ => iniciarConexion())
  addWindowListener(new WindowAdapter:
    override def windowClosing(e: WindowEvent): Unit =
      val salir = !conectado || JOptionPane.showConfirmDialog(VentanaPoker.this,
        "Salir cancelará la partida para todos. ¿Continuar?", "Salir", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION
      if salir then
        if socket != null then socket.close()
        dispose()
  )
  actualizarBotones()

  private def actualizarBotones(): Unit =
    botones.foreach(_.setEnabled(false)); cantidad.setEnabled(false)
    mesa.vista.foreach { v =>
      val j = v.jugadores(v.id)
      val turno = conectado && !esperando && !v.liquidada && v.turno == v.id && !j.retirado && !j.allIn
      val falta = v.apuesta - j.apuesta
      pasar.setEnabled(turno && falta == 0)
      igualar.setEnabled(turno && falta > 0)
      apostar.setEnabled(turno && v.apuesta == 0 && v.puedeSubir)
      subir.setEnabled(turno && v.apuesta > 0 && v.puedeSubir && j.fichas > falta)
      allin.setEnabled(turno && (j.fichas <= falta || v.puedeSubir))
      retirar.setEnabled(turno); cantidad.setEnabled(apostar.isEnabled || subir.isEnabled)
      siguiente.setEnabled(conectado && !esperando && v.liquidada && !v.finalizada && j.fichas > 0 && !v.voto)
    }

  private def iniciarConexion(): Unit =
    val n = nombre.getText.trim
    val p = scala.util.Try(puerto.getText.toInt).toOption.filter(n => n > 0 && n <= 65535)
    if n.isEmpty || n.length > 30 || p.isEmpty then
      estado.setText("Escribe un nombre de 1 a 30 caracteres y un puerto válido.")
      return
    val direccion = host.getText.trim
    conectar.setEnabled(false)
    nombre.setEnabled(false); host.setEnabled(false); puerto.setEnabled(false)
    mesa.vista = None; mesa.repaint(); historial.setText("")
    estado.setText("Conectando…")
    comandos.clear(); generacion += 1
    val actual = generacion
    Thread.ofVirtual().start(() =>
      val conexion = new Socket()
      socket = conexion
      try
        conexion.connect(new InetSocketAddress(direccion, p.get), 5000)
        val salida = new PrintWriter(conexion.getOutputStream, true, UTF_8)
        val entrada = new BufferedReader(new InputStreamReader(conexion.getInputStream, UTF_8))
        salida.println(Protocolo.mensaje("GRAFICO", n))
        SwingUtilities.invokeLater(() =>
          if actual == generacion then
            conectado = true; esperando = false
            setTitle(s"Póker Scala · $n"); actualizarBotones()
        )
        escritor = Thread.ofVirtual().start(() =>
          try
            while !conexion.isClosed do
              salida.println(comandos.take())
              if salida.checkError() then conexion.close()
          catch
            case _: InterruptedException => ()
            case NonFatal(_) => conexion.close()
        )
        var linea = entrada.readLine()
        while linea != null do
          val partes = linea.split("\t", 2)
          if partes.length == 2 then
            val tipo = partes(0)
            val texto = Protocolo.decodificar(partes(1))
            val vista = if tipo == "MESA" then Some(VistaGrafica.leer(texto)) else None
            SwingUtilities.invokeLater(() =>
              if actual == generacion then
                esperando = false
                vista match
                  case Some(v) =>
                    mesa.vista = Some(v); mesa.repaint()
                    historial.setText(v.resumen); historial.setCaretPosition(0)
                    estado.setText(if v.liquidada then "Mano terminada. Revisa el reparto." else if v.turno == v.id then "Es tu turno. Elige una acción." else "Esperando el turno de otro jugador.")
                  case None =>
                    historial.append(s"\n$texto")
                    estado.setText(texto)
                if tipo == "FIN" then conectado = false
                actualizarBotones()
            )
          linea = entrada.readLine()
      catch case NonFatal(e) =>
        SwingUtilities.invokeLater(() =>
          if actual == generacion then estado.setText(s"Conexión cerrada: ${e.getMessage}")
        )
      finally
        conexion.close()
        if escritor != null then escritor.interrupt()
        SwingUtilities.invokeLater(() =>
          if actual == generacion then
            conectado = false; esperando = false
            conectar.setEnabled(true); nombre.setEnabled(true); host.setEnabled(true); puerto.setEnabled(true)
            actualizarBotones()
        )
    )

@main def clienteGrafico(nombre: String = "Jugador", host: String = "localhost", puerto: Int = 8080): Unit =
  SwingUtilities.invokeLater(() => new VentanaPoker(nombre, host, puerto).setVisible(true))
